package app.recipion.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.recipion.shared.recipe.CheckedRecipeDraft
import app.recipion.shared.recipe.Recipe
import app.recipion.shared.recipe.RecipeDraft
import app.recipion.shared.recipe.RecipeDraftEdit
import app.recipion.shared.recipe.RecipeEditorUiState
import app.recipion.shared.recipe.RecipeEditorViewModel
import app.recipion.shared.recipe.RecipeIngredient
import app.recipion.shared.recipe.RecipeIngredientGroup
import app.recipion.shared.recipe.RecipeLine
import app.recipion.shared.recipe.recipeEditorData
import app.recipion.shared.recipe.scaleWeightOptions

// 保存する前に、文章がどう読まれたかを確かめる。材料の名前や分量は、本文を書き換えて直す。
@Composable
internal fun RecipeDraftPreview(draft: RecipeDraft, state: RecipeEditorUiState, viewModel: RecipeEditorViewModel) {
    val checked = state.checked

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (checked == null) {
            if (!state.isWorking) TextButton(onClick = { viewModel.check() }) { Text("もう一度確認する") }
            return@Column
        }

        checked.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        UnclassifiedBlocks(checked.unclassifiedBlocks)

        RecipeSection("材料") {
            if (draft.yieldText.isNotBlank()) Text(draft.yieldText)
            DraftIngredients(checked, isEnabled = !state.isWorking, onEdit = viewModel::check)
        }

        checked.recipe.let { recipe ->
            Lines("下準備", recipe.preparations, recipe) { "・" }
            Lines("作り方", recipe.instructions, recipe) { "${it + 1}." }
            if (recipe.note.isNotEmpty()) RecipeSection("メモ") { RecipeText(recipe.note, recipe, onOpen = { _, _ -> }) }
        }
    }
}

@Composable
private fun UnclassifiedBlocks(blocks: List<String>) {
    if (blocks.isEmpty()) return

    val messages = recipeEditorData.messages

    RecipeSection(messages.unclassifiedTitle) {
        Text(messages.unclassifiedHint, style = MaterialTheme.typography.bodySmall)
        blocks.forEach { Text(it) }
    }
}

@Composable
private fun Lines(title: String, lines: List<RecipeLine>, recipe: Recipe, mark: (index: Int) -> String) {
    if (lines.isEmpty()) return

    RecipeSection(title) {
        // 書いている途中なので、リンク先は開かない。
        lines.forEachIndexed { index, line -> MarkedLine(mark(index), line.text, recipe, onOpen = { _, _ -> }) }
    }
}

@Composable
private fun DraftIngredients(checked: CheckedRecipeDraft, isEnabled: Boolean, onEdit: (RecipeDraftEdit) -> Unit) {
    val recipe = checked.recipe

    if (recipe.ingredients.isEmpty()) Text(recipeEditorData.messages.noIngredients)

    recipe.ingredients.forEach { node ->
        when (node) {
            is RecipeIngredient -> DraftIngredient(node, recipe, isEnabled, onEdit)
            is RecipeIngredientGroup -> {
                Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(node.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).semantics { heading() })
                    if (node.id in checked.convertibleGroupIds) {
                        TextButton(onClick = { onEdit(RecipeDraftEdit(node.id, weight = null)) }, enabled = isEnabled) { Text("材料にする") }
                    }
                }
                node.children.forEach { DraftIngredient(it, recipe, isEnabled, onEdit, Modifier.padding(start = 12.dp)) }
            }
        }
    }
}

@Composable
private fun DraftIngredient(
    ingredient: RecipeIngredient,
    recipe: Recipe,
    isEnabled: Boolean,
    onEdit: (RecipeDraftEdit) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        RecipeText(ingredient.name, recipe, onOpen = { _, _ -> }, modifier = Modifier.weight(1f))
        ingredient.amountText?.let { Text(it) }
        // 量を変えないレシピでは、増減のしかたは使わない。
        if (recipe.scalable) {
            ScaleWeightMenu(ingredient, isEnabled) { onEdit(RecipeDraftEdit(ingredient.id, it)) }
        }
    }
}

// 何人分かを変えたときの、その材料の増減のしかた。
@Composable
private fun ScaleWeightMenu(ingredient: RecipeIngredient, isEnabled: Boolean, onChoose: (Double) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val current = scaleWeightOptions.find { it.weight == ingredient.scaleWeight }?.label.orEmpty()

    Box {
        TextButton(
            onClick = { isOpen = true },
            enabled = isEnabled,
            modifier = Modifier.semantics { contentDescription = "${ingredient.name}の増減のしかた：$current" },
        ) { Text(current, style = MaterialTheme.typography.bodySmall) }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            scaleWeightOptions.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        isOpen = false
                        if (option.weight != ingredient.scaleWeight) onChoose(option.weight)
                    },
                )
            }
        }
    }
}
