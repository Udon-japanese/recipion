package app.recipion.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.recipe.RecipeShoppingRow
import app.recipion.shared.recipe.RecipeShoppingUiState
import app.recipion.shared.recipe.RecipeShoppingViewModel
import app.recipion.shared.recipe.amountModeOptions
import app.recipion.shared.recipe.duplicateModeOptions

// レシピの材料を、在庫と比べて、買い物メモに入れる。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecipeShoppingSheet(viewModel: RecipeShoppingViewModel, onOpenShopping: () -> Unit, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text("買い物メモに入れる", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })

            // 読み込みのたびに一覧が動かないよう、線の場所は空けておく。
            Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp)) {
                if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // 短い一覧ではシートも短く、長い一覧ではボタンを下に残して、中だけを動かす。
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlanContent(state, viewModel)
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.appliedCount == null) {
                    TextButton(onClick = onClose) { Text("閉じる") }
                } else {
                    TextButton(onClick = { onClose(); onOpenShopping() }) { Text("買い物メモを開く") }
                }
                Button(onClick = viewModel::apply, enabled = state.canApply, modifier = Modifier.weight(1f)) {
                    Text(state.appliedCount?.let { "入れました（${it}件）" } ?: "選んだものを入れる（${state.selectedCount}件）")
                }
            }
        }
    }
}

@Composable
private fun PlanContent(state: RecipeShoppingUiState, viewModel: RecipeShoppingViewModel) {
    state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }

    val plan = state.plan

    if (plan == null) {
        if (!state.isLoading && state.errorMessage != null) TextButton(onClick = viewModel::reload) { Text("もう一度") }
        return
    }

    plan.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    plan.notices.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }

    if (state.rows.isEmpty()) {
        Text("入れる材料はありません。")
        return
    }

    RadioOptions("入れる量", amountModeOptions, state.amountMode, viewModel::chooseAmountMode)
    RadioOptions("メモに同じものがあるとき", duplicateModeOptions, state.duplicateMode, viewModel::chooseDuplicateMode)

    HorizontalDivider()

    if (state.rows.size > 1) GroupCheck("すべて", state.rows, viewModel)

    state.rows.forEachIndexed { index, row ->
        val section = row.sectionTitle

        if (section != null && section != state.rows.getOrNull(index - 1)?.sectionTitle) {
            GroupCheck(section, state.rows.filter { it.sectionTitle == section }, viewModel)
        }

        ShoppingRow(row, isBusy = state.busyId != null || state.isLoading, viewModel)
    }
}

@Composable
private fun <T> RadioOptions(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column(modifier = Modifier.selectableGroup()) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        options.forEach { (value, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = value == selected, role = Role.RadioButton) { onSelect(value) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = value == selected, onClick = null)
                Text(label)
            }
        }
    }
}

// まとめて選ぶ・外す。
@Composable
private fun GroupCheck(title: String, rows: List<RecipeShoppingRow>, viewModel: RecipeShoppingViewModel) {
    val checkable = rows.filter { it.canCheck }
    val checkedCount = checkable.count { it.isChecked }
    val toggleState = when (checkedCount) {
        0 -> ToggleableState.Off
        checkable.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .triStateToggleable(toggleState, enabled = checkable.isNotEmpty(), role = Role.Checkbox) {
                viewModel.check(rows, toggleState != ToggleableState.On)
            }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TriStateCheckbox(state = toggleState, onClick = null, enabled = checkable.isNotEmpty())
        Text(title, style = MaterialTheme.typography.titleSmall)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShoppingRow(row: RecipeShoppingRow, isBusy: Boolean, viewModel: RecipeShoppingViewModel) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(row.isChecked, enabled = row.canCheck, role = Role.Checkbox) { viewModel.check(listOf(row), it) }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(checked = row.isChecked, onCheckedChange = null, enabled = row.canCheck)
            Column(modifier = Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(row.name, modifier = Modifier.weight(1f))
                    row.amountText?.let { Text(it) }
                }
                row.notes.forEach { note ->
                    Text(
                        note.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (note.isShort) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (row.isOutOfStock) {
            FlowRow(modifier = Modifier.padding(start = 36.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { viewModel.registerAvailable(row) }, enabled = !isBusy) { Text("ある（在庫に登録）") }
                TextButton(onClick = { viewModel.markUnmanaged(row) }, enabled = !isBusy) { Text("管理しない") }
            }
        }
    }
}
