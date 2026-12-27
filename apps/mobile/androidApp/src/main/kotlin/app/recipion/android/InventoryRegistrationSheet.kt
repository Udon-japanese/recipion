package app.recipion.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.recipion.shared.inventory.InventoryRegistrationDraft
import app.recipion.shared.inventory.InventoryRegistrationSheet
import app.recipion.shared.inventory.InventoryViewModel
import app.recipion.shared.inventory.PurchaseUnitDraft
import app.recipion.shared.inventory.chipLabel
import app.recipion.shared.inventory.purchaseUnitQuantityUnits
import app.recipion.shared.inventory.toDraft
import app.recipion.shared.inventory.todayInJapan
import app.recipion.shared.inventory.trackingModeOptions

// 在庫に追加するシート。続けて追加できるよう、追加しても閉じない。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryRegistrationSheet(sheet: InventoryRegistrationSheet, canRegister: Boolean, viewModel: InventoryViewModel) {
    val draft = sheet.draft
    val nameFocus = remember { FocusRequester() }
    val today = todayInJapan()

    // 追加できたら、続けて次の食材名を打てるようにする。
    LaunchedEffect(sheet.added.size) { if (sheet.added.isNotEmpty()) nameFocus.requestFocus() }

    ModalBottomSheet(
        onDismissRequest = viewModel::closeRegistration,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("在庫に追加", style = MaterialTheme.typography.titleMedium)

            if (!canRegister) Text("在庫を読み込めていないため、いまは追加できません。")

            IngredientNameField(
                name = draft.name,
                onNameChange = viewModel::renameRegistration,
                label = "食材名",
                imeAction = ImeAction.Next,
                modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
            )

            if (!draft.isPresence) key(sheet.added.size) { QuantityFields(draft, viewModel) }

            // 在庫にある食材のカテゴリは、変えない。
            if (!draft.isInStock) {
                CategoryPicker(
                    categoryId = draft.categoryId,
                    isAutomatic = draft.isCategoryAutomatic,
                    onSelect = { id -> viewModel.changeRegistrationDraft { it.withCategory(id) } },
                )
            }

            // 追加したら、開いた欄をたたむ。
            key(sheet.added.size) {
                ExpiryFields(draft.expiry(today)) { change -> viewModel.changeRegistrationDraft { it.changeExpiry(today, change) } }
            }

            LabeledChips("数え方") {
                trackingModeOptions.forEach { (mode, label) ->
                    FilterChip(
                        selected = draft.trackingMode == mode,
                        onClick = { viewModel.changeRegistrationDraft { it.withTrackingMode(mode) } },
                        label = { Text(label) },
                    )
                }
            }

            sheet.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            if (sheet.added.isNotEmpty()) {
                Text(
                    "入れたもの：${sheet.added.joinToString("、")}",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = viewModel::closeRegistration) { Text(if (sheet.added.isEmpty()) "閉じる" else "完了") }
                Button(onClick = viewModel::register, enabled = canRegister && !sheet.isSubmitting) { Text("追加") }
            }
        }
    }
}

