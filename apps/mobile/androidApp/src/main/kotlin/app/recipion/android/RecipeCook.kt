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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.recipion.shared.recipe.CookCorrection
import app.recipion.shared.recipe.CookOutcome
import app.recipion.shared.recipe.CookedRow
import app.recipion.shared.recipe.RecipeCookUiState
import app.recipion.shared.recipe.RecipeCookViewModel
import app.recipion.shared.recipe.RecipeView

private const val WORKING_LABEL = "在庫から引いています"

// 「つくった！」のボタンと、そのときだけの選択。
@Composable
internal fun CookAction(view: RecipeView, wantedYield: Double?, state: RecipeCookUiState, viewModel: RecipeCookViewModel) {
    // できあがりを在庫に入れられるのは、自分のレシピだけ。
    val putsInStock = view.isOwn && (state.putsInStock ?: view.recipe.stocksWhenMade)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (view.isOwn) LabeledSwitch("できあがりも在庫に入れる", putsInStock, viewModel::setPutsInStock)
        if (view.recipe.linkViews.any { it.target != null }) {
            LabeledSwitch("リンク先は在庫のできあがりを使う", state.usesMadeStock, viewModel::setUsesMadeStock)
        }

        Button(
            onClick = { viewModel.cook(wantedYield, putsInStock) },
            enabled = !state.isWorking,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.isWorking && state.outcome == null) WORKING_LABEL else "つくった！") }

        if (state.outcome == null) state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

// 「つくった！」の結果。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CookResultSheet(recipeName: String, state: RecipeCookUiState, viewModel: RecipeCookViewModel) {
    val outcome = state.outcome ?: return

    ModalBottomSheet(onDismissRequest = viewModel::close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                when {
                    outcome.isUndone -> "元に戻しました"
                    // 記録は最後なので、済むまでは、引いている途中。
                    state.isWorking && !outcome.isRecorded -> WORKING_LABEL
                    else -> "在庫から${outcome.deductedCount}件を引きました"
                },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )

            Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp)) {
                if (state.isWorking) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                if (outcome.isUndone) {
                    Text("在庫を、引く前の状態に戻しました。")
                    outcome.unreturnedNotice(recipeName)?.let { Text(it) }
                } else {
                    // 作業中は結果が途中なので、できなかったことの知らせは、終わってから出す。
                    if (!state.isWorking) Unfinished(recipeName, outcome, viewModel)
                    CookedContent(recipeName, outcome, state, viewModel)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (outcome.canUndo) {
                    OutlinedButton(onClick = viewModel::undo, enabled = !state.isWorking, modifier = Modifier.weight(1f)) { Text("元に戻す") }
                }
                Button(onClick = viewModel::close, enabled = !state.isWorking, modifier = Modifier.weight(1f)) { Text("閉じる") }
            }
        }
    }
}

@Composable
private fun Unfinished(recipeName: String, outcome: CookOutcome, viewModel: RecipeCookViewModel) {
    val retryLabel = outcome.retryLabel ?: return
    val problems = outcome.failed.map { "${it.name}：引けませんでした" } +
        listOfNotNull(
            "$recipeName：在庫に入れられませんでした".takeIf { outcome.production?.isDone == false },
            "つくった記録に残せませんでした".takeIf { !outcome.isRecorded },
        )

    Column {
        problems.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        OutlinedButton(onClick = viewModel::retry, modifier = Modifier.fillMaxWidth()) { Text(retryLabel) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CookedContent(recipeName: String, outcome: CookOutcome, state: RecipeCookUiState, viewModel: RecipeCookViewModel) {
    outcome.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }

    outcome.production?.takeIf { it.isDone }?.let { Text("$recipeName：${it.batchesText}回分を、在庫に入れました") }

    outcome.choices.forEach { choice ->
        Column {
            Text("${choice.name}：${choice.text}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choice.options.forEachIndexed { index, option ->
                    OutlinedButton(onClick = { viewModel.choose(choice, index) }, enabled = !state.isWorking) { Text(option.label) }
                }
            }
        }
    }

    outcome.deducted.forEach { row ->
        Column {
            DeductedRow(row, outcome, state, viewModel)
            state.correction?.takeIf { it.rowId == row.id }?.let { CorrectionFields(it, row, !state.isWorking, viewModel) }
        }
    }

    outcome.skipped.forEach { group ->
        Column {
            Text("${group.label}（${group.names.size}件）", style = MaterialTheme.typography.labelLarge)
            Text(group.names.joinToString("、"), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun DeductedRow(row: CookedRow, outcome: CookOutcome, state: RecipeCookUiState, viewModel: RecipeCookViewModel) {
    val isReturned = outcome.isReturned(row)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(row.name)
            row.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        Text(row.amountText, textDecoration = if (isReturned) TextDecoration.LineThrough else null)

        when {
            isReturned -> Text("戻しました", style = MaterialTheme.typography.bodySmall)
            outcome.canCorrect(row) -> TextButton(
                onClick = { if (state.correction?.rowId == row.id) viewModel.cancelCorrection() else viewModel.startCorrection(row) },
                enabled = !state.isWorking,
                modifier = Modifier.semantics { contentDescription = "${row.name}の量を直す" },
            ) { Text("直す") }
            outcome.canReturn(row) -> TextButton(
                onClick = { viewModel.returnRow(row) },
                enabled = !state.isWorking,
                modifier = Modifier.semantics { contentDescription = "${row.name}を戻す" },
            ) { Text("戻す") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CorrectionFields(correction: CookCorrection, row: CookedRow, enabled: Boolean, viewModel: RecipeCookViewModel) {
    OutlinedTextField(
        value = correction.quantityText,
        onValueChange = { text -> viewModel.changeCorrection { it.copy(quantityText = text, errorMessage = null) } },
        label = { Text("${row.name}の使った量") },
        singleLine = true,
        // 「1/2」も打てるように、数字だけのキーボードにはしない。
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        // キーボードを出したままだと、下のボタンが隠れることがある。
        keyboardActions = KeyboardActions(onDone = { if (enabled) viewModel.submitCorrection() }),
        trailingIcon = { Text(correction.unitLabel, modifier = Modifier.padding(end = 16.dp)) },
        isError = correction.errorMessage != null,
        supportingText = correction.errorMessage?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth(),
    )

    if (correction.unitOptions.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("量の単位")
            correction.unitOptions.forEach { unit ->
                FilterChip(
                    selected = unit == correction.unitLabel,
                    onClick = { viewModel.changeCorrection { it.withUnit(unit) } },
                    label = { Text(unit) },
                )
            }
        }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = viewModel::submitCorrection, enabled = enabled) { Text("この量にする") }
        OutlinedButton(onClick = { viewModel.returnRow(row) }, enabled = enabled) { Text("使わなかった") }
        TextButton(onClick = viewModel::cancelCorrection, enabled = enabled) { Text("やめる") }
    }
}
