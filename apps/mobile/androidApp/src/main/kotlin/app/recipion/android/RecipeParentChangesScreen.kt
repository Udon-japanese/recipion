package app.recipion.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.recipe.ConflictChoice
import app.recipion.shared.recipe.ParentChangeBlock
import app.recipion.shared.recipe.RecipeParentChangesUiState
import app.recipion.shared.recipe.RecipeParentChangesViewModel
import app.recipion.shared.recipe.parentMergeData

// もとのレシピの変更を取り込む。変わった部分ごとに結果を見せ、両方で変わったところだけ選んでもらう。
@Composable
internal fun RecipeParentChangesScreen(
    viewModel: RecipeParentChangesViewModel,
    isChangedAgain: Boolean,
    onOpenEditor: () -> Unit,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val messages = parentMergeData.messages

    BackHandler(onBack = onClose)
    LaunchedEffect(viewModel) { viewModel.load(isChangedAgain) }
    LaunchedEffect(state.isDraftReady) { if (state.isDraftReady) onOpenEditor() }
    LaunchedEffect(state.isDismissed) { if (state.isDismissed) onClose() }

    Column(modifier = Modifier.fillMaxSize()) {
        TextButton(onClick = onClose) { Text("← 戻る") }
        if (state.isWorking) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(messages.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            state.notice?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (state.isNothing) Text(messages.nothing)
            Changes(state, viewModel)
            state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            if (state.changes != null) {
                if (!state.isAllChosen) Text(messages.chooseAll, style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = viewModel::openEditor,
                    enabled = state.isAllChosen && !state.isWorking,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(messages.openEditor) }
                OutlinedButton(onClick = viewModel::dismiss, enabled = !state.isWorking, modifier = Modifier.fillMaxWidth()) {
                    Text(messages.dismiss)
                }
            } else if (state.errorMessage != null) {
                TextButton(onClick = { viewModel.load(isChangedAgain) }) { Text("もう一度読み込む") }
            }
        }
    }
}

@Composable
private fun Changes(state: RecipeParentChangesUiState, viewModel: RecipeParentChangesViewModel) {
    val changes = state.changes ?: return

    Text(changes.lead)
    changes.sections.forEachIndexed { sectionIndex, section ->
        // 何番目のぶつかりか（ぶつかりでなければ -1）。
        val conflictIndexes = section.blocks.runningFold(-1) { last, block -> if (block is ParentChangeBlock.Conflict) last + 1 else last }.drop(1)

        RecipeSection(section.label) {
            section.blocks.forEachIndexed { blockIndex, block ->
                when (block) {
                    is ParentChangeBlock.Lines -> ChangedLines(block)
                    is ParentChangeBlock.Conflict -> {
                        val conflictIndex = conflictIndexes[blockIndex]

                        ConflictBlock(block, state.choices[sectionIndex][conflictIndex]) { viewModel.choose(sectionIndex, conflictIndex, it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangedLines(block: ParentChangeBlock.Lines) {
    val sources = parentMergeData.messages.sources
    val label = when (block.source) {
        ParentChangeBlock.Source.Base -> null
        ParentChangeBlock.Source.Parent -> sources.parent
        ParentChangeBlock.Source.Mine -> sources.mine
    }

    Column {
        label?.let { SourceLabel(it) }
        block.lines.forEach { Text(it) }
    }
}

@Composable
private fun SourceLabel(label: String) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun ConflictBlock(block: ParentChangeBlock.Conflict, chosen: ConflictChoice?, onChoose: (ConflictChoice) -> Unit) {
    val messages = parentMergeData.messages.conflict

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(messages.title, style = MaterialTheme.typography.titleSmall)
        listOf(messages.parent to block.parent, messages.mine to block.mine).forEach { (label, lines) ->
            Column {
                SourceLabel(label)
                if (lines.isEmpty()) Text(messages.removed) else lines.forEach { Text(it) }
            }
        }
        Text(messages.legend, style = MaterialTheme.typography.labelLarge)
        Column(modifier = Modifier.selectableGroup()) {
            parentMergeData.choices.forEach { choice ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .selectable(selected = choice.value == chosen, role = Role.RadioButton) { onChoose(choice.value) }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = choice.value == chosen, onClick = null)
                    Text(choice.label)
                }
            }
        }
    }
}
