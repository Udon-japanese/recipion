package app.recipion.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.recipion.shared.inventory.ExpiryDraft
import app.recipion.shared.inventory.dateOfUtcMillis
import app.recipion.shared.inventory.dateToUtcMillis
import app.recipion.shared.inventory.expiryKindOptions
import app.recipion.shared.inventory.storageOptions

// 期限と保存方法の欄（すべて任意）。
@Composable
fun ExpiryFields(expiry: ExpiryDraft, onChange: ((ExpiryDraft) -> ExpiryDraft) -> Unit) {
    var isPicking by rememberSaveable { mutableStateOf(false) }
    val date = expiry.expiresOn

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("期限")
        OutlinedButton(onClick = { isPicking = true }) {
            Text(if (date == null) "日付を選ぶ" else (if (expiry.isEstimated) "約 " else "") + date.replace('-', '/'))
        }
        if (date != null) TextButton(onClick = { onChange { it.withDate(null) } }) { Text("消す") }
    }

    if (expiry.isEstimated) {
        Text("目安の日付です。袋やパックに日付があれば、直してください。", style = MaterialTheme.typography.bodySmall)
    }

    FoldedFields("保存方法・期限の種類", expiry.detailsLabel) {
        LabeledChips("保存方法") {
            storageOptions.forEach { (storage, label) ->
                FilterChip(
                    selected = expiry.storage == storage,
                    onClick = { onChange { it.toggleStorage(storage) } },
                    label = { Text(label) },
                )
            }
        }
        LabeledChips("期限の種類") {
            expiryKindOptions.forEach { (kind, label) ->
                FilterChip(
                    selected = expiry.kind == kind,
                    onClick = { onChange { it.toggleKind(kind) } },
                    label = { Text(label) },
                )
            }
        }
    }

    if (isPicking) {
        ExpiryDatePicker(
            date = date,
            onSelect = { selected ->
                isPicking = false
                onChange { it.withDate(selected) }
            },
            onDismiss = { isPicking = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpiryDatePicker(date: String?, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = date?.let(::dateToUtcMillis))
    val selected = state.selectedDateMillis

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { if (selected != null) onSelect(dateOfUtcMillis(selected)) }, enabled = selected != null) { Text("決める") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("やめる") } },
    ) { DatePicker(state) }
}

// いまの中身を1行で見せて、押すと開く欄。
@Composable
internal fun FoldedFields(title: String, summary: String, content: @Composable ColumnScope.() -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { isOpen = !isOpen }
            .semantics { stateDescription = if (isOpen) "開いています" else "閉じています" }
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodySmall)
        Text(summary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (isOpen) "閉じる" else "変える", color = MaterialTheme.colorScheme.primary)
    }

    if (isOpen) Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}
