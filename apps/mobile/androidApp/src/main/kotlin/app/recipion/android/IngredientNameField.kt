package app.recipion.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.recipion.shared.ingredient.suggestIngredientNames

// 食材名の入力欄。打っている間（変換中も）、欄のすぐ上に候補を並べる（下は、キーボードの変換候補が出るため）。
@Composable
fun IngredientNameField(
    name: String,
    onNameChange: (String) -> Unit,
    label: String,
    imeAction: ImeAction,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {},
) {
    // 変換中の範囲を持つため、文字だけでなく TextFieldValue で持つ。
    var field by remember { mutableStateOf(TextFieldValue(name, TextRange(name.length))) }
    var isFocused by remember { mutableStateOf(false) }

    // 足したあとなど、外で名前が変わったら合わせる（変換中の範囲も外れる）。
    val shown = if (field.text == name) field else TextFieldValue(name, TextRange(name.length))
    val isComposing = shown.composition != null
    val suggestions = remember(name, isComposing) { suggestIngredientNames(name, isComposing) }

    fun change(next: TextFieldValue) {
        field = next
        if (next.text != name) onNameChange(next.text)
    }

    Column(modifier = modifier) {
        if (isFocused && suggestions.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestions.forEach { suggestion ->
                    SuggestionChip(
                        onClick = { change(TextFieldValue(suggestion, TextRange(suggestion.length))) },
                        label = { Text(suggestion) },
                    )
                }
            }
        }
        OutlinedTextField(
            value = shown,
            onValueChange = ::change,
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = imeAction),
            keyboardActions = if (imeAction == ImeAction.Done) KeyboardActions(onDone = { onDone() }) else KeyboardActions.Default,
            modifier = Modifier.fillMaxWidth().onFocusChanged { isFocused = it.isFocused },
        )
    }
}
