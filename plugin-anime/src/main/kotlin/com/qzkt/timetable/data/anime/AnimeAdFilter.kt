package com.qzkt.timetable.data.anime

/**
 * 第三方广告过滤。
 *
 * 采集站的片子常带第三方广告，广告的位置有三种，得分开处理：
 *
 * 1. **条目本身就是广告** —— 标题 / 备注 / 分类里写着「含广告」「加微信看片」这种。
 *    这种最干脆，直接当广告条目过滤掉。
 * 2. **片里插了贴片广告** —— 元数据看不出来，得看播放流。
 *    HLS 里广告段一般带 SCTE-35 的广告标记（[AnimeAdProbe]），
 *    探测到就把这条记下来，从列表里隐藏。
 * 3. **烧录进画面的广告** —— 从元数据和流结构都看不出来，
 *    只能靠用户在详情页手动标记（[AnimeAdFilter.isAd] 的第二路）。
 *
 * 判断原则：**宁可漏掉也不误伤**。真人剧的标题里出现「广告设计行业」这种词很常见，
 * 所以正文简介不参与判断，只看标题、备注、分类、标签和播放线路名。
 */
object AnimeAdFilter {

    /**
     * 标题 / 备注里的广告标记。
     *
     * 「广告」单独出现不算 —— 标题里出现「广告」多半是作品名的一部分；
     * 要带上「含 / 带 / 有 / 贴片 / 插播」这类修饰才算。
     */
    private val titleAdMarker = Regex(
        """(?:含|带|有|插入|插播|贴片|前贴|片头|片尾)广告|广告(?:片|贴片|位)|""" +
            """(?:加|联系|添加)\s*(?:微信|wx|vx|qq|QQ群)|微信看片|公众号|加群|私聊|代理招募|招商加盟""",
    )

    /**
     * 备注 / 分类 / 线路名里的广告标记。
     *
     * 这些字段是站点自己写的短标签，不会出现「广告设计行业」这种剧情用词，
     * 所以这里可以认「广告」两个字本身。
     */
    private val metaAdMarker = Regex("""广告|贴片|插播|推广|赞助|招商|商务合作|代理招募""")

    /**
     * 判断一条资源是不是「带第三方广告」。
     *
     * @param marked 用户手动标记过的条目 key（"source:id"），
     *               这是最可靠的一路 —— 片子里的广告只有用户自己看得见。
     */
    fun isAd(item: AnimeItem, marked: Set<String> = emptySet()): Boolean {
        if (marked.contains(itemKey(item))) return true
        val title = item.name + " " + item.remark
        if (titleAdMarker.containsMatchIn(title)) return true
        // 分类 / 标签是站点自己写的短标签，宽松一点
        return metaAdMarker.containsMatchIn(item.categoryMeta)
    }

    /** 条目的稳定 key（跨源唯一）。 */
    fun itemKey(item: AnimeItem): String = item.source + ":" + item.id

    /**
     * 列表过滤：AI 过滤之后，再把带第三方广告的条目去掉。
     *
     * 两个开关分开：AI 影视和第三方广告是两回事，用户可能只想关其中一个。
     */
    fun visible(
        items: List<AnimeItem>,
        aiEnabled: Boolean,
        adEnabled: Boolean,
        marked: Set<String> = emptySet(),
    ): List<AnimeItem> {
        val afterAi = if (aiEnabled) {
            items.filterNot { AnimeContentFilter.isAiGenerated(it) }
        } else {
            items
        }
        if (!adEnabled) return afterAi
        return afterAi.filterNot { isAd(it, marked) }
    }
}
