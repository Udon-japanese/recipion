package app.recipion.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.recipe.RecipeDraft
import app.recipion.shared.recipe.RecipeEditorKind
import app.recipion.shared.recipe.RecipeEditorUiState
import app.recipion.shared.recipe.RecipeEditorViewModel
import app.recipion.shared.recipe.RecipeLinkLookupViewModel
import app.recipion.shared.recipe.RecipeLinkTarget
import app.recipion.shared.recipe.RecipeSaveConfirmation
import app.recipion.shared.recipe.label
import app.recipion.shared.recipe.recipeEditorData
import app.recipion.shared.recipe.withLink

private enum class EditorPane(val label: String) {
    Write("入力"),
    Check("確認"),
}

// レシピを書く・直す画面。
@Composable
internal fun RecipeEditorScreen(
    viewModel: RecipeEditorViewModel,
    kind: RecipeEditorKind,
    linkLookup: RecipeLinkLookupViewModel,
    linkTargets: List<RecipeLinkTarget>,
    personalTagSuggestions: List<String>,
    onClose: () -> Unit,
    onSaved: (publicId: String) -> Unit,
    onParentChanged: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    var pane by rememberSaveable { mutableStateOf(EditorPane.Write) }

    fun close() {
        onClose()
        viewModel.close()
    }

    BackHandler(onBack = ::close)
    LaunchedEffect(viewModel) { viewModel.start() }
    LaunchedEffect(state.savedPublicId) {
        state.savedPublicId?.let {
            onSaved(it)
            viewModel.reset()
        }
    }

    LaunchedEffect(state.isParentChanged) {
        if (state.isParentChanged) {
            onParentChanged()
            viewModel.reset()
        }
    }

    SaveConfirmation(state, viewModel)

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        Row(modifier = Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = ::close) { Text("← 戻る") }
            Text(
                if (kind == RecipeEditorKind.New || kind == RecipeEditorKind.Fork) "レシピを登録" else "レシピを編集",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Button(
                onClick = {
                    focus.clearFocus()
                    viewModel.save()
                },
                enabled = state.draft != null && !state.isWorking,
            ) { Text("保存") }
        }

        if (state.isWorking) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        state.errorMessage?.let {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(it, color = MaterialTheme.colorScheme.error)
                if (state.draft == null) TextButton(onClick = viewModel::start) { Text("もう一度読み込む") }
            }
        }
        if (state.isMissing) Text("レシピが見つかりません。", modifier = Modifier.padding(16.dp))

        state.draft?.let { draft ->
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                EditorPane.entries.forEachIndexed { index, entry ->
                    SegmentedButton(
                        selected = pane == entry,
                        onClick = {
                            focus.clearFocus()
                            pane = entry
                            if (entry == EditorPane.Check) viewModel.check()
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, EditorPane.entries.size),
                        label = { Text(entry.label) },
                    )
                }
            }

            when (pane) {
                EditorPane.Write -> WritePane(draft, state, viewModel, linkLookup, linkTargets, personalTagSuggestions)
                EditorPane.Check -> RecipeDraftPreview(draft, state, viewModel)
            }
        }
    }
}

@Composable
private fun SaveConfirmation(state: RecipeEditorUiState, viewModel: RecipeEditorViewModel) {
    val messages = recipeEditorData.messages

    val confirmation = state.confirmation

    when (confirmation) {
        RecipeSaveConfirmation.Publish -> ConfirmDialog(
            messages.publish.title.replace("{visibility}", state.draft?.visibility?.label.orEmpty()),
            messages.publishNotes.text,
            messages.publish.confirm,
            onClose = viewModel::cancelSave,
            onConfirm = { viewModel.confirmSave(confirmation) },
            isDestructive = false,
        )
        RecipeSaveConfirmation.Overwrite -> with(messages.overwrite) {
            ConfirmDialog(title, body, confirm, onClose = viewModel::cancelSave, onConfirm = { viewModel.confirmSave(confirmation) })
        }
        null -> Unit
    }
}

@Composable
private fun ColumnScope.WritePane(
    draft: RecipeDraft,
    state: RecipeEditorUiState,
    viewModel: RecipeEditorViewModel,
    linkLookup: RecipeLinkLookupViewModel,
    linkTargets: List<RecipeLinkTarget>,
    personalTagSuggestions: List<String>,
) {
    val key = state.replacedCount
    val body = rememberHeldText(draft.text, key)
    var isWritingBody by remember { mutableStateOf(false) }
    val fieldModifier = Modifier.fillMaxWidth()

    Column(
        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        draft.notice?.let { Text(it) }
        if (state.isResumed) ResumedNotice(isEnabled = !state.isWorking, onDiscard = viewModel::startOver)

        HeldTextField(draft.name, { name -> viewModel.edit { it.copy(name = name) } }, "レシピ名", fieldModifier, key)
        HeldTextField(draft.yieldText, { text -> viewModel.edit { it.copy(yieldText = text) } }, "できあがりの量", fieldModifier, key)
        HeldTextField(
            draft.text,
            { text -> viewModel.edit { it.copy(text = text) } },
            "本文",
            fieldModifier.onFocusChanged { isWritingBody = it.isFocused },
            singleLine = false,
            minLines = 12,
            supportingText = "${recipeEditorData.messages.headingHint}\n${recipeEditorData.tips}",
            held = body,
        )
        HeldTextField(
            draft.sourceUrl,
            { url -> viewModel.edit { it.copy(sourceUrl = url) } },
            "引用元のURL（なくてもよい）",
            fieldModifier,
            key,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )

        RecipeDraftSettings(draft, state.canPublish, viewModel::edit, personalTagSuggestions)
    }

    if (isWritingBody) {
        RecipeBodyCompletionBar(body.value, draft.linkViews, linkTargets, linkLookup) { changed, link ->
            body.value = changed
            viewModel.edit { draft -> draft.copy(text = changed.text).let { if (link == null) it else it.withLink(link) } }
        }
    }
}

@Composable
private fun ResumedNotice(isEnabled: Boolean, onDiscard: () -> Unit) {
    var isAsking by rememberSaveable { mutableStateOf(false) }

    if (isAsking) {
        ConfirmDialog("書きかけを捨てますか？", "捨てた書きかけは、元に戻せません。", "捨てる", onClose = { isAsking = false }, onConfirm = onDiscard)
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("前の書きかけを開きました。", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        TextButton(onClick = { isAsking = true }, enabled = isEnabled) { Text("書きかけを捨てる") }
    }
}
