package app.recipion.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.recipion.shared.inventory.InventoryOperation
import app.recipion.shared.inventory.InventoryPanel
import app.recipion.shared.inventory.InventoryViewModel
import app.recipion.shared.quantity.formatQuantity

// 食材を押すと開くシート：いまの量と、「使った」「買い足した」。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryPanelSheet(panel: InventoryPanel, isReadOnly: Boolean, viewModel: InventoryViewModel) {
    val form = panel.form

    ModalBottomSheet(
        onDismissRequest = viewModel::closePanel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = form == null),
    ) {
        // フォームを開いている間の「戻る」は、シートを閉じずに、量の画面に戻す。
        BackHandler(enabled = form != null) { viewModel.showItemForm(null) }

        Column(
            modifier = Modifier
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Text(panel.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(panel.stockLabel, style = MaterialTheme.typography.titleMedium)
                }
                if (form == null) InventoryItemMenu(panel, isReadOnly, viewModel)
            }

            if (isReadOnly) Text("通信できないため、いまは変更できません。")

            when {
                form != null -> InventoryItemFormFields(form, panel, isReadOnly, viewModel)
                panel.isPresence -> PresenceButton(panel, isReadOnly, viewModel)
                else -> QuantityControls(panel, isReadOnly, viewModel)
            }

            if (form == null) InventoryLotList(panel, isReadOnly, viewModel)

            panel.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun PresenceButton(panel: InventoryPanel, isReadOnly: Boolean, viewModel: InventoryViewModel) {
    val isPresent = panel.total > 0

    Button(
        onClick = { viewModel.adjust(if (isPresent) InventoryOperation.Decrease else InventoryOperation.Increase) },
        enabled = !isReadOnly && !panel.isRunning,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(if (isPresent) "なくなった" else "ある") }
}

@Composable
internal fun QuantityControls(panel: InventoryPanel, isReadOnly: Boolean, viewModel: InventoryViewModel) {
    val canRun = !isReadOnly && !panel.isRunning

    OutlinedTextField(
        value = panel.quantityText,
        onValueChange = viewModel::changePanelQuantity,
        label = { Text("使う量・足す量") },
        singleLine = true,
        // 「1/2」も打てるように、数字だけのキーボードにはしない。
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        trailingIcon = {
            when (val toggled = panel.toggledUnitLabel) {
                null -> Text(panel.unitLabel, modifier = Modifier.padding(end = 16.dp))
                else -> TextButton(
                    onClick = viewModel::togglePanelUnit,
                    modifier = Modifier.semantics { contentDescription = "量の単位を${toggled}にする（いまは${panel.unitLabel}）" },
                ) { Text(panel.unitLabel) }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        panel.fixedPresets.forEach { preset ->
            AssistChip(onClick = { viewModel.chooseFixedPreset(preset) }, label = { Text(preset.label) })
        }
        panel.rememberedPresets.forEach { preset ->
            AssistChip(
                onClick = { viewModel.changePanelQuantity(preset.text) },
                label = { Text(preset.label) },
                modifier = Modifier.semantics { contentDescription = "前に打った量：${preset.label}にする" },
            )
        }
        panel.addAmounts.forEach { amount ->
            AssistChip(onClick = { viewModel.addToPanelQuantity(amount) }, label = { Text("+${formatQuantity(amount, allowFractions = false)}") })
        }
    }

    if (panel.unitOptions.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("量の単位")
            panel.unitOptions.forEach { option ->
                FilterChip(
                    selected = option == panel.baseUnitLabel,
                    onClick = { viewModel.choosePanelUnit(option) },
                    label = { Text(option) },
                )
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = { viewModel.adjust(InventoryOperation.Decrease) },
            enabled = canRun && panel.total > 0,
            modifier = Modifier.weight(1f),
        ) { Text("使った") }
        OutlinedButton(
            onClick = { viewModel.adjust(InventoryOperation.Increase) },
            enabled = canRun && panel.isStockUnit,
            modifier = Modifier.weight(1f),
        ) { Text("買い足した") }
    }

    if (!panel.isStockUnit) {
        Text("買い足すときは、${panel.item.stockUnitLabel}で打ってください。", style = MaterialTheme.typography.bodySmall)
    }
}
