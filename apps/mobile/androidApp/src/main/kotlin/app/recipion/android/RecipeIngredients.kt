package app.recipion.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.recipion.shared.recipe.LinkedIngredients
import app.recipion.shared.recipe.RecipeDetailViewModel
import app.recipion.shared.recipe.RecipeIngredient
import app.recipion.shared.recipe.RecipeIngredientGroup
import app.recipion.shared.recipe.RecipeIngredientList
import app.recipion.shared.recipe.YieldControl
import app.recipion.shared.recipe.label
import app.recipion.shared.recipe.plainRecipeText
import app.recipion.shared.recipe.scaleNote
import app.recipion.shared.recipe.scaledAmountText

// 1つのレシピの分の材料。リンクだけの材料は、リンク先の材料を、その下に開く。
@Composable
internal fun IngredientList(
    list: RecipeIngredientList,
    // null は、チェックリストで見ていないとき。
    checkedIds: List<String>?,
    onCheck: (List<String>) -> Unit,
    onOpen: OpenRecipe,
) {
    @Composable
    fun Ingredient(ingredient: RecipeIngredient, modifier: Modifier = Modifier) {
        val linked = list.linkedOf(ingredient)

        if (linked == null) {
            IngredientRow(
                ingredient,
                list,
                isChecked = checkedIds?.contains(ingredient.id),
                onCheck = { checked -> onCheck(checkedIds.orEmpty() - ingredient.id + if (checked) listOf(ingredient.id) else emptyList()) },
                onOpen,
                modifier,
            )
        } else {
            LinkedIngredient(ingredient, list, linked, checkedIds, onCheck, onOpen, modifier)
        }
    }

    list.recipe.ingredients.forEach { node ->
        when (node) {
            is RecipeIngredient -> Ingredient(node)
            is RecipeIngredientGroup -> {
                GroupHeading(node.name, list.checkableIds(node), checkedIds, onCheck)
                node.children.forEach { Ingredient(it, Modifier.padding(start = 12.dp)) }
            }
        }
    }
}

// 名前の行を押すと、リンク先の材料を開閉する。右の矢印で、リンク先のレシピを、要る量で開く。
@Composable
private fun LinkedIngredient(
    ingredient: RecipeIngredient,
    list: RecipeIngredientList,
    linked: LinkedIngredients,
    checkedIds: List<String>?,
    onCheck: (List<String>) -> Unit,
    onOpen: OpenRecipe,
    modifier: Modifier,
) {
    val recipe = linked.list.recipe
    var isOpen by rememberSaveable(ingredient.id) { mutableStateOf(linked.isInitiallyOpen) }

    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClickLabel = if (isOpen) "材料を閉じる" else "材料を開く") { isOpen = !isOpen }
                    .semantics { stateDescription = if (isOpen) "開いています" else "閉じています" },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(recipe.name, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                ScaledAmount(ingredient, list.ratio)
                Box(modifier = Modifier.rotate(if (isOpen) 180f else 0f)) { RecipionIcon("chevron-down") }
            }
            IconButton(
                onClick = { onOpen(recipe.publicId, linked.wantedYield) },
                modifier = Modifier.semantics { contentDescription = "${recipe.name}のレシピを見る" },
            ) { RecipionIcon("arrow-up-right") }
        }
        if (isOpen) {
            Column(modifier = Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (linked.isFixedBatch) {
                    Text("このレシピは、量を変えずに作ります（1回分）", style = MaterialTheme.typography.bodySmall)
                }
                IngredientList(linked.list, checkedIds, onCheck, onOpen)
            }
        }
    }
}

@Composable
private fun GroupHeading(name: String, ids: List<String>, checkedIds: List<String>?, onCheck: (List<String>) -> Unit) {
    Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (checkedIds != null && ids.isNotEmpty()) {
            val isAllChecked = checkedIds.containsAll(ids)

            TextButton(onClick = { onCheck(checkedIds - ids.toSet() + if (isAllChecked) emptyList() else ids) }) {
                Text(if (isAllChecked) "全部外す" else "全部チェック")
            }
        }
    }
}

@Composable
private fun IngredientRow(
    ingredient: RecipeIngredient,
    list: RecipeIngredientList,
    // null は、チェックリストで見ていないとき。
    isChecked: Boolean?,
    onCheck: (Boolean) -> Unit,
    onOpen: OpenRecipe,
    modifier: Modifier = Modifier,
) {
    val recipe = list.recipe

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isChecked != null) {
            val label = "${plainRecipeText(ingredient.name, recipe.linkViews)}をチェック"

            Checkbox(checked = isChecked, onCheckedChange = onCheck, modifier = Modifier.semantics { contentDescription = label })
        }
        Column(modifier = Modifier.weight(1f)) {
            RecipeText(ingredient.name, recipe, onOpen)
            if (list.isShownAbove(ingredient)) Text("（上で表示済み）", style = MaterialTheme.typography.bodySmall)
        }
        ScaledAmount(ingredient, list.ratio)
    }
}

@Composable
private fun ScaledAmount(ingredient: RecipeIngredient, ratio: Double) {
    Column(horizontalAlignment = Alignment.End) {
        ingredient.scaledAmountText(ratio)?.let { Text(it) }
        ingredient.scaleNote(ratio)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

// 「− 3人分 ＋」。数は、打って変えることもできる。
@Composable
internal fun YieldStepper(control: YieldControl, originalText: String, viewModel: RecipeDetailViewModel) {
    // 打っている途中の文字。打っている途中は、量を変えない。
    var draft by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    val fewer = control.step(-1)
    val more = control.step(1)

    fun commit() {
        draft?.let(viewModel::typeYield)
        draft = null
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(
            onClick = { fewer?.let(viewModel::chooseYield) },
            enabled = fewer != null,
            modifier = Modifier.semantics { contentDescription = "量を減らす" },
        ) { Text("−") }
        Text(control.recipeYield.prefix)
        BasicTextField(
            value = draft ?: control.quantityText,
            onValueChange = { draft = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                textDecoration = TextDecoration.Underline,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier
                .width(IntrinsicSize.Min)
                .widthIn(min = 32.dp)
                .onFocusChanged { if (!it.isFocused) commit() }
                .semantics { contentDescription = "できあがりの数" },
        )
        Text(control.recipeYield.suffix)
        TextButton(
            onClick = { more?.let(viewModel::chooseYield) },
            enabled = more != null,
            modifier = Modifier.semantics { contentDescription = "量を増やす" },
        ) { Text("＋") }
    }
    if (control.isChanged) TextButton(onClick = viewModel::resetYield) { Text("元の量（$originalText）に戻す") }
}
