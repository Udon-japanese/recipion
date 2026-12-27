package app.recipion.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.recipion.shared.recipe.PersonalTagResult
import app.recipion.shared.recipe.RecipeDraft
import app.recipion.shared.recipe.RecipeEditorData
import app.recipion.shared.recipe.RecipeVisibility
import app.recipion.shared.recipe.addPersonalTag
import app.recipion.shared.recipe.label
import app.recipion.shared.recipe.publicTagCategories
import app.recipion.shared.recipe.recipeEditorData

typealias EditDraft = ((RecipeDraft) -> RecipeDraft) -> Unit

// 公開範囲・タグ・作り置きなど、文章の外の設定。
@Composable
internal fun RecipeDraftSettings(draft: RecipeDraft, canPublish: Boolean, onEdit: EditDraft, personalTagSuggestions: List<String>) {
    val messages = recipeEditorData.messages

    RecipeSection("公開範囲") {
        Column(modifier = Modifier.selectableGroup()) {
            RecipeVisibility.entries.forEach { visibility ->
                VisibilityRow(
                    visibility,
                    isSelected = draft.visibility == visibility,
                    isEnabled = visibility != RecipeVisibility.Public || canPublish,
                    onSelect = { onEdit { it.copy(visibility = visibility) } },
                )
            }
        }
        when {
            !canPublish -> Text(messages.sourceUrlBlocksPublishing, style = MaterialTheme.typography.bodySmall)
            draft.visibility == RecipeVisibility.Public -> Text(messages.publishNotes.text, style = MaterialTheme.typography.bodySmall)
            draft.visibility == RecipeVisibility.Unlisted -> Text(messages.unlistedHint, style = MaterialTheme.typography.bodySmall)
        }
    }

    RecipeSection("タグ") { TagSummary(draft, onEdit, personalTagSuggestions) }

    RecipeSection("つくるとき") {
        HintedSwitch(messages.stocksWhenMade, draft.stocksWhenMade) { isOn -> onEdit { it.copy(stocksWhenMade = isOn) } }
        HintedSwitch(messages.fixedAmount, !draft.scalable) { isOn -> onEdit { it.copy(scalable = !isOn) } }
    }
}

@Composable
private fun VisibilityRow(visibility: RecipeVisibility, isSelected: Boolean, isEnabled: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .selectable(selected = isSelected, enabled = isEnabled, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = isSelected, onClick = null, enabled = isEnabled)
        Column {
            Text(visibility.label)
            Text(recipeEditorData.messages.visibilityHints[visibility].orEmpty(), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun HintedSwitch(text: RecipeEditorData.LabelWithHint, checked: Boolean, onChange: (Boolean) -> Unit) {
    LabeledSwitch(text.label, checked, onChange)
    Text(text.hint, style = MaterialTheme.typography.bodySmall)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagSummary(draft: RecipeDraft, onEdit: EditDraft, personalTagSuggestions: List<String>) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val publicTags = publicTagCategories.flatMap { it.tags }.filter { it.id in draft.publicTags }
    val labels = publicTags.map { it.label } + draft.personalTags.map { "$it（自分だけ）" }

    if (isOpen) RecipeTagSheet(draft, onEdit, personalTagSuggestions, onClose = { isOpen = false })

    if (labels.isNotEmpty()) Text(labels.joinToString("、"))
    OutlinedButton(onClick = { isOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("タグを選ぶ") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipeTagSheet(draft: RecipeDraft, onEdit: EditDraft, personalTagSuggestions: List<String>, onClose: () -> Unit) {
    val messages = recipeEditorData.messages
    val selected = publicTagCategories.flatMap { it.tags }.filterTo(mutableSetOf()) { it.id in draft.publicTags }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SheetHeading("個人用のタグ", messages.personalTagsHint)
            PersonalTags(draft.personalTags, personalTagSuggestions, onChange = { tags -> onEdit { it.copy(personalTags = tags) } })

            SheetHeading("公開用のタグ", messages.publicTagsHint)
            PublicTagChoices(selected, recipeEditorData.tagLimits.maxPublicTags) { tags ->
                onEdit { it.copy(publicTags = tags.map { tag -> tag.id }) }
            }
        }
    }
}

@Composable
private fun SheetHeading(title: String, hint: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    Text(hint, style = MaterialTheme.typography.bodySmall)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PersonalTags(tags: List<String>, suggestions: List<String>, onChange: (List<String>) -> Unit) {
    var text by remember { mutableStateOf("") }
    var addedCount by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun add(tag: String) = when (val result = addPersonalTag(tags, tag)) {
        is PersonalTagResult.Added -> {
            onChange(result.tags)
            problem = null
            true
        }
        is PersonalTagResult.Rejected -> {
            problem = result.message
            false
        }
    }

    fun addTyped() {
        if (add(text)) {
            text = ""
            addedCount += 1
        }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tags.forEach { tag ->
            FilterChip(
                selected = true,
                onClick = { onChange(tags - tag) },
                label = { Text(tag) },
                modifier = Modifier.semantics { contentDescription = "${tag}を外す" },
            )
        }
        suggestions.filterNot(tags::contains).forEach { tag -> SuggestionChip(onClick = { add(tag) }, label = { Text(tag) }) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HeldTextField(
            text,
            {
                text = it
                problem = null
            },
            "新しいタグ",
            Modifier.weight(1f),
            key = addedCount,
            isError = problem != null,
            supportingText = problem,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { addTyped() }),
        )
        TextButton(onClick = ::addTyped) { Text("足す") }
    }
}
