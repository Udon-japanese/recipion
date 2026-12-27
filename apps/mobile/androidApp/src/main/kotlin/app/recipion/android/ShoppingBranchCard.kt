package app.recipion.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.recipion.shared.shopping.BranchSide
import app.recipion.shared.shopping.ShoppingBranch
import app.recipion.shared.shopping.ShoppingBranchView
import app.recipion.shared.shopping.ShoppingItem
import app.recipion.shared.shopping.ShoppingMemoViewModel
import app.recipion.shared.shopping.ShoppingSheetTarget

// 条件つきのメモの1枚。ふだんは、条件と「どちらにするか」だけ。「中身を見る」で、両方の側の材料を見て直せる。
@Composable
fun ShoppingBranchCard(view: ShoppingBranchView, storeNames: Map<String, String>, viewModel: ShoppingMemoViewModel) {
    val branch = view.branch
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var isRemoving by remember { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(view.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                MoreMenu(
                    name = view.title,
                    actions = listOf("条件を直す" to { viewModel.startEditBranch(view) }, "削除する" to { isRemoving = true }),
                )
            }

            Button(onClick = { viewModel.decideBranch(branch.id, BranchSide.Then) }, modifier = Modifier.fillMaxWidth()) {
                Text(decideLabel(branch.thenLabel, "はい", view.thenItems))
            }
            OutlinedButton(onClick = { viewModel.decideBranch(branch.id, BranchSide.Else) }, modifier = Modifier.fillMaxWidth()) {
                Text(decideLabel(branch.elseLabel, "いいえ", view.elseItems))
            }

            TextButton(onClick = { isOpen = !isOpen }) { Text(if (isOpen) "たたむ" else "中身を見る") }

            if (isOpen) {
                BranchSideItems(branch, BranchSide.Then, view.thenItems, storeNames, viewModel)
                BranchSideItems(branch, BranchSide.Else, view.elseItems, storeNames, viewModel)
            }
        }
    }

    if (isRemoving) {
        AlertDialog(
            onDismissRequest = { isRemoving = false },
            title = { Text("条件つきのメモを削除") },
            text = { Text("中のメモもすべて消えます。") },
            dismissButton = { TextButton(onClick = { isRemoving = false }) { Text("やめる") } },
            confirmButton = {
                TextButton(
                    onClick = {
                        isRemoving = false
                        viewModel.removeBranch(branch.id)
                    },
                ) { Text("削除する") }
            },
        )
    }
}

private fun decideLabel(label: String?, fallback: String, items: List<ShoppingItem>): String =
    "${label?.let { "${it}にする" } ?: fallback}（${items.size}件）"

fun sideTitle(branch: ShoppingBranch, side: BranchSide): String =
    if (side == BranchSide.Then) branch.thenLabel ?: "そうなら" else branch.elseLabel ?: "そうでなければ"

@Composable
private fun BranchSideItems(
    branch: ShoppingBranch,
    side: BranchSide,
    items: List<ShoppingItem>,
    storeNames: Map<String, String>,
    viewModel: ShoppingMemoViewModel,
) {
    val title = sideTitle(branch, side)

    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShoppingItemText(item, storeNames[item.storeId], modifier = Modifier.weight(1f))
                ItemMenu(item, viewModel)
            }
        }
        Row {
            TextButton(onClick = { viewModel.startAddToBranch(branch.id, side) }) { Text("＋ ${title}に足す") }
            TextButton(onClick = { viewModel.startBulkAdd(ShoppingSheetTarget.AddToBranch(branch.id, side)) }) {
                Text("まとめて追加")
            }
        }
    }
}
