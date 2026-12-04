package com.qzkt.timetable.ui.book

/**
 * 阅读页翻页方式（图书设置 → 阅读偏好里切换，全库共用）。
 *
 * 上下滚动沿用原来的 LazyColumn；三种分页模式共用同一个按屏分页器：
 * 先把段落按当前字号 / 行高 / 屏宽实测折行，再逐行装进一页，
 * 动画只作用在「整页」这一层，行本身不会被切一半。
 */
enum class PageMode(val label: String, val desc: String) {
    /** 默认：跟原来的阅读页一样，纵向连续滚动。 */
    SCROLL("上下", "连续滚动"),

    /** 整页水平推入推出（平移）。 */
    SLIDE("平移", "整页滑入"),

    /** 新页从右侧盖上来，像翻纸书。 */
    COVER("覆盖", "新页盖上"),

    /** 直接换页，没有动画，最省电。 */
    NONE("无", "直接切换");

    val paged: Boolean get() = this != SCROLL

    companion object {
        /** 持久化用的是 name；旧数据 / 未知值一律退回上下滚动。 */
        fun ofName(name: String): PageMode = entries.firstOrNull { it.name == name } ?: SCROLL
    }
}
