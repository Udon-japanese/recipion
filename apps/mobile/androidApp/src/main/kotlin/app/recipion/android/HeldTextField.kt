package app.recipion.android

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

// 欄の側で持つ文字とカーソル。
@Composable
fun rememberHeldText(initialText: String, key: Any?): MutableState<TextFieldValue> =
    remember(key) { mutableStateOf(TextFieldValue(initialText, TextRange(initialText.length))) }

/**
 * 打っている文字を、欄の側で持つ入力欄。
 * ViewModel の値をそのまま欄に戻すと、届くのが遅れたときに、日本語の変換が途切れる。
 * ViewModel の側で文字を入れ替えたときは、key を変えて、作り直す。
 */
@Composable
fun HeldTextField(
    initialText: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    key: Any? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    held: MutableState<TextFieldValue> = rememberHeldText(initialText, key),
) {
    var field by held

    OutlinedTextField(
        value = field,
        onValueChange = {
            val isChanged = it.text != field.text

            field = it
            if (isChanged) onChange(it.text)
        },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine,
        minLines = minLines,
        isError = isError,
        supportingText = supportingText?.let { { Text(it) } },
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = modifier,
    )
}
