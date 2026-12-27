package app.recipion.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.recipion.shared.inventory.InventoryItemForm
import app.recipion.shared.inventory.InventoryPanel
import app.recipion.shared.inventory.InventoryViewModel
import app.recipion.shared.inventory.editForm
import app.recipion.shared.inventory.lotLines
import app.recipion.shared.inventory.stockUnit
import app.recipion.shared.inventory.todayInJapan

// 内訳：入れた分ごとの量と期限。押すと、その分を直す。
@Composable
internal fun InventoryLotList(panel: InventoryPanel, isReadOnly: Boolean, viewModel: InventoryViewModel) {
    val lines = panel.lotLines(todayInJapan())

    if (lines.isEmpty()) return

    Column {
        Text("内訳", style = MaterialTheme.typography.titleSmall)
        lines.forEach { line ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        enabled = !isReadOnly && !panel.isRunning,
                        onClickLabel = "この分を直す",
                        role = Role.Button,
                    ) { viewModel.showItemForm(panel.editForm(line.lotId)) }
                    .heightIn(min = 48.dp)
                    .padding(vertical = 8.dp),
            ) {
                Row {
                    Text(line.label, modifier = Modifier.weight(1f))
                    Text(line.stockLabel)
                }
                if (line.detailLabel.isNotEmpty() || line.badge != null) {
                    Row {
                        Text(line.detailLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        line.badge?.let { ExpiryBadgeText(it) }
                    }
                }
            }
            HorizontalDivider()
        }
    }
}

@Composable
internal fun LotFields(form: InventoryItemForm.EditLot, panel: InventoryPanel, isReadOnly: Boolean, viewModel: InventoryViewModel) {
    Text(form.label, style = MaterialTheme.typography.titleSmall)

    if (!panel.isPresence) {
        QuantityControls(panel, isReadOnly, viewModel)
        HorizontalDivider()
    }

    ExpiryFields(form.expiry) { change -> viewModel.showItemForm(form.copy(expiry = change(form.expiry))) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = form.savesAsDefault, role = Role.Switch) { viewModel.showItemForm(form.copy(savesAsDefault = it)) }
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "保存方法・期限の種類をこの食材の初期値にする",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = form.savesAsDefault, onCheckedChange = null)
    }

    PurchaseUnitFields(
        conversion = form.purchaseUnit,
        stockUnit = panel.item.stockUnit,
        candidates = panel.purchaseUnitCandidates,
        isLabelFixed = false,
        note = "この入れた分だけの換算です。空なら、換算なしになります。",
        onChange = { viewModel.showItemForm(form.copy(purchaseUnit = it)) },
    )
}
