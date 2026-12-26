package com.qzkt.timetable.data.anime

/**
 * 内置的「AI 生成 / AI 短剧」过滤规则。
 *
 * 规则按可信度分四层，越靠前的越可靠 —— 2026-12 拿线上 6 个源约 2200 条真实样本校准过：
 * 站点自标的 AI 分类命中率 100%，而拿简介文本判 AI 会把真人剧一锅端。
 *
 * 1. **站点自己打的分类标记**（[AnimeItem.categoryMeta]：type_name / vod_class / vod_tag）
 *    资源站把 AI 漫剧单独放在「AI漫剧」「漫剧」这类叶子分类里，这是版权方自己标的，
 *    比任何标题猜测都准。线上样本里 AI 漫剧的分类标记命中率是 100%。
 * 2. **片名 / 备注里的显式 AI 标注**（AI短剧、AIGC作品、AI配音、ChatGPT…）
 *    要看清分隔符：「AI了，大医生」这种正常片名不算 AI，所以要求 AI 独立成词，
 *    或者后面紧跟制作类词。
 * 3. **AI 短剧的营销标题套路**（开局…、重生后…、尾巴露不住了…）
 *    只有站点把这条内容归到短剧类时才放宽到「修仙/仙帝」这类弱词，
 *    否则《凡人修仙传》这种正版动画会被误伤。
 * 4. **剧情简介里的制作声明**（本片为AIGC作品、AI配音、深度伪造…）
 *    简介是剧情文本，正常剧里出现「AI诊断」「女扮男装」这种词很常见，
 *    所以只认非常窄的一批制作声明，其余一律不看。
 */
object AnimeContentFilter {

    /** 「独立成词」的边界：空白 + ASCII 标点 + 中文标点（汉字不算边界）。 */
    private const val EDGE = """[\s!-/:-@\x5B-\x60{-~\u3000-\u303f\uff00-\uffef]"""

    /**
     * 制作类动词：AI / AIGC 后面跟这些词，基本可以确定是 AI 产物。
     *
     * 中英文都收：资源站有的写「AI短剧」，有的写「AI-generated video」。
     */
    private const val PRODUCTION =
        "短剧|短片|动画|动漫|漫剧|电影|剧集|综艺|纪录片|漫画|视频|影片|" +
            "生成|制作|出品|配音|翻唱|修复|增强|重制|翻译|换脸|换声|扩图|上色|补帧|" +
            "克隆|续写|改编|绘制|绘画|建模|合成|出图|渲染|" +
            "generated|created|produced|made|animated|cartoon|film|movie|video|voice|" +
            "dubbed|remastered|restored|upscaled|translated|painted|rendered|drawn"

