package app.recipion.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.report.ReportViewModel

// 通報のフォーム。送れたら、お礼と「閉じる」に替わる。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportSheet(viewModel: ReportViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form = state.target?.form ?: return

    ModalBottomSheet(onDismissRequest = viewModel::close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(form.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })

            if (!state.isDone) {
                Text(form.legend, style = MaterialTheme.typography.labelLarge)
                Column(modifier = Modifier.selectableGroup()) {
                    form.reasons.forEach { reason ->
                        val isSelected = reason.value == state.reason

                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .selectable(selected = isSelected, role = Role.RadioButton) { viewModel.chooseReason(reason.value) }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = isSelected, onClick = null)
                            Text(reason.label)
                        }
                    }
                }
                OutlinedTextField(
                    value = state.detail,
                    onValueChange = viewModel::writeDetail,
                    label = { Text("詳しい内容（なくてもよい）") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            state.message?.let { Text(it, color = if (state.isDone) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error) }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = viewModel::close) { Text(if (state.isDone) "閉じる" else "やめる") }
                if (!state.isDone) {
                    Button(onClick = viewModel::send, enabled = !state.isSending, modifier = Modifier.weight(1f)) { Text("通報する") }
                }
            }
        }
    }
}
