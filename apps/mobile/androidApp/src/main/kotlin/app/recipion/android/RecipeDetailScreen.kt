package app.recipion.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.recipe.Recipe
import app.recipion.shared.recipe.RecipeDetailUiState
import app.recipion.shared.recipe.RecipeDetailViewModel
import app.recipion.shared.recipe.RecipeIngredient
import app.recipion.shared.recipe.RecipeIngredientGroup
import app.recipion.shared.recipe.RecipeTextPart
import app.recipion.shared.recipe.RecipeView
import app.recipion.shared.recipe.YieldControl
import app.recipion.shared.recipe.label
import app.recipion.shared.recipe.plainRecipeText
import app.recipion.shared.recipe.recipeTextParts
import app.recipion.shared.recipe.scaleNote
import app.recipion.shared.recipe.scaledAmountText

@Composable
fun RecipeDetailScreen(viewModel: RecipeDetailViewModel, onOpen: (publicId: String) -> Unit, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TextButton(onClick = onBack) { Text("← 戻る") }

        if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        state.cachedAt?.let { CachedNotice("レシピ", it, state.isOffline) }

        state.errorMessage?.let {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = viewModel::refresh) { Text("もう一度読み込む") }
            }
        }

        if (state.isMissing) {
            Text("レシピが見つかりません。削除されたか、見られなくなっています。", modifier = Modifier.padding(16.dp))
        }

        state.view?.let { RecipeBody(it, state, viewModel, onOpen) }
    }
}

private enum class RecipePane(val label: String) {
    Prepare("そろえる"),
    Cook("作りかた"),
}

@Composable
private fun RecipeBody(
    view: RecipeView,
    state: RecipeDetailUiState,
    viewModel: RecipeDetailViewModel,
    onOpen: (publicId: String) -> Unit,
) {
    val recipe = view.recipe
    val hasPrepare = recipe.ingredients.isNotEmpty() || recipe.preparations.isNotEmpty()
    val hasCook = recipe.instructions.isNotEmpty() || recipe.note.isNotEmpty() || recipe.sourceUrl != null
    var selected by rememberSaveable { mutableStateOf(RecipePane.Prepare) }
    val pane = if (hasPrepare && hasCook) selected else if (hasCook) RecipePane.Cook else RecipePane.Prepare

    // 調理中のチェックリスト。画面を開いている間だけで、保存しない。
    var checkedIds by rememberSaveable { mutableStateOf<List<String>?>(null) }

    if (recipe.instructions.isNotEmpty() && state.keepsScreenOn) KeepScreenOn()

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RecipeHeading(view)

        if (hasPrepare && hasCook) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                RecipePane.entries.forEachIndexed { index, entry ->
                    SegmentedButton(
                        selected = pane == entry,
                        onClick = { selected = entry },
                        shape = SegmentedButtonDefaults.itemShape(index, RecipePane.entries.size),
                        label = { Text(entry.label) },
                    )
                }
            }
        }

        when {
            !hasPrepare && !hasCook -> Text("まだ中身がありません。")
            pane == RecipePane.Prepare -> PreparePane(recipe, state, viewModel, checkedIds, onCheck = { checkedIds = it }, onOpen)
            else -> CookPane(recipe, state.keepsScreenOn, viewModel::setKeepsScreenOn, onOpen)
        }
    }
}

