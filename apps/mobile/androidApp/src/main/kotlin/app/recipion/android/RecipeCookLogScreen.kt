package app.recipion.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.api.gen.RecipeCookEntry
import app.recipion.shared.recipe.RecipeCookLogViewModel

// つくった記録（日付ごと、新しい順）。
@Composable
internal fun RecipeCookLogScreen(
    viewModel: RecipeCookLogViewModel,
    listState: LazyListState,
    onOpen: (publicId: String) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TextButton(onClick = onBack) { Text("← 戻る") }
        Text(
            "つくった記録",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
        )

        if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        state.errorMessage?.let {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::refresh) { Text("もう一度読み込む") }
            }
        }

        if (state.entries?.isEmpty() == true) {
            Text("レシピの「つくった！」を押すと、ここに並びます。", modifier = Modifier.padding(16.dp))
        }

        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            state.days.forEach { day ->
                item(key = day.label) {
                    Text(
                        day.label,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).semantics { heading() },
                    )
                }
                items(day.entries, key = { it.id }) { entry ->
                    CookEntryRow(entry, onOpen)
                    HorizontalDivider()
                }
            }

            if (state.hasMore) {
                item(key = "more") {
                    OutlinedButton(
                        onClick = viewModel::loadMore,
                        enabled = !state.isLoading,
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    ) { Text("もっと見る") }
                }
            }
        }
    }
}

@Composable
private fun CookEntryRow(entry: RecipeCookEntry, onOpen: (publicId: String) -> Unit) {
    // 削除されたか、見られなくなったレシピは、開けない。
    val opening = entry.publicId?.let { id -> Modifier.clickable { onOpen(id) } } ?: Modifier

    Column(modifier = Modifier.fillMaxWidth().then(opening).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(entry.recipeName)
        Text(
            listOfNotNull(
                entry.yieldText.ifEmpty { null },
                "（見つからないレシピ）".takeIf { entry.publicId == null },
                entry.author?.let { "${it.name}（@${it.handle}）" },
            ).joinToString("・"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
