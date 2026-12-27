package app.recipion.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.recipe.Recipe
import app.recipion.shared.recipe.RecipeCookViewModel
import app.recipion.shared.recipe.RecipeDetailUiState
import app.recipion.shared.recipe.RecipeDetailViewModel
import app.recipion.shared.recipe.RecipeOwnerViewModel
import app.recipion.shared.recipe.RecipeParent
import app.recipion.shared.recipe.RecipeShoppingViewModel
import app.recipion.shared.recipe.RecipeTextPart
import app.recipion.shared.recipe.RecipeUnlock
import app.recipion.shared.recipe.RecipeView
import app.recipion.shared.recipe.RecipeVisibility
import app.recipion.shared.recipe.label
import app.recipion.shared.recipe.recipeTextParts
import app.recipion.shared.report.ReportTarget
import app.recipion.shared.report.ReportViewModel

// wantedYield は、開いたときに見せる、できあがりの数（null は、いつもの量）。
typealias OpenRecipe = (publicId: String, wantedYield: Double?) -> Unit

@Composable
fun RecipeDetailScreen(
    viewModel: RecipeDetailViewModel,
    shopping: RecipeShoppingViewModel,
    cook: RecipeCookViewModel,
    report: ReportViewModel,
    owner: RecipeOwnerViewModel,
    onOpenShopping: () -> Unit,
    onOpen: OpenRecipe,
    onEdit: () -> Unit,
    onFork: () -> Unit,
    onCompareWithParent: () -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val cookState by cook.state.collectAsStateWithLifecycle()
    var isShoppingOpen by remember { mutableStateOf(false) }

    if (isShoppingOpen) {
        RecipeShoppingSheet(shopping, onOpenShopping, onClose = { isShoppingOpen = false })
    }

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        cook.refreshStats()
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
            UnlockForm(state.unlock, viewModel)
        }

        state.view?.let {
            CookResultSheet(it.recipe.name, cookState, cook)
            ReportSheet(report)
            RecipeBody(
                it,
                state,
                viewModel,
                cookStatsLabel = cookState.stats?.label(),
                bottomAction = {
                    // もとにできるのは、自分のレシピと、全体公開のレシピだけ。
                    if (it.isOwn || it.recipe.visibility == RecipeVisibility.Public) {
                        TextButton(onClick = onFork) { Text("このレシピをもとに作る") }
                    }
                    if (it.isOwn) RecipeOwnerActions(it.recipe, owner, onEdit, onDeleted = onBack) else ReportActions(it, report::open)
                },
                onCompareWithParent = onCompareWithParent,
                cookAction = { CookAction(it, state.yieldControl?.current, cookState, cook) },
                onAddToShopping = {
                    shopping.open(state.yieldControl?.current)
                    isShoppingOpen = true
                },
                onOpen,
            )
        }
    }
}

// レシピが見つからないとき。限定公開なら、パスフレーズで開ける（どれなのかは、サーバーも教えない）。
@Composable
private fun UnlockForm(unlock: RecipeUnlock, viewModel: RecipeDetailViewModel) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(unlock.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Text(unlock.hint)
        HeldTextField(
            unlock.text,
            viewModel::typePassphrase,
            label = "パスフレーズ",
            isError = unlock.errorMessage != null,
            supportingText = unlock.errorMessage,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { viewModel.unlock() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = viewModel::unlock, enabled = !unlock.isWorking, modifier = Modifier.fillMaxWidth()) { Text("開く") }
    }
}

// 他の人のレシピの通報。
@Composable
private fun ReportActions(view: RecipeView, onReport: (ReportTarget) -> Unit) {
    Row {
        listOf(ReportTarget.Recipe(view.recipe.publicId), ReportTarget.UserName(view.author.handle)).forEach { target ->
            TextButton(onClick = { onReport(target) }) { Text(target.form.title) }
        }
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
    cookStatsLabel: String?,
    bottomAction: @Composable () -> Unit,
    onCompareWithParent: () -> Unit,
    cookAction: @Composable () -> Unit,
    onAddToShopping: () -> Unit,
    onOpen: OpenRecipe,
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
        RecipeHeading(view, cookStatsLabel, onCompareWithParent, onOpen)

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
            pane == RecipePane.Prepare -> PreparePane(recipe, state, viewModel, checkedIds, onCheck = { checkedIds = it }, onAddToShopping, cookAction, onOpen)
            else -> CookPane(recipe, state.keepsScreenOn, viewModel::setKeepsScreenOn, cookAction, onOpen)
        }

        bottomAction()
    }
}