@Composable
private fun QuantityFields(draft: InventoryRegistrationDraft, viewModel: InventoryViewModel) {
    OutlinedTextField(
        value = draft.quantityText,
        onValueChange = { text -> viewModel.changeRegistrationDraft { it.copy(quantityText = text) } },
        label = { Text("数量（空なら、食材だけを追加）") },
        singleLine = true,
        // 「1/2」も打てるように、数字だけのキーボードにはしない。
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { viewModel.register() }),
        trailingIcon = { UnitMenu(draft, viewModel) },
        modifier = Modifier.fillMaxWidth(),
    )

    if (draft.presets.isNotEmpty()) {
        LabeledChips("よく使う数量") {
            draft.presets.forEach { preset ->
                AssistChip(
                    onClick = { viewModel.changeRegistrationDraft { it.copy(quantityText = preset.text) } },
                    label = { Text(preset.label) },
                )
            }
        }
    }

    if (draft.isCustomUnit) {
        OutlinedTextField(
            value = draft.customUnitLabel,
            onValueChange = { text -> viewModel.changeRegistrationDraft { it.withCustomUnit(text) } },
            label = { Text("単位の呼び名（箱、切れなど）") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (draft.isInStock) {
        Text("在庫にあるので、単位は${draft.unit.stock.label}のままです。", style = MaterialTheme.typography.bodySmall)
    }

    PurchaseUnitFields(draft, viewModel)
}

// 換算（1個＝110g など）。使う人は限られるので、たたんでおく。
@Composable
private fun PurchaseUnitFields(draft: InventoryRegistrationDraft, viewModel: InventoryViewModel) {
    val conversion = draft.purchaseUnit

    fun change(purchaseUnit: PurchaseUnitDraft) = viewModel.changeRegistrationDraft { it.withPurchaseUnit(purchaseUnit) }

    FoldedFields("換算", conversion.summary(draft.unit.stock)) {
        if (draft.purchaseUnitCandidates.isNotEmpty()) {
            LabeledChips("前の換算") {
                draft.purchaseUnitCandidates.forEach { candidate ->
                    AssistChip(onClick = { change(candidate.toDraft()) }, label = { Text(candidate.chipLabel()) })
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (draft.isPurchaseUnitLabelFixed) {
                Text("1${conversion.label}＝")
            } else {
                Text("1")
                OutlinedTextField(
                    value = conversion.label,
                    onValueChange = { change(conversion.copy(label = it)) },
                    label = { Text("買った単位") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f),
                )
                Text("＝")
            }
            OutlinedTextField(
                value = conversion.quantityText,
                onValueChange = { change(conversion.copy(quantityText = it)) },
                label = { Text("1つあたり") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                trailingIcon = { PurchaseUnitMenu(draft, viewModel) },
                modifier = Modifier.weight(1.5f),
            )
        }

        if (conversion.quantityUnitLabel !in purchaseUnitQuantityUnits) {
            OutlinedTextField(
                value = conversion.quantityUnitLabel,
                onValueChange = { change(conversion.copy(quantityUnitLabel = it)) },
                label = { Text("1つあたりの単位（枚など）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Text("今回入れる分だけの換算です。空なら、換算なしになります。", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PurchaseUnitMenu(draft: InventoryRegistrationDraft, viewModel: InventoryViewModel) {
    val current = draft.purchaseUnit.quantityUnitLabel
    val isListed = current in purchaseUnitQuantityUnits

    // 在庫が g・ml のときは、ほかの単位を選んでも、在庫の量に直せない。
    DropdownButton(
        current = if (isListed) current else OTHER_UNIT,
        description = "1つあたりの単位を選ぶ",
        options = purchaseUnitQuantityUnits + if (draft.isPurchaseUnitLabelFixed) listOf(OTHER_UNIT) else emptyList(),
        onSelect = { viewModel.chooseRegistrationPurchaseUnit(if (it == OTHER_UNIT) "" else it) },
    )
}

private const val OTHER_UNIT = "その他"

// 数量の単位。選べるものが1つなら、文字だけを出す。
@Composable
private fun UnitMenu(draft: InventoryRegistrationDraft, viewModel: InventoryViewModel) {
    val current = draft.unit.inputLabel

    if (draft.unitOptions.size == 1) {
        Text(current, modifier = Modifier.padding(end = 16.dp))
        return
    }

    DropdownButton(
        current = current,
        description = "単位を選ぶ",
        options = draft.unitOptions.map { it.inputLabel } + if (draft.allowsCustomUnit) listOf(OTHER_UNIT) else emptyList(),
        onSelect = { label ->
            val unit = draft.unitOptions.find { it.inputLabel == label }

            if (unit == null) viewModel.changeRegistrationDraft { it.withCustomUnit() } else viewModel.chooseRegistrationUnit(unit)
        },
    )
}

@Composable
private fun DropdownButton(current: String, description: String, options: List<String>, onSelect: (String) -> Unit) {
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

@Composable
internal fun LabeledChips(label: String, chips: @Composable RowScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = chips,
        )
    }
}
