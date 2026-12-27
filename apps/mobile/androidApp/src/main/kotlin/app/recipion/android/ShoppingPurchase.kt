package app.recipion.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.recipion.shared.inventory.PurchaseSyncResult
import app.recipion.shared.inventory.RejectedPurchase
import app.recipion.shared.inventory.hint
import app.recipion.shared.quantity.formatAmountForUnit
import app.recipion.shared.shopping.PurchaseAmountDraft
import app.recipion.shared.shopping.PurchaseQuestion
import app.recipion.shared.shopping.PurchaseStep
import app.recipion.shared.shopping.ShoppingMemoViewModel
import app.recipion.shared.shopping.toPurchaseAmount
import app.recipion.shared.shopping.totalLabel

// 購入の確定の途中の画面（確かめる・在庫に入れる量を聞く）。
@Composable
fun PurchaseStepDialog(step: PurchaseStep, isGuest: Boolean, viewModel: ShoppingMemoViewModel) {
    when (step) {
        is PurchaseStep.AskAmounts -> PurchaseAmountSheet(step.questions, viewModel)
        is PurchaseStep.Confirm -> AlertDialog(
            onDismissRequest = viewModel::cancelPurchase,
            title = { Text("購入を確定しますか") },
            text = {
                Text(
                    if (isGuest) {
                        "チェックした${step.trackedCount}件を購入済みにします。ログインすると在庫に入れられます。"
                    } else {
                        "チェックした${step.trackedCount}件を購入済みにして、在庫に入れます。"
                    },
                )
            },
            dismissButton = { TextButton(onClick = viewModel::cancelPurchase) { Text("やめる") } },
            confirmButton = { TextButton(onClick = viewModel::confirmPurchase) { Text("購入確定") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PurchaseAmountSheet(questions: List<PurchaseQuestion>, viewModel: ShoppingMemoViewModel) {
    ModalBottomSheet(
        onDismissRequest = viewModel::cancelPurchase,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("在庫に入れる量を教えてください", style = MaterialTheme.typography.titleMedium)
            Text(
                "買ったものが在庫でいくつになるかを教えてください。パッケージの内容量を見て、数と単位を入れてください。",
                style = MaterialTheme.typography.bodyMedium,
            )

            questions.forEach { question ->
                PurchaseAmountFields(question) { viewModel.changePurchaseAmount(question.item.id, it) }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = viewModel::cancelPurchase) { Text("やめる") }
                Button(onClick = viewModel::confirmPurchase) { Text("購入確定") }
            }
        }
    }
}

@Composable
private fun PurchaseAmountFields(question: PurchaseQuestion, onChange: (PurchaseAmountDraft) -> Unit) {
    val item = question.item
    val draft = question.draft
    // 欄を直したら、選んだチップを外す。
    val edited = draft.copy(choice = null)
    val bought = draft.choice?.let { formatAmountForUnit(it.quantity, it.unitLabel) } ?: formatAmountForUnit(item.quantity, item.unitLabel)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${item.name}（買った数 $bought）", style = MaterialTheme.typography.titleSmall)
        question.stockUnit?.let { Text(it.hint(), style = MaterialTheme.typography.bodySmall) }

        ChipRow(question.choices, label = { it.label }, isSelected = { it == draft.choice }) { choice ->
            choice.toPurchaseAmount()?.let(onChange)
        }

        if (!draft.isPresence) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft.quantityText,
                    onValueChange = { onChange(edited.copy(quantityText = it)) },
                    label = { Text("1つあたりの数") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = draft.unitLabel,
                    onValueChange = { onChange(edited.copy(unitLabel = it)) },
                    label = { Text("単位") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            ChipRow(question.units, label = { it }, isSelected = { it == draft.unitLabel }) {
                onChange(edited.copy(unitLabel = it))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().clickable { onChange(edited.copy(isPresence = !draft.isPresence)) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = draft.isPresence, onCheckedChange = { onChange(edited.copy(isPresence = it)) })
            Text("量を数えない（あるか、ないかだけ見る）")
        }

        draft.totalLabel(item)?.let { Text("在庫に入る量：$it", style = MaterialTheme.typography.bodyMedium) }
        question.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun <T> ChipRow(options: List<T>, label: (T) -> String, isSelected: (T) -> Boolean, onSelect: (T) -> Unit) {
    if (options.isEmpty()) return

    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(selected = isSelected(option), onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}

// 買ったものを在庫へ送った結果。
@Composable
fun PurchaseSyncStatus(result: PurchaseSyncResult, viewModel: ShoppingMemoViewModel) {
    var discarding by remember { mutableStateOf<RejectedPurchase?>(null) }

    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        if (result.syncedCount > 0) {
            Text("${result.syncedCount}件の在庫を反映しました", style = MaterialTheme.typography.bodySmall)
        }

        result.problem?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = viewModel::sync) { Text("再試行") }
            }
        }

        result.rejected.forEach { rejected ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    rejected.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { discarding = rejected }) { Text("在庫に入れない") }
            }
        }
    }

    discarding?.let { rejected ->
        AlertDialog(
            onDismissRequest = { discarding = null },
            title = { Text("在庫に入れずに消しますか") },
            text = { Text("買い物メモの購入はそのままで、在庫には入りません。") },
            dismissButton = { TextButton(onClick = { discarding = null }) { Text("やめる") } },
            confirmButton = {
                TextButton(
                    onClick = {
                        discarding = null
                        viewModel.discardPurchase(rejected.transactionId)
                    },
                ) { Text("消す") }
            },
        )
    }
}