@Composable
private fun RecipeHeading(view: RecipeView) {
    val recipe = view.recipe
    val tags = recipe.publicTagLabels + recipe.personalTags.map { "$it（自分だけ）" }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(recipe.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(
            if (view.isOwn) recipe.visibility.label else "${view.author.name}（@${view.author.handle}）",
            style = MaterialTheme.typography.bodySmall,
        )
        if (tags.isNotEmpty()) Text("タグ：${tags.joinToString("、")}", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PreparePane(
    recipe: Recipe,
    state: RecipeDetailUiState,
    viewModel: RecipeDetailViewModel,
    // null は、チェックリストで見ていないとき。
    checkedIds: List<String>?,
    onCheck: (List<String>?) -> Unit,
    onOpen: (publicId: String) -> Unit,
) {
    @Composable
    fun Ingredient(ingredient: RecipeIngredient, modifier: Modifier = Modifier) {
        IngredientRow(
            ingredient,
            recipe,
            state.ratio,
            isChecked = checkedIds?.contains(ingredient.id),
            onCheck = { checked -> onCheck(checkedIds.orEmpty() - ingredient.id + if (checked) listOf(ingredient.id) else emptyList()) },
            onOpen,
            modifier,
        )
    }

    if (recipe.ingredients.isNotEmpty()) {
        RecipeSection("材料") {
            val control = state.yieldControl

            if (control == null) Text(recipe.yieldText) else YieldStepper(control, recipe.yieldText, viewModel)

            LabeledSwitch("チェックリストで見る", checkedIds != null) { onCheck(if (it) emptyList() else null) }

            recipe.ingredients.forEach { node ->
                when (node) {
                    is RecipeIngredient -> Ingredient(node)
                    is RecipeIngredientGroup -> {
                        GroupHeading(node, checkedIds, onCheck)
                        node.children.forEach { Ingredient(it, Modifier.padding(start = 12.dp)) }
                    }
                }
            }
        }
    }

    if (recipe.preparations.isNotEmpty()) {
        RecipeSection("下準備") {
            recipe.preparations.forEach { MarkedLine("・", it.text, recipe, onOpen) }
        }
    }
}

@Composable
private fun GroupHeading(group: RecipeIngredientGroup, checkedIds: List<String>?, onCheck: (List<String>) -> Unit) {
    Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            group.name,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (checkedIds != null) {
            val ids = group.children.map { it.id }
            val isAllChecked = checkedIds.containsAll(ids)

            TextButton(onClick = { onCheck(checkedIds - ids.toSet() + if (isAllChecked) emptyList() else ids) }) {
                Text(if (isAllChecked) "全部外す" else "全部チェック")
            }
        }
    }
}

// 「− 3人分 ＋」。数は、打って変えることもできる。
@Composable
private fun YieldStepper(control: YieldControl, originalText: String, viewModel: RecipeDetailViewModel) {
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

@Composable
private fun LabeledSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

// この部品を出しているあいだ、画面を消さない。
@Composable
private fun KeepScreenOn() {
    val view = LocalView.current

    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
private fun CookPane(
    recipe: Recipe,
    keepsScreenOn: Boolean,
    onKeepScreenOn: (Boolean) -> Unit,
    onOpen: (publicId: String) -> Unit,
) {
    if (recipe.instructions.isNotEmpty()) {
        RecipeSection("作り方") {
            LabeledSwitch("画面をつけたまま", keepsScreenOn, onKeepScreenOn)
            recipe.instructions.forEachIndexed { index, step -> MarkedLine("${index + 1}.", step.text, recipe, onOpen) }
        }
    }

    if (recipe.note.isNotEmpty()) {
        RecipeSection("メモ") { RecipeText(recipe.note, recipe, onOpen) }
    }

    recipe.sourceUrl?.let { url ->
        RecipeSection("引用元") {
            Text(buildAnnotatedString { withLink(LinkAnnotation.Url(url, linkStyles())) { append(url) } })
        }
    }
}

@Composable
private fun RecipeSection(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
private fun IngredientRow(
    ingredient: RecipeIngredient,
    recipe: Recipe,
    ratio: Double,
    // null は、チェックリストで見ていないとき。
    isChecked: Boolean?,
    onCheck: (Boolean) -> Unit,
    onOpen: (publicId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isChecked != null) {
            val label = "${plainRecipeText(ingredient.name, recipe.linkViews)}をチェック"

            Checkbox(checked = isChecked, onCheckedChange = onCheck, modifier = Modifier.semantics { contentDescription = label })
        }
        RecipeText(ingredient.name, recipe, onOpen, modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            ingredient.scaledAmountText(ratio)?.let { Text(it) }
            ingredient.scaleNote(ratio)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun MarkedLine(mark: String, text: String, recipe: Recipe, onOpen: (publicId: String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(mark)
        RecipeText(text, recipe, onOpen)
    }
}

// 本文。[[ラベル]] は、リンク先のレシピの名前にして、押すと開く。
@Composable
private fun RecipeText(text: String, recipe: Recipe, onOpen: (publicId: String) -> Unit, modifier: Modifier = Modifier) {
    val styles = linkStyles()
    val content: AnnotatedString = buildAnnotatedString {
        recipeTextParts(text, recipe.linkViews).forEach { part ->
            when (part) {
                is RecipeTextPart.Link ->
                    withLink(LinkAnnotation.Clickable(part.publicId, styles) { onOpen(part.publicId) }) { append(part.text) }
                is RecipeTextPart.Plain, is RecipeTextPart.Missing -> append(part.text)
            }
        }
    }

    SelectionContainer(modifier = modifier) { Text(content) }
}

@Composable
private fun linkStyles() = TextLinkStyles(
    SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline),
)
