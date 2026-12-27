package app.recipion.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.recipion.shared.inventory.PurchaseUnit
import app.recipion.shared.inventory.PurchaseUnitDraft
import app.recipion.shared.inventory.StockUnit
import app.recipion.shared.inventory.chipLabel
import app.recipion.shared.inventory.isMeasured
import app.recipion.shared.inventory.purchaseUnitQuantityUnits
import app.recipion.shared.inventory.toDraft

// 換算（1個＝110g など）。使う人は限られるので、たたんでおく。
@Composable
internal fun PurchaseUnitFields(
    conversion: PurchaseUnitDraft,
    stockUnit: StockUnit,
    candidates: List<PurchaseUnit>,
    // 「買った単位」を、在庫の単位に決めておく。
    isLabelFixed: Boolean,
    note: String,
    onChange: (PurchaseUnitDraft) -> Unit,
    onUnitChange: (String) -> Unit = { onChange(conversion.copy(quantityUnitLabel = it)) },
) {
    // 呼び名を選べるときは、「1袋＝6枚」のように、在庫の単位でも書ける。
    val quantityUnits = (purchaseUnitQuantityUnits + if (isLabelFixed) emptyList() else listOf(stockUnit.label)).distinct()

    FoldedFields("換算", conversion.summary(stockUnit)) {
        if (candidates.isNotEmpty()) {
            LabeledChips("前の換算") {
                candidates.forEach { candidate ->
                    AssistChip(onClick = { onChange(candidate.toDraft()) }, label = { Text(candidate.chipLabel()) })
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (isLabelFixed) {
                Text("1${conversion.label}＝")
            } else {
                Text("1")
                OutlinedTextField(
                    value = conversion.label,
                    onValueChange = { onChange(conversion.copy(label = it)) },
                    label = { Text("買った単位") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f),
                )
                Text("＝")
            }
            OutlinedTextField(
                value = conversion.quantityText,
                onValueChange = { onChange(conversion.copy(quantityText = it)) },
                label = { Text("1つあたり") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                trailingIcon = { QuantityUnitMenu(conversion.quantityUnitLabel, quantityUnits, allowsOther = !stockUnit.isMeasured, onUnitChange) },
                modifier = Modifier.weight(1.5f),
            )
        }

        if (conversion.quantityUnitLabel !in quantityUnits) {
            OutlinedTextField(
                value = conversion.quantityUnitLabel,
                onValueChange = { onChange(conversion.copy(quantityUnitLabel = it)) },
                label = { Text("1つあたりの単位（枚など）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Text(note, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun QuantityUnitMenu(current: String, units: List<String>, allowsOther: Boolean, onSelect: (String) -> Unit) {
    // 在庫が g・ml のときは、ほかの単位を選んでも、在庫の量に直せない。
    DropdownButton(
        current = if (current in units) current else OTHER_UNIT,
        description = "1つあたりの単位を選ぶ",
        options = units + if (allowsOther) listOf(OTHER_UNIT) else emptyList(),
        onSelect = { onSelect(if (it == OTHER_UNIT) "" else it) },
    )
}

internal const val OTHER_UNIT = "その他"

@Composable
internal fun DropdownButton(current: String, description: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = "$description（いまは$current）" },
        ) { Text("$current ▾") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}
