package com.qzkt.timetable.ui.book

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qzkt.timetable.data.book.BookStore

/**
 * 插件版图书入口：一个工件里装下书架 / 书源 / 阅读器三页（原 app 里是三条 navController 路由）。
 *
 * ComposableToolScreen 的页面工厂只有 onBack 参数，页内导航用 rememberSaveable 状态切换；
 * ViewModel 绑定在同一个 NavBackStackEntry 上，三页共享一份书架状态。
 * 书架页的 onBack 是返回 app（工具页），子页面的 onBack 是回到书架。
 */
@Composable
fun BookRoot(store: BookStore, onBack: () -> Unit) {
    val viewModel: BookViewModel = viewModel(factory = BookViewModelFactory(store))
    var showSources by rememberSaveable { mutableStateOf(false) }
    var readerBookId by rememberSaveable { mutableStateOf<String?>(null) }
    var readerIndex by rememberSaveable { mutableStateOf(-1) }

    when {
        readerBookId != null -> ReaderScreen(
            bookId = readerBookId.orEmpty(),
            initialIndex = readerIndex.takeIf { it >= 0 },
            viewModel = viewModel,
            onBack = {
                readerBookId = null
                readerIndex = -1
            },
        )
        showSources -> BookSourceScreen(
            viewModel = viewModel,
            onBack = { showSources = false },
        )
        else -> BookshelfScreen(
            viewModel = viewModel,
            onBack = onBack,
            onOpenBook = { id ->
                readerBookId = id
                readerIndex = -1
            },
            onOpenBookmark = { id, index ->
                readerBookId = id
                readerIndex = index
            },
            onManageSources = { showSources = true },
        )
    }
}
