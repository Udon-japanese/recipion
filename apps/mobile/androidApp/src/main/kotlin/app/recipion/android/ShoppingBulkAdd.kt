package app.recipion.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.recipion.shared.shopping.ShoppingBranch
import app.recipion.shared.shopping.ShoppingBulkAdd
import app.recipion.shared.shopping.ShoppingBulkLine
import app.recipion.shared.shopping.ShoppingMemoViewModel
import app.recipion.shared.shopping.ShoppingStore
import app.recipion.shared.shopping.completeShoppingMemo

// 買うものを1行に1つ書いて（貼り付けて）、読み取った結果を確かめてから、まとめて足すシート。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingBulkAddSheet(bulk: ShoppingBulkAdd, branch: ShoppingBranch?, stores: List<ShoppingStore>, viewModel: ShoppingMemoViewModel) {
    var isPreview by rememberSaveable { mutableStateOf(false) }
    // 変換中の範囲とカーソルは画面で持ち、文字だけを ViewModel に渡す。
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(bulk.text, TextRange(bulk.text.length)))
    }

    ModalBottomSheet(
        onDismissRequest = viewModel::closeBulkAdd,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.imePadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val side = bulk.branch?.side

            Text(
                if (branch != null && side != null) "${sideTitle(branch, side)}にまとめて追加" else "まとめて追加",
                style = MaterialTheme.typography.titleMedium,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !isPreview, onClick = { isPreview = false }, label = { Text("入力") })
                FilterChip(selected = isPreview, onClick = { isPreview = true }, label = { Text("確認 ${bulk.lines.size}") })
            }

            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isPreview) {
                    BulkPreview(bulk.lines, stores)
                } else {
                    BulkTextField(
                        field = field,
                        stores = stores,
                        onChange = { next ->
                            val isTextChanged = next.text != field.text

                            field = next
                            if (isTextChanged) viewModel.changeBulkText(next.text)
                        },
                    )
                }
                if (bulk.unknownStoreNames.isNotEmpty()) UnknownStores(bulk.unknownStoreNames, viewModel::addBulkStore)
            }

            bulk.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Button(
                onClick = viewModel::saveBulkAdd,
                enabled = bulk.lines.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            ) { Text("${bulk.lines.size}件を追加") }
        }
    }
}

@Composable
private fun BulkTextField(field: TextFieldValue, stores: List<ShoppingStore>, onChange: (TextFieldValue) -> Unit) {
    val isComposing = field.composition != null
    val completion = remember(field.text, field.selection, isComposing, stores) {
        if (field.selection.collapsed) completeShoppingMemo(field.text, field.selection.end, stores, isComposing) else null
    }

    // 候補は、キーボードの変換候補と重ならないように、欄の上に出す。
    if (completion != null) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            completion.suggestions.forEach { suggestion ->
                SuggestionChip(
                    onClick = {
                        val (text, caret) = completion.apply(field.text, suggestion)

                        onChange(TextFieldValue(text, TextRange(caret)))
                    },
                    label = { Text(if (suggestion.isStore) "店：${suggestion.label}" else suggestion.label) },
                )
            }
        }
    }

    OutlinedTextField(
        value = field,
        onValueChange = onChange,
        label = { Text(ShoppingBulkAdd.label) },
        placeholder = { Text(ShoppingBulkAdd.placeholder) },
        supportingText = { Text(ShoppingBulkAdd.hint) },
        minLines = 6,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun UnknownStores(names: List<String>, onAdd: (String) -> Unit) {
    Text(ShoppingBulkAdd.unknownStoresHint, style = MaterialTheme.typography.bodySmall)
    names.forEach { name -> OutlinedButton(onClick = { onAdd(name) }) { Text("＋ 「$name」を店に追加") } }
}

@Composable
private fun BulkPreview(lines: List<ShoppingBulkLine>, stores: List<ShoppingStore>) {
    if (lines.isEmpty()) Text(ShoppingBulkAdd.emptyPreview)

    val storeNames = stores.associate { it.id to it.name }

    lines.forEach { line ->
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row {
                Text(line.name, modifier = Modifier.weight(1f))
                line.amountLabel?.let { Text(it) }
            }
            storeNames[line.storeId]?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            line.unknownStoreName?.let {
                Text("「$it」は登録のない店です", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        HorizontalDivider()
    }
}
