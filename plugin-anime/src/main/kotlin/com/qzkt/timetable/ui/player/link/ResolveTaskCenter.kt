package com.qzkt.timetable.ui.player.link

import android.content.Context
import com.qzkt.timetable.ui.player.DashMediaDownloader
import com.qzkt.timetable.ui.player.VideoDownloadStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 链接解析模块的下载任务中心。
 *
 * 解析结果卡点「加入下载」后任务进这里排队执行；因为作用域挂在 Application 上，
 * 切到别的页签、甚至退出解析页，下载都继续跑，「任务」页随时能看到进度。
 *
 * 任务记录（不含运行中状态）持久化在 SharedPreferences，重启应用后还能看到
 * 上次下完的文件和失败原因；上次没跑完的任务标记为失败，可一键重试。
 */
class ResolveTaskCenter private constructor(private val appContext: Context) {

    enum class Status { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

    data class Task(
        val id: Long,
        val title: String,
        val url: String,
        val headers: Map<String, String>,
        /** DASH 视频流；与 [audioUrl] 成对时先分别下载再封装。 */
        val videoUrl: String? = null,
        /** DASH 音频流，与 [videoUrl] 成对出现。 */
        val audioUrl: String? = null,
        /** true = 音频，落 Music/qzkt/；false = 视频，落 Movies/qzkt/。 */
        val audio: Boolean,
        val status: Status,
        val written: Long = 0L,
        val total: Long? = null,
        /** DASH 合并只有阶段百分比、没有总字节数时用这个字段。 */
        val progressFraction: Float? = null,
        val location: String? = null,
        val error: String? = null,
        val at: Long = System.currentTimeMillis(),
    ) {
        val isDashPair: Boolean
            get() = !audio && !videoUrl.isNullOrBlank() && !audioUrl.isNullOrBlank()

        /** 0f..1f；服务端没给总大小时为 null（界面显示不确定进度条）。 */
        val progress: Float?
            get() = progressFraction?.coerceIn(0f, 1f)
                ?: total?.takeIf { it > 0 }?.let { (written.toFloat() / it).coerceIn(0f, 1f) }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val jobs = mutableMapOf<Long, Job>()
    private val _tasks = MutableStateFlow(loadTasks())
    val tasks: StateFlow<List<Task>> = _tasks.asStateFlow()

    /** 正在排队或下载的任务数，给底栏「任务」页签当角标。 */
    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

    init {
        // 上次进程被杀时没跑完的任务：半截文件已经被 abort 清掉，这里标成失败等重试
        _tasks.update { list ->
            list.map { task ->
                when (task.status) {
                    Status.QUEUED, Status.RUNNING ->
                        task.copy(status = Status.FAILED, error = "上次退出时未完成，可重试")
                    else -> task
                }
            }
        }
        persist()
        scope.launch {
            _tasks.collect { list ->
                _activeCount.value = list.count { it.status == Status.QUEUED || it.status == Status.RUNNING }
            }
        }
    }

    /** 加入一条下载任务并立刻开跑；同一地址已在排队 / 下载中时不重复加。 */
    fun enqueue(
        title: String,
        url: String,
        headers: Map<String, String>,
        audio: Boolean = false,
        videoUrl: String? = null,
        audioUrl: String? = null,
    ): Boolean {
        if (url.isBlank()) return false
        val duplicated = _tasks.value.any {
            it.url == url && (it.status == Status.QUEUED || it.status == Status.RUNNING)
        }
        if (duplicated) return false
        val task = Task(
            id = nextId(),
            title = title.ifBlank { url.take(40) },
            url = url,
            headers = headers,
            videoUrl = videoUrl?.takeIf { it.isNotBlank() },
            audioUrl = audioUrl?.takeIf { it.isNotBlank() },
            audio = audio,
            status = Status.QUEUED,
        )
        _tasks.update { listOf(task) + it }
        persist()
        start(task.id)
        return true
    }

    /** 失败 / 已取消的任务重新跑一遍。 */
    fun retry(id: Long) {
        val task = _tasks.value.firstOrNull { it.id == id } ?: return
        if (task.status == Status.QUEUED || task.status == Status.RUNNING) return
        update(id) { it.copy(status = Status.QUEUED, written = 0L, total = null, progressFraction = null, error = null) }
        persist()
        start(id)
    }

    /** 取消排队 / 下载中的任务；下载中的会中断并把半截文件清掉。 */
    fun cancel(id: Long) {
        val task = _tasks.value.firstOrNull { it.id == id } ?: return
        if (task.status != Status.QUEUED && task.status != Status.RUNNING) return
        jobs.remove(id)?.cancel()
        update(id) { it.copy(status = Status.CANCELLED, error = null) }
        persist()
    }

    /** 删除一条已结束的任务记录（不影响已保存的文件）。 */
    fun remove(id: Long) {
        val task = _tasks.value.firstOrNull { it.id == id } ?: return
        if (task.status == Status.QUEUED || task.status == Status.RUNNING) return
        _tasks.update { list -> list.filterNot { it.id == id } }
        persist()
    }

    /** 清空所有已结束的任务记录；进行中 / 排队中的保留。 */
    fun clearFinished() {
        _tasks.update { list ->
            list.filter { it.status == Status.QUEUED || it.status == Status.RUNNING }
        }
        persist()
    }

    private fun start(id: Long) {
        jobs[id] = scope.launch {
            val task = _tasks.value.firstOrNull { it.id == id } ?: return@launch
            update(id) { it.copy(status = Status.RUNNING) }
            val store = VideoDownloadStore(appContext)
            val downloader = MediaDownloader()
            val videoUrl = task.videoUrl?.takeIf { it.isNotBlank() }
            val audioUrl = task.audioUrl?.takeIf { it.isNotBlank() }
            val isDashPair = task.isDashPair
            // HLS 先看容器：普通分片合并出来是 MPEG-TS，fMP4 是 MP4，扩展名要跟着变
            val hlsContainer = if (!task.audio && !isDashPair && isHlsPlaylist(task.url)) {
                runCatching { downloader.hlsContainer(task.url, task.headers) }.getOrNull()
            } else {
                null
            }
            val fileName = if (isDashPair) {
                downloadableDashFileName(task.title, task.url)
            } else {
                downloadableFileName(
                    task.title,
                    task.url,
                    fallback = if (task.audio) "audio" else "video",
                    hlsContainer = hlsContainer,
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val target = if (task.audio) store.prepareAudio(fileName) else store.prepare(fileName)
                    try {
                        val written = when {
                            isDashPair -> DashMediaDownloader().download(
                                videoUrl = videoUrl.orEmpty(),
                                audioUrl = audioUrl.orEmpty(),
                                headers = task.headers,
                                cacheDir = appContext.cacheDir,
                                sink = target.open(),
                                onProgress = { fraction -> reportDashProgress(id, fraction) },
                            )
                            !task.audio && isHlsPlaylist(task.url) ->
                                downloader.downloadHls(task.url, task.headers, target.open()) { written, total ->
                                    reportProgress(id, written, total)
                                }
                            else ->
                                downloader.download(task.url, task.headers, target.open()) { written, total ->
                                    reportProgress(id, written, total)
                                }
                        }
                        target.finish()
                        target.location to written
                    } catch (e: CancellationException) {
                        target.abort()
                        throw e
                    } catch (e: Exception) {
                        target.abort()
                        throw e
                    }
                }
            }
            jobs.remove(id)
            result.fold(
                onSuccess = { (location, written) ->
                    update(id) {
                        it.copy(
                            status = Status.DONE,
                            written = written,
                            total = written,
                            progressFraction = null,
                            location = location,
                            error = null,
                        )
                    }
                },
                onFailure = { e ->
                    if (e is CancellationException) {
                        // cancel() 已经把状态写成 CANCELLED，这里不再覆盖
                        if (_tasks.value.firstOrNull { it.id == id }?.status == Status.RUNNING) {
                            update(id) { it.copy(status = Status.CANCELLED) }
                        }
                    } else {
                        update(id) {
                            it.copy(status = Status.FAILED, error = e.message ?: e.toString())
                        }
                    }
                },
            )
            persist()
        }
    }

    private fun reportProgress(id: Long, written: Long, total: Long?) {
        scope.launch {
            update(id) { it.copy(written = written, total = total, progressFraction = null) }
        }
    }

    private fun reportDashProgress(id: Long, fraction: Float) {
        scope.launch {
            update(id) { it.copy(progressFraction = fraction.takeIf { it >= 0f }) }
        }
    }

    private fun update(id: Long, transform: (Task) -> Task) {
        _tasks.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    /** 时间戳基础上避让已有 id，同一毫秒连加多条也不撞号。 */
    private fun nextId(): Long {
        var id = System.currentTimeMillis()
        val existing = _tasks.value.map { it.id }.toSet()
        while (id in existing) id++
        return id
    }

    private fun persist() {
        val array = JSONArray()
        _tasks.value.take(MAX_TASKS).forEach { task ->
            array.put(JSONObject().apply {
                put("id", task.id)
                put("title", task.title)
                put("url", task.url)
                put("audio", task.audio)
                put("videoUrl", task.videoUrl ?: "")
                put("audioUrl", task.audioUrl ?: "")
                put("progressFraction", task.progressFraction ?: 0)
                put("status", task.status.name)
                put("written", task.written)
                task.total?.let { put("total", it) }
                put("location", task.location ?: "")
                put("error", task.error ?: "")
                put("at", task.at)
                put("headers", JSONObject().apply {
                    task.headers.forEach { (name, value) -> put(name, value) }
                })
            })
        }
        prefs.edit().putString(KEY_TASKS, array.toString()).apply()
    }

    private fun loadTasks(): List<Task> {
        val raw = prefs.getString(KEY_TASKS, "[]") ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val headers = mutableMapOf<String, String>()
            obj.optJSONObject("headers")?.let { headObj ->
                headObj.keys().forEach { name -> headers[name] = headObj.optString(name) }
            }
            Task(
                id = obj.optLong("id"),
                title = obj.optString("title"),
                url = obj.optString("url"),
                headers = headers,
                videoUrl = obj.optString("videoUrl").ifBlank { null },
                audioUrl = obj.optString("audioUrl").ifBlank { null },
                audio = obj.optBoolean("audio"),
                progressFraction = if (obj.has("progressFraction") && obj.optDouble("progressFraction") > 0) {
                    obj.optDouble("progressFraction").toFloat()
                } else {
                    null
                },
                status = runCatching { Status.valueOf(obj.optString("status")) }.getOrDefault(Status.FAILED),
                written = obj.optLong("written"),
                total = obj.optLong("total").takeIf { it > 0 },
                location = obj.optString("location").ifBlank { null },
                error = obj.optString("error").ifBlank { null },
                at = obj.optLong("at"),
            )
        }.filter { it.url.isNotBlank() }
    }

    companion object {
        private const val PREFS_NAME = "resolve_tasks"
        private const val KEY_TASKS = "tasks"
        private const val MAX_TASKS = 50

        @Volatile
        private var instance: ResolveTaskCenter? = null

        /** 全应用一份：任务要跨页面存活，不能跟着某个 Composable 的 remember 走。 */
        fun get(context: Context): ResolveTaskCenter =
            instance ?: synchronized(this) {
                instance ?: ResolveTaskCenter(context.applicationContext).also { instance = it }
            }
    }
}