package com.qzkt.timetable.data.book

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.bookDataStore: DataStore<Preferences> by preferencesDataStore(name = "qzkt_books")

@Serializable
private data class BookStoreData(
    /** 选中的在线书源 key（对应 BookSources.byKey）。 */
    val sourceKey: String = BookSources.DEFAULT_KEY,
    val books: List<Book> = emptyList(),
    /** 阅读页正文字号（sp），全库共用。 */
    val readerFontSize: Int = 18,
    /** 阅读页夜间模式。 */
    val readerNight: Boolean = false,
    /** 用户自定义的在线书源（配置驱动）。 */
    val customSources: List<CustomBookSource> = emptyList(),
    /** 阅读主题名（ReaderTheme.name）：PAPER / CREAM / GREEN / NIGHT / ASH。 */
    val readerTheme: String = "PAPER",
    /** 正文字体：true = 衬线（宋体），false = 无衬线。 */
    val readerSerif: Boolean = true,
    /** 翻页方式名（PageMode.name）：SCROLL / SLIDE / COVER / NONE。 */
    val readerPageMode: String = "SCROLL",
    /** 阅读页收藏的书签。 */
    val bookmarks: List<Bookmark> = emptyList(),
)

/** 书架上的一本书：kind = local（txt 文件）或 online（在线书源）。 */
@Serializable
data class Book(
    val id: String,
    val name: String,
    /** local：content:// 地址；online：书籍落地页路径。 */
    val uri: String,
    val addedAt: Long,
    val kind: String = "local",
    /** online 用：书源 key。 */
    val sourceKey: String = "",
    /** online 用：书籍落地页路径。 */
    val bookUrl: String = "",
    val author: String = "",
    val cover: String = "",
    /** 读到的位置：local 是段落下标，online 是章节下标（0 起）。 */
    val lastIndex: Int = 0,
    /** local：段落总数；online：章节总数。 */
    val lastParagraphTotal: Int = 0,
)

/**
 * 一个书签：记住「哪本书的哪个位置」。
 *
 * 本地书记段落下标，在线书记章节下标（两种书的下标体系不一样，统一用 index 存，
 * 靠 bookId 区分）。
 */
@Serializable
data class Bookmark(
    val id: String,
    /** 属于哪本书（[Book.id]）。 */
    val bookId: String,
    val bookName: String,
    /** 本地书：段落下标；在线书：章节下标。 */
    val index: Int,
    /** 位置标题：在线书是章节名，本地书是所在章节名。 */
    val title: String,
    /** 正文首句，列表里一眼认出是哪儿。 */
    val excerpt: String,
    val createdAt: Long,
)

/**
 * 把新书签并进现有列表。
 *
 * 同一本书的**同一个位置**算同一条：就地更新（补摘要、刷新时间），不重复堆一条。
 * 连着点两次书签按钮不该出现两条一模一样的记录。
 */
internal fun mergeBookmark(existing: List<Bookmark>, incoming: Bookmark): List<Bookmark> {
    val same = existing.firstOrNull {
        it.bookId == incoming.bookId && it.index == incoming.index
    }
    val kept = existing.filterNot {
        it.bookId == incoming.bookId && it.index == incoming.index
    }
    val merged = if (same != null) {
        same.copy(
            title = incoming.title.ifBlank { same.title },
            excerpt = incoming.excerpt.ifBlank { same.excerpt },
            createdAt = incoming.createdAt,
        )
    } else {
        incoming
    }
    return kept + merged
}

/** 本地 TXT 书架 + 在线书源 + 阅读设置。 */
class BookStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val booksKey = stringPreferencesKey("books_json")
    private val fontSizeKey = intPreferencesKey("reader_font_size")
    private val nightKey = booleanPreferencesKey("reader_night")
    private val sourceKeyKey = stringPreferencesKey("book_source_key")

    private val data: Flow<BookStoreData> = context.bookDataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs -> decode(prefs[booksKey]) }

    /** 书架，最新导入的在前。 */
    val books: Flow<List<Book>> = data.map { it.books.sortedByDescending { b -> b.addedAt } }

    /** 选中的在线书源 key。 */
    val selectedSource: Flow<String> = data.map { it.sourceKey }

    /** 切换在线书源（设置页用）。 */
    suspend fun selectSource(sourceKey: String) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(sourceKey = sourceKey),
            )
        }
    }

    val readerFontSize: Flow<Int> = data.map { it.readerFontSize }

    val readerNight: Flow<Boolean> = data.map { it.readerNight }

    /** 用户自定义的在线书源。 */
    val customSources: Flow<List<CustomBookSource>> = data.map { it.customSources }

    /** 添加 / 覆盖一个自定义源（按 baseUrl 去重）。 */
    suspend fun addCustomSource(source: CustomBookSource) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            val rest = existing.customSources.filterNot { it.key == source.key }
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(customSources = rest + source),
            )
        }
    }

    suspend fun removeCustomSource(key: String) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            // 删掉的正好是当前选中的源：退回内置的第一个，避免书城指向一个不存在的源
            val fallback = if (existing.sourceKey == key) {
                BookSources.all.first().key
            } else {
                existing.sourceKey
            }
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(
                    customSources = existing.customSources.filterNot { it.key == key },
                    sourceKey = fallback,
                ),
            )
        }
    }

    /** 导入一本书；同一地址重复导入只更新名字。返回书籍 id。 */
    suspend fun addBook(name: String, uri: String): String {
        val existing = data.firstOrNull() ?: BookStoreData()
        val id = existing.books.firstOrNull { it.uri == uri }?.id ?: UUID.randomUUID().toString()
        val updated = existing.copy(
            books = existing.books
                .filterNot { it.uri == uri } + Book(
                id = id,
                name = name,
                uri = uri,
                addedAt = System.currentTimeMillis(),
                lastIndex = existing.books.firstOrNull { it.uri == uri }?.lastIndex ?: 0,
                lastParagraphTotal = existing.books.firstOrNull { it.uri == uri }?.lastParagraphTotal ?: 0,
            ),
        )
        context.bookDataStore.edit { prefs -> prefs[booksKey] = json.encodeToString(BookStoreData.serializer(), updated) }
        return id
    }

    /** 导入一本在线书（书城点开时）；同一落地页重复添加只更新信息并保留进度。返回书籍 id。 */
    suspend fun addOnlineBook(book: OnlineBook): String {
        val existing = data.firstOrNull() ?: BookStoreData()
        val id = existing.books
            .firstOrNull { it.kind == "online" && it.bookUrl == book.bookUrl }?.id
            ?: UUID.randomUUID().toString()
        val previous = existing.books.firstOrNull { it.id == id }
        val updated = existing.copy(
            books = existing.books.filterNot { it.id == id } + Book(
                id = id,
                name = book.name,
                uri = book.bookUrl,
                addedAt = previous?.addedAt ?: System.currentTimeMillis(),
                kind = "online",
                sourceKey = book.sourceKey,
                bookUrl = book.bookUrl,
                author = book.author ?: "",
                cover = book.cover ?: "",
                lastIndex = previous?.lastIndex ?: 0,
                lastParagraphTotal = previous?.lastParagraphTotal ?: 0,
            ),
        )
        context.bookDataStore.edit { prefs -> prefs[booksKey] = json.encodeToString(BookStoreData.serializer(), updated) }
        return id
    }

    suspend fun removeBook(id: String) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(books = existing.books.filterNot { it.id == id }),
            )
        }
    }

    /** 记录阅读进度（段落下标）。 */
    suspend fun saveProgress(id: String, lastIndex: Int, paragraphTotal: Int) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(
                    books = existing.books.map { book ->
                        if (book.id == id) {
                            book.copy(lastIndex = lastIndex, lastParagraphTotal = paragraphTotal)
                        } else {
                            book
                        }
                    },
                ),
            )
        }
    }

    suspend fun setReaderFontSize(size: Int) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(readerFontSize = size.coerceIn(14, 30)),
            )
        }
    }

    suspend fun setReaderNight(night: Boolean) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                // 夜间开关和主题联动：开夜间切到 NIGHT，关掉回到 PAPER
                existing.copy(
                    readerNight = night,
                    readerTheme = if (night) "NIGHT" else if (existing.readerTheme == "NIGHT") "PAPER" else existing.readerTheme,
                ),
            )
        }
    }

    /** 阅读主题名（ReaderTheme.name）。 */
    val readerTheme: Flow<String> = data.map { it.readerTheme }

    suspend fun setReaderTheme(theme: String) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(
                    readerTheme = theme,
                    // 选夜间主题等于开夜间模式，选别的主题等于关掉
                    readerNight = theme == "NIGHT",
                ),
            )
        }
    }

    /** 正文字体：衬线 / 无衬线。 */
    val readerSerif: Flow<Boolean> = data.map { it.readerSerif }

    suspend fun setReaderSerif(serif: Boolean) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(readerSerif = serif),
            )
        }
    }

    /** 翻页方式名（PageMode.name）。 */
    val readerPageMode: Flow<String> = data.map { it.readerPageMode }

    suspend fun setReaderPageMode(mode: String) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(readerPageMode = mode),
            )
        }
    }

    /** 全部书签，最新的在前。 */
    val bookmarks: Flow<List<Bookmark>> = data.map { list ->
        list.bookmarks.sortedByDescending { it.createdAt }
    }

    /**
     * 添加书签。
     *
     * 同一本书的同一个位置已经有书签时**就地更新**（补上摘要、刷新时间），
     * 不重复堆一条 —— 连着点两次书签按钮不该出现两条一样的。
     */
    suspend fun addBookmark(bookmark: Bookmark) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(bookmarks = mergeBookmark(existing.bookmarks, bookmark)),
            )
        }
    }

    /** 删掉一个书签。 */
    suspend fun removeBookmark(id: String) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(bookmarks = existing.bookmarks.filterNot { it.id == id }),
            )
        }
    }

    /** 清空书架（保留阅读偏好与书源选择；txt 文件本体不受影响）。 */
    suspend fun clearAllBooks() {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(books = emptyList()),
            )
        }
    }

    /** Remove all bookshelf metadata and preferences; imported files remain in their original locations. */
    suspend fun clearPluginData() {
        context.bookDataStore.edit { it.clear() }
    }

    /** 备份恢复：整体替换书架、书源选择和阅读偏好（进度在 books 里一并回来）。 */
    suspend fun restore(
        sourceKey: String?,
        readerFontSize: Int?,
        readerNight: Boolean?,
        books: List<Book>,
    ) {
        context.bookDataStore.edit { prefs ->
            val existing = decode(prefs[booksKey])
            prefs[booksKey] = json.encodeToString(
                BookStoreData.serializer(),
                existing.copy(
                    sourceKey = sourceKey ?: existing.sourceKey,
                    books = books,
                    readerFontSize = readerFontSize?.coerceIn(14, 30) ?: existing.readerFontSize,
                    readerNight = readerNight ?: existing.readerNight,
                ),
            )
        }
    }

    private fun decode(raw: String?): BookStoreData {
        val stored = raw?.let { runCatching { json.decodeFromString(BookStoreData.serializer(), it) }.getOrNull() }
            ?: BookStoreData()
        return stored.copy(sourceKey = normalizeBookSourceKey(stored.sourceKey))
    }
}

/**
 * 已废弃的书源 key 迁移到现在的默认源。
 *
 * 2026-12 清理书源时下线了古腾堡（gutendex API）/ 维基文库 / 互联网档案馆：
 * 这三个站在实测网络里连不通，留着只会让用户点了就报错。
 * 老用户存过的这三个 key 自动换成默认源，不用手动重选。
 */
internal fun normalizeBookSourceKey(key: String): String =
    if (key == "kunnu8" || key in BookSources.RETIRED_BOOK_SOURCE_KEYS) BookSources.DEFAULT_KEY else key