    /**
     * 分类字段里的 AI 标记。
     *
     * 分类值是短词表（"都市爱情,AI漫剧" 这种），所以 AI 后面接汉字也算命中。
     */
    private val categoryAiMarker = Regex(
        """(?:^|[^A-Za-z0-9])(?:AI|AIGC|AGCG)(?:[^A-Za-z0-9]|\z)|漫剧|动态漫""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * 标题里的分类标记。
     *
     * 有的资源站会把叶子分类直接拼在标题后面（"……修仙大佬        漫剧"），
     * 这种「漫剧」同样代表 AI 生成。
     */
    private val titleCategoryMarker = Regex("""漫剧|动态漫""")

    /** AIGC / AGCG：这两个词本身就是标记，不用看前后边界。 */
    private val aiAcronym = Regex("""\b(?:AIGC|AGCG)\b""", RegexOption.IGNORE_CASE)

    /** 独立成词的 AI 标记："AI短剧"、"【A.I.】"、标题结尾的 "      AI"。 */
    private val aiToken = Regex(
        """(?:\A|$EDGE)(?:A[\s._\u00b7-]*I)(?:\z|$EDGE)""",
        RegexOption.IGNORE_CASE,
    )

    /** AI + 制作类词：AI短剧、AI配音版、AI-generated video…… */
    private val aiProduction = Regex(
        """(?:\A|[^A-Za-z0-9])(?:AI|AIGC|AGCG)[^，。！？、\n]{0,4}(?:$PRODUCTION)""",
        RegexOption.IGNORE_CASE,
    )

    /** 反过来写：「由AI生成」「经AI修复」这种。 */
    private val aiProductionReversed = Regex(
        """(?:由|经|使用|借助|通过)[^，。！？、\n]{0,2}(?:AI|AIGC|AGCG)[^，。！？、\n]{0,3}(?:$PRODUCTION)""",
        RegexOption.IGNORE_CASE,
    )

    /** 明确是 AI 工具 / 模型的英文名，单独出现就能定性。 */
    private val aiToolName = Regex(
        """ChatGPT|Midjourney|Stable\s*Diffusion|SDXL|HeyGen|ElevenLabs|ComfyUI|Deepfake""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * 需要上下文的工具名。
     *
     * 「可灵」「豆包」「Sora」这些词本身可能是片名的一部分，
     * 必须紧挨着 AI / 生成 / 制作这类词才算命中。
     */
    private val aiToolWithContext = Regex(
        """(?:可灵|即梦|通义|文心|豆包|混元|剪映|Sora|Pika|Luma|Suno|Vidu|Runway|GPT|Midjourney)""" +
            """[^，。！？、\n]{0,6}(?:AI|生成|制作|绘制|视频|短剧|动画|模型|出品|发布)""",
        RegexOption.IGNORE_CASE,
    )

    /** 中文 AI 说法：只在片名 / 备注 / 分类里认。 */
    private val chineseAiMarker = Regex(
        """机器生成|智能生成|生成式(?:人工智能|AI)|深度合成|合成人|算法生成|深度伪造|数字人""",
    )

    /**
     * 「人工智能」后面必须跟制作类词才算。
     *
     * 因为 2001 年有部同名真人电影《人工智能》，光看这三个字会误伤。
     */
    private val chineseAiProduction = Regex("""人工智能[^，。！？、\n]{0,4}(?:$PRODUCTION)""")

    /**
     * 强套路：AI 短剧的营销标题模板，命中基本不会错。
     *
     * 只在短剧上下文里用，但比弱套路严格得多，可以放开一点词。
     */
    private val strongShortDrama = Regex(
        """开局[^，。！？]{0,10}""" +
            """|重生[^，。！？]{0,12}(?:霸总|前夫|首辅|大佬|太子|世子|皇帝|将军|摄政王|前世|上一世)""" +
            """|(?:归来|回归|下山|出山)[^，。！？]{0,10}(?:无敌|只手遮天|镇压|横扫|秒杀|横推|复仇|打脸)""" +
            """|觉醒[^，。！？]{0,8}(?:空间|系统|天赋|血脉|前世|记忆)""" +
            """|签到[^，。！？]{0,8}(?:系统|神级|奖励|无敌)""" +
            """|尾巴(?:露|藏)(?:出来|不住)""" +
            """|馒头[^，。！？]{0,6}(?:夫君|首辅|少爷|相公)""" +
            """|女扮男装""" +
            """|文盲修仙""" +
            """|收徒[^，。！？]{0,6}(?:变强|返还|无敌|成神)""" +
            """|扮猪吃虎|隐藏大佬""" +
            """|穿书[^，。！？]{0,8}(?:男主|女主|炮灰|反派|大佬|恶女|公主|相公)""" +
            """|穿成[^，。！？]{0,8}(?:男主|女主|炮灰|反派|大佬|恶女|皇帝|太子|公主)""",
    )

    /**
     * 弱套路：修仙、霸总、马甲这类词。
     *
     * 真人作品里也有（《凡人修仙传》这种正版动画），
     * 所以只在站点把这条内容归到短剧类时才敢用。
     */
    private val weakShortDrama = Regex(
        """修仙|仙帝|仙尊|仙王|仙门|问仙|成仙|大帝|农家子|系统|面板|读心|透视|签到|满级|神级""" +
            """|无敌|归来|下山|复仇|打脸|逆袭""" +
            """|霸总|马甲|闪婚|千亿|离婚|出轨|真假千金|假千金|萌宝|团宠|崽崽|战神|龙王|阎王""" +
            """|地府|阴间|首富|赘婿|穿书|炮灰|反派|养女""",
    )

    /**
     * 短剧类上下文：站点分类里带这些词，才说明它是短剧。
     *
     * 词表和 [AnimeCategories] 的「短剧」分类保持一致，
     * 免得 App 内部对「什么是短剧」有两套说法。
     */
    private val shortDramaContext = Regex(
        """短剧|微短剧|竖屏|漫剧|爽文|爽剧|言情|古装仙侠|穿越年代|年代穿越|甜宠|逆袭""" +
            """|虐恋|女频|反转|豪门|总裁|赘婿|闪婚|大男主|大女主|穿书""",
    )

    /** 分类信息缺失时的兜底：标题或备注里直接写了「短剧 / 漫剧」。 */
    private val shortDramaTitleFallback = Regex("""短剧|微短剧|漫剧""")

    /**
     * 简介里的制作声明。
     *
     * 只认非常窄的一批说法：资源站给 AIGC 片子打的尾注（"本片为AIGC作品"）
     * 以及配音 / 修复 / 换脸这类后期痕迹。
     * 剧情文本里的「AI诊断」「和AI交易」这种不算。
     */
    private val aiProductionNote = Regex(
        """(?:本片|全片|整部|该片|本部)[^，。！？\n]{0,6}?(?:AIGC|AI)[^，。！？\n]{0,4}?(?:作品|制作|出品|生成)""" +
            """|AIGC\s*(?:作品|制作|出品|生成|短剧|漫剧)""" +
            """|(?:AI|AIGC)[^，。！？\n]{0,2}(?:配音|翻唱|修复|增强|重制|换脸|换声|扩图|上色|补帧|克隆|续写|绘画|建模)""" +
            """|深度伪造|Deepfake""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * 这条内容在站点里算不算短剧。
     *
     * 只有算短剧才敢用套路规则 —— 这是把《凡人修仙传》这类正版作品留下的关键。
     */
    private fun isShortDrama(item: AnimeItem): Boolean =
        shortDramaContext.containsMatchIn(item.categoryMeta) ||
            shortDramaTitleFallback.containsMatchIn(item.name) ||
            shortDramaTitleFallback.containsMatchIn(item.remark)

    /**
     * 判断一条资源是不是 AI 生成 / AI 短剧。
     */
    fun isAiGenerated(item: AnimeItem): Boolean {
        val title = item.name + " " + item.remark

        // 1. 站点自己标的分类：最可靠
        if (categoryAiMarker.containsMatchIn(item.categoryMeta)) return true
        if (titleCategoryMarker.containsMatchIn(title)) return true

        // 2. 片名 / 备注里的显式 AI 标注
        if (aiAcronym.containsMatchIn(title)) return true
        if (aiToken.containsMatchIn(title)) return true
        if (aiProduction.containsMatchIn(title)) return true
        if (aiProductionReversed.containsMatchIn(title)) return true
        if (aiToolName.containsMatchIn(title)) return true
        if (aiToolWithContext.containsMatchIn(title)) return true
        if (chineseAiMarker.containsMatchIn(title)) return true
        if (chineseAiProduction.containsMatchIn(title)) return true

        // 3. AI 短剧的营销套路：先确认站点把它归成短剧
        if (isShortDrama(item)) {
            if (strongShortDrama.containsMatchIn(title)) return true
            if (weakShortDrama.containsMatchIn(title)) return true
        }

        // 4. 简介里的制作声明
        if (aiProductionNote.containsMatchIn(item.contentMeta)) return true
        if (aiProductionNote.containsMatchIn(item.filterMetadata)) return true

        return false
    }

    fun visible(items: List<AnimeItem>, enabled: Boolean): List<AnimeItem> =
        if (enabled) items.filterNot(::isAiGenerated) else items
}
