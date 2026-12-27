package app.recipion.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.inventory.ExpiryBadge
import app.recipion.shared.inventory.ExpiryLevel
import app.recipion.shared.inventory.InventoryGroupBy
import app.recipion.shared.inventory.InventoryTile
import app.recipion.shared.inventory.InventoryUiState
import app.recipion.shared.inventory.InventoryViewModel
import app.recipion.shared.inventory.inventoryGroupByOptions
import app.recipion.shared.inventory.label
import app.recipion.shared.inventory.quantityLabel
import app.recipion.shared.inventory.spokenLabel
import app.recipion.shared.inventory.useSoonLabel

@Composable
fun InventoryScreen(viewModel: InventoryViewModel, account: @Composable () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // 開いたときと、アプリに戻ったときに読む。
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader("在庫") {
            TextButton(onClick = viewModel::refresh, enabled = !state.isLoading) { Text("更新") }
            TextButton(onClick = viewModel::openRegistration, enabled = state.canRegister) { Text("追加") }
            account()
        }

        if (state.isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::search,
            label = { Text("在庫を探す") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GroupByMenu(state.settings.by, viewModel::groupBy)
            FilterChip(
                selected = state.settings.hideOutOfStock,
                onClick = { viewModel.setHideOutOfStock(!state.settings.hideOutOfStock) },
                label = { Text("ない在庫をかくす") },
            )
        }

        state.cachedAt?.let { CachedNotice("在庫", it, state.isOffline) }

        state.errorMessage?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }

        InventoryRows(state, onOpen = viewModel::openPanel)
    }

    state.panel?.let { InventoryPanelSheet(it, state.isReadOnly, viewModel) }
    if (state.registration.isOpen) InventoryRegistrationSheet(state.registration, state.canRegister, viewModel)
}

@Composable
private fun GroupByMenu(selected: InventoryGroupBy, onSelect: (InventoryGroupBy) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = inventoryGroupByOptions.first { (by) -> by == selected }.second

    Box {
        TextButton(onClick = { expanded = true }) { Text("まとめ方：$selectedLabel") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            inventoryGroupByOptions.forEach { (by, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        expanded = false
                        onSelect(by)
                    },
                )
            }
        }
    }
}

@Composable
private fun InventoryRows(state: InventoryUiState, onOpen: (itemId: String) -> Unit) {
    val itemCount = state.itemCount ?: return

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        if (state.arrangement.useSoon.isNotEmpty()) {
            item(key = "use-soon") { UseSoon(state.arrangement.useSoon, onOpen) }
        }

        state.arrangement.sections.forEach { section ->
            item(key = "section-${section.label}") {
                Text(
                    "${section.label}（${section.tiles.size}）",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
                )
            }
            items(section.tiles, key = { it.key }) { tile ->
                InventoryRow(tile, showZone = state.settings.by != InventoryGroupBy.Zone, onOpen = { onOpen(tile.itemId) })
                HorizontalDivider()
            }
        }

        if (state.arrangement.sections.isEmpty() && state.errorMessage == null) {
            item(key = "empty") {
                Text(
                    when {
                        itemCount == 0 -> "在庫はまだありません。買い物メモで購入を確定するか、「追加」から入れると、ここに並びます。"
                        state.settings.hideOutOfStock && state.query.isBlank() -> "ある在庫はありません（ない在庫は、かくしています）。"
                        else -> "見つかりませんでした。"
                    },
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun UseSoon(tiles: List<InventoryTile>, onOpen: (itemId: String) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            Text(
                "早めに使う",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
            )
            tiles.forEach { tile ->
                Row(modifier = Modifier.clickable { onOpen(tile.itemId) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(tile.name, modifier = Modifier.weight(1f))
                    tile.expiry?.let { Text(it.useSoonLabel(), color = expiryColor(it.level)) }
                }
            }
        }
    }
}

@Composable
private fun InventoryRow(tile: InventoryTile, showZone: Boolean, onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .clearAndSetSemantics { contentDescription = tile.spokenLabel() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(tile.name)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tile.expiry?.let { ExpiryBadgeText(it) }
                if (showZone) {
                    Text(
                        tile.zone.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        // 量がないときは、「約 0個」ではなく「なし」。
        Text(
            if (tile.isOutOfStock) "なし" else tile.quantityLabel(),
            color = if (tile.isOutOfStock) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun ExpiryBadgeText(expiry: ExpiryBadge) = Text(
    expiry.text + if (expiry.isEstimated) "（目安）" else "",
    style = MaterialTheme.typography.bodySmall,
    color = expiryColor(expiry.level),
)

@Composable
private fun expiryColor(level: ExpiryLevel) =
    if (level == ExpiryLevel.Near) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
