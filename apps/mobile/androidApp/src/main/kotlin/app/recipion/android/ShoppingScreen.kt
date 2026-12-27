package app.recipion.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.quantity.formatAmountForUnit
import app.recipion.shared.shopping.ShoppingBranchView
import app.recipion.shared.shopping.ShoppingItem
import app.recipion.shared.shopping.ShoppingItemStatus
import app.recipion.shared.shopping.ShoppingMemoViewModel
import app.recipion.shared.shopping.convertedAmountLabel
import kotlinx.coroutines.delay

private const val DECISION_NOTICE_MS = 8_000L

@Composable
fun ShoppingScreen(viewModel: ShoppingMemoViewModel, account: @Composable () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // 前面に戻ったときに、ほかの端末の変更を受け取る。
    LifecycleResumeEffect(viewModel) {
        viewModel.sync()
        onPauseOrDispose {}
    }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("買い物メモ", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            SortMenu(enabled = state.canSort, onSort = viewModel::sortByCategory)
            account()
        }

        PurchaseSyncStatus(state.purchaseSync, viewModel)

        SyncStatus(pendingCount = state.pendingCount, syncFailed = state.syncFailed)

        StoreViewBar(state, viewModel)

        LazyColumn(modifier = Modifier.weight(1f)) {
            val storeNames = state.stores.associate { it.id to it.name }

            // storeName は、店ごとの表示では見出しに出すので、行には出さない。
            fun rows(items: List<ShoppingItem>, storeName: (ShoppingItem) -> String?) {
                items(items, key = { it.id }) { item ->
                    ShoppingItemRow(item, storeName(item), viewModel)
                    HorizontalDivider()
                }
            }

            fun branches(views: List<ShoppingBranchView>) {
                items(views, key = { "branch-${it.branch.id}" }) { ShoppingBranchCard(it, storeNames, viewModel) }
            }

            if (state.isGroupedByStore) {
                state.storeGroups.forEach { group ->
                    item(key = "store-${group.store?.id}") {
                        val remaining = group.items.count { it.status == ShoppingItemStatus.Pending }

                        Text(
                            "${storeLabel(group.store)}（残り $remaining）",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    branches(group.branches)
                    rows(group.items, storeName = { null })
                }
            } else {
                branches(state.branches)
                rows(state.items, storeName = { storeNames[it.storeId] })
            }
        }

        if (!state.isLoading && state.items.isEmpty() && state.branches.isEmpty()) {
            Text("買うものを足してください", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
        }

        if (state.decidedBranchId != null) DecisionNotice(viewModel)

        state.errorMessage?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        }

        // 名前を打っている間は、足す欄に場所を空ける。
        if (state.checkedCount > 0 && !state.canAdd) {
            Button(onClick = viewModel::startPurchase, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text("チェックした${state.checkedCount}件を購入確定")
            }
        }

        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 名前を打ち始めたら、数量・単位・カテゴリの欄を開く。
            if (state.canAdd) {
                ShoppingItemDetailFields(state.addForm, viewModel::changeAddDraft, state.stores, viewModel::saveStore)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                IngredientNameField(
                    name = state.addForm.draft.name,
                    onNameChange = viewModel::renameAddDraft,
                    label = "買うもの",
                    imeAction = ImeAction.Done,
                    onDone = viewModel::add,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = viewModel::add, enabled = state.canAdd) { Text("足す") }
            }
        }
    }

    state.sheet?.let { ShoppingFormSheet(it, state.stores, viewModel) }

    state.purchaseStep?.let { PurchaseStepDialog(it, isGuest = state.isGuest, viewModel = viewModel) }

    state.guestAdoption?.let { adoption ->
        AlertDialog(
            onDismissRequest = viewModel::dismissGuestAdoption,
            title = { Text("ログインする前の買い物メモを移しますか") },
            text = {
                val memo = if (adoption.itemCount > 0) {
                    "ログインする前に書いた買い物メモ（まだ買っていない${adoption.itemCount}件と、店・条件つきのメモ）を、このアカウントのメモに移します。"
                } else {
                    "ログインする前に作った店・条件つきのメモを、このアカウントのメモに移します。"
                }
                val purchases = if (adoption.purchaseCount > 0) "買ったもの${adoption.purchaseCount}件は、在庫に入れます。" else ""

                Text("${memo}同じ名前の店は、1つにまとめます。$purchases")
            },
            dismissButton = { TextButton(onClick = viewModel::dismissGuestAdoption) { Text("今回は移さない") } },
            confirmButton = { TextButton(onClick = viewModel::adoptGuest) { Text("移す") } },
        )
    }
}

@Composable
private fun SyncStatus(pendingCount: Int, syncFailed: Boolean) {
    val message = when {
        syncFailed && pendingCount > 0 -> "オフラインのため、${pendingCount}件の変更をまだ送れていません"
        syncFailed -> "サーバーにつながりません。オフラインでも書けます"
        else -> null
    } ?: return

    Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun SortMenu(enabled: Boolean, onSort: (reversed: Boolean) -> Unit) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        TextButton(onClick = { expanded = true }, enabled = enabled) { Text("並べ替え") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            listOf("売り場順" to false, "逆回り" to true).forEach { (label, reversed) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        expanded = false
                        onSort(reversed)
                    },
                )
            }
        }
    }
}

// 条件を決めたあと、しばらく「元に戻す」を出す。
@Composable
private fun DecisionNotice(viewModel: ShoppingMemoViewModel) {
    LaunchedEffect(Unit) {
        delay(DECISION_NOTICE_MS)
        viewModel.dismissDecision()
    }

    Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("条件を決めました", modifier = Modifier.weight(1f))
        TextButton(onClick = viewModel::undoDecision) { Text("元に戻す") }
    }
}

@Composable
private fun ShoppingItemRow(item: ShoppingItem, storeName: String?, viewModel: ShoppingMemoViewModel) {
    val onToggle = { viewModel.toggle(item.id) }

    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = item.status == ShoppingItemStatus.Checked, onCheckedChange = { onToggle() })
        ShoppingItemText(item, storeName, modifier = Modifier.weight(1f))
        ItemMenu(item, viewModel)
    }
}

// 項目の名前と、量・在庫での量・店。
@Composable
fun ShoppingItemText(item: ShoppingItem, storeName: String?, modifier: Modifier = Modifier) {
    val converted = convertedAmountLabel(item.quantity, item.inventoryConversion)?.let { "（$it）" }.orEmpty()

    Column(modifier = modifier) {
        Text(item.name, textDecoration = if (item.status == ShoppingItemStatus.Checked) TextDecoration.LineThrough else null)
        Text(
            listOfNotNull(formatAmountForUnit(item.quantity, item.unitLabel) + converted, storeName).joinToString("・"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ItemMenu(item: ShoppingItem, viewModel: ShoppingMemoViewModel) {
    MoreMenu(item.name, listOf("編集" to { viewModel.startEdit(item.id) }, "削除" to { viewModel.delete(item.id) }))
}

@Composable
fun MoreMenu(name: String, actions: List<Pair<String, () -> Unit>>) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = "${name}のその他" },
        ) { Text("︙") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            actions.forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        expanded = false
                        action()
                    },
                )
            }
        }
    }
}
