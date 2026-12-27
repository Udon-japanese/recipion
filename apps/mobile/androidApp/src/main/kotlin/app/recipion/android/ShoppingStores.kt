package app.recipion.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.recipion.shared.shopping.ShoppingMemoUiState
import app.recipion.shared.shopping.ShoppingMemoViewModel
import app.recipion.shared.shopping.ShoppingStore

private const val ANYWHERE = "どこでも"

fun storeLabel(store: ShoppingStore?): String = store?.name ?: ANYWHERE

// 店を足す・名前を変える。できなければ理由の文、できたら null を返す（足した店の ID は onAdded に渡す）。
typealias SaveStore = (name: String, editingId: String?, onAdded: (String) -> Unit) -> String?

// 買う店を、押して選ぶ（その場で、新しい店も足せる）。
@Composable
fun StoreChips(stores: List<ShoppingStore>, selectedId: String?, onSelect: (String?) -> Unit, saveStore: SaveStore) {
    var isAdding by remember { mutableStateOf(false) }

    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (listOf(null) + stores).forEach { store ->
            FilterChip(
                selected = store?.id == selectedId,
                onClick = { onSelect(store?.id) },
                label = { Text(storeLabel(store)) },
            )
        }
        FilterChip(selected = false, onClick = { isAdding = true }, label = { Text("＋ 店を足す") })
    }

    if (isAdding) {
        StoreNameDialog(store = null, onSave = { saveStore(it, null) { id -> onSelect(id) } }, onDismiss = { isAdding = false })
    }
}

// 一覧と店ごとの切り替えと、条件つきのメモを作るボタン。店ごとのときは、今いる店と、店の管理も出す。
@Composable
fun StoreViewBar(state: ShoppingMemoUiState, viewModel: ShoppingMemoViewModel) {
    var isManaging by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = !state.isGroupedByStore,
            onClick = { viewModel.setGroupedByStore(false) },
            label = { Text("一覧") },
        )
        FilterChip(
            selected = state.isGroupedByStore,
            onClick = { viewModel.setGroupedByStore(true) },
            label = { Text("店ごと") },
        )
        if (state.isGroupedByStore) {
            if (state.stores.isNotEmpty()) {
                CurrentStorePicker(state.stores, state.currentStoreId, viewModel::selectCurrentStore)
            }
            TextButton(onClick = { isManaging = true }) { Text("店の管理") }
        }
        TextButton(onClick = { viewModel.startBulkAdd() }) { Text("＋ まとめて追加") }
        TextButton(onClick = viewModel::startCreateBranch) { Text("＋ 条件つきのメモ") }
    }

    if (isManaging) {
        StoreManagerDialog(state.stores, viewModel::saveStore, viewModel::removeStore, onDismiss = { isManaging = false })
    }
}

@Composable
private fun CurrentStorePicker(stores: List<ShoppingStore>, currentId: String?, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }

    fun label(store: ShoppingStore?) = store?.name ?: "すべての店"

    Box {
        TextButton(onClick = { expanded = true }) { Text("今いる店：${label(stores.find { it.id == currentId })}") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf(null) + stores).forEach { store ->
                DropdownMenuItem(
                    text = { Text(label(store)) },
                    onClick = {
                        expanded = false
                        onSelect(store?.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun StoreManagerDialog(
    stores: List<ShoppingStore>,
    saveStore: SaveStore,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var isAdding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ShoppingStore?>(null) }
    var removing by remember { mutableStateOf<ShoppingStore?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("店の管理") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                stores.forEach { store ->
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(store.name, modifier = Modifier.weight(1f))
                        TextButton(onClick = { renaming = store }) { Text("名前を変更") }
                        TextButton(onClick = { removing = store }) { Text("削除") }
                    }
                }
                TextButton(onClick = { isAdding = true }) { Text("＋ 店を足す") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
    )

    if (isAdding) {
        StoreNameDialog(store = null, onSave = { saveStore(it, null) {} }, onDismiss = { isAdding = false })
    }
    renaming?.let { store ->
        StoreNameDialog(store, onSave = { saveStore(it, store.id) {} }, onDismiss = { renaming = null })
    }
    removing?.let { store ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("「${store.name}」を削除しますか") },
            text = { Text("この店の項目は「$ANYWHERE」になります。") },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("やめる") } },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemove(store.id)
                        removing = null
                    },
                ) { Text("削除する") }
            },
        )
    }
}

// 店の名前を聞く（store が null なら、新しい店）。onSave が理由の文を返したら、閉じずに見せる。
@Composable
private fun StoreNameDialog(store: ShoppingStore?, onSave: (String) -> String?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(store?.name.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (store == null) "店を足す" else "店の名前を変更") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    error = null
                },
                label = { Text("店の名前") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
        confirmButton = {
            TextButton(
                onClick = {
                    error = onSave(name)
                    if (error == null) onDismiss()
                },
            ) { Text(if (store == null) "足す" else "保存") }
        },
    )
}