@Composable
private fun RecipeHeading(view: RecipeView, cookStatsLabel: String?, onCompareWithParent: () -> Unit, onOpen: OpenRecipe) {
    val recipe = view.recipe
    val tags = recipe.publicTagLabels + recipe.personalTags.map { "$it（自分だけ）" }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(recipe.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(
            if (view.isOwn) recipe.visibility.label else "${view.author.name}（@${view.author.handle}）",
            style = MaterialTheme.typography.bodySmall,
        )
        if (tags.isNotEmpty()) Text("タグ：${tags.joinToString("、")}", style = MaterialTheme.typography.bodySmall)
        Text(view.dates.labels.joinToString("　"), style = MaterialTheme.typography.bodySmall)
        cookStatsLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        view.parent?.let { ParentLine(it, onCompareWithParent, onOpen) }
    }
}

// 写したレシピの、もとにしたレシピ。
@Composable
private fun ParentLine(parent: RecipeParent, onCompare: () -> Unit, onOpen: OpenRecipe) {
    val styles = linkStyles()

    when (parent) {
        RecipeParent.Missing -> Text("（見つからないレシピ）をもとに", style = MaterialTheme.typography.bodySmall)
        is RecipeParent.Visible -> {
            Text(
                buildAnnotatedString {
                    parent.authorName?.let { append("${it}さんの") }
                    withLink(LinkAnnotation.Clickable(parent.publicId, styles) { onOpen(parent.publicId, null) }) { append("『${parent.name}』") }
                    append("をもとに")
                },
                style = MaterialTheme.typography.bodySmall,
            )
            parent.changedLabel?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("もとのレシピの${it}が変わりました", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onCompare) { Text("違いを見る") }
                }
            }
        }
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
    onAddToShopping: () -> Unit,
    cookAction: @Composable () -> Unit,
    onOpen: OpenRecipe,
) {
    state.ingredients?.takeIf { recipe.ingredients.isNotEmpty() }?.let { ingredients ->
        RecipeSection("材料") {
            val control = state.yieldControl

            if (control == null) Text(recipe.yieldText) else YieldStepper(control, recipe.yieldText, viewModel)

            LabeledSwitch("チェックリストで見る", checkedIds != null) { onCheck(if (it) emptyList() else null) }

            IngredientList(ingredients, checkedIds, onCheck, onOpen)

            OutlinedButton(onClick = onAddToShopping, modifier = Modifier.fillMaxWidth()) { Text("買い物メモへ") }

            // 作り終えたときに押すので、作り方があれば、その下に置く。
            if (recipe.instructions.isEmpty()) cookAction()
        }
    }

    if (recipe.preparations.isNotEmpty()) {
        RecipeSection("下準備") {
            recipe.preparations.forEach { MarkedLine("・", it.text, recipe, onOpen) }
        }
    }
}

@Composable
internal fun LabeledSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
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
    cookAction: @Composable () -> Unit,
    onOpen: OpenRecipe,
) {
    if (recipe.instructions.isNotEmpty()) {
        RecipeSection("作り方") {
            LabeledSwitch("画面をつけたまま", keepsScreenOn, onKeepScreenOn)
            recipe.instructions.forEachIndexed { index, step -> MarkedLine("${index + 1}.", step.text, recipe, onOpen) }
            cookAction()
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
internal fun RecipeSection(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
internal fun MarkedLine(mark: String, text: String, recipe: Recipe, onOpen: OpenRecipe) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(mark)
        RecipeText(text, recipe, onOpen)
    }
}

// 本文。[[ラベル]] は、リンク先のレシピの名前にして、押すと開く。
@Composable
internal fun RecipeText(text: String, recipe: Recipe, onOpen: OpenRecipe, modifier: Modifier = Modifier) {
    val styles = linkStyles()
    val content: AnnotatedString = buildAnnotatedString {
        recipeTextParts(text, recipe.linkViews).forEach { part ->
            when (part) {
                is RecipeTextPart.Link ->
                    withLink(LinkAnnotation.Clickable(part.publicId, styles) { onOpen(part.publicId, null) }) { append(part.text) }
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
