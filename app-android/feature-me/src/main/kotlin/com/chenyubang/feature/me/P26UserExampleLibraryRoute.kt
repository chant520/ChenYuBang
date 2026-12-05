package com.chenyubang.feature.me

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.chenyubang.core.data.AppDatabase

/** P26 路由入口：只读订阅全量录入题，revision 变化时回读；点行进 P10（由 app 提供回调）。 */
@Composable
fun P26UserExampleLibraryRoute(
    database: AppDatabase,
    revision: Long = 0,
    onOpenExample: (String) -> Unit = {},
) {
    val factory =
        remember(database) {
            viewModelFactory {
                initializer {
                    P26UserExampleLibraryViewModel(
                        loadExamples = { database.mistakeQueryDao().userExamplesByTime() },
                    )
                }
            }
        }
    val model: P26UserExampleLibraryViewModel = viewModel(key = "p26-user-example-library", factory = factory)
    val state by model.state.collectAsState()
    LaunchedEffect(revision) { model.load() }
    P26UserExampleLibraryContent(
        state = state,
        onOpenExample = onOpenExample,
        onRetry = model::load,
    )
}
