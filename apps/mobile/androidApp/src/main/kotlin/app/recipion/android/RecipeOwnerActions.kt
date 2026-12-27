package app.recipion.android

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.recipion.shared.recipe.Recipe
import app.recipion.shared.recipe.RecipeOwnerViewModel
import app.recipion.shared.recipe.RecipeVisibility
import app.recipion.shared.recipe.recipeOwnerMessages
import app.recipion.shared.recipe.unlistedShareText

private enum class OwnerDialog { Delete, Regenerate }

// 自分のレシピの操作（削除と、限定公開のパスフレーズ）。
@Composable
internal fun RecipeOwnerActions(recipe: Recipe, viewModel: RecipeOwnerViewModel, onEdit: () -> Unit, onDeleted: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<OwnerDialog?>(null) }
    val isUnlisted = recipe.visibility == RecipeVisibility.Unlisted

    LaunchedEffect(viewModel, isUnlisted) { if (isUnlisted) viewModel.loadPassphrase() }
    LaunchedEffect(state.isDeleted) { if (state.isDeleted) onDeleted() }

    when (dialog) {
        OwnerDialog.Delete -> with(recipeOwnerMessages.delete) {
            ConfirmDialog(title, body, confirm, onClose = { dialog = null }, onConfirm = viewModel::delete)
        }
        OwnerDialog.Regenerate -> with(recipeOwnerMessages.passphrase) {
            ConfirmDialog(regenerateTitle, regenerateBody, "作り直す", onClose = { dialog = null }, onConfirm = viewModel::regeneratePassphrase)
        }
        null -> Unit
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isUnlisted) {
            PassphraseSection(recipe, state.passphrase, isEnabled = !state.isWorking, onRegenerate = { dialog = OwnerDialog.Regenerate })
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onEdit, enabled = !state.isWorking) { Text("編集") }
            TextButton(onClick = { dialog = OwnerDialog.Delete }, enabled = !state.isWorking) {
                Text("削除", color = MaterialTheme.colorScheme.error)
            }
        }

        state.message?.let { Text(it) }
        state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun PassphraseSection(recipe: Recipe, passphrase: String?, isEnabled: Boolean, onRegenerate: () -> Unit) {
    val context = LocalContext.current

    fun share(passphrase: String) {
        val text = unlistedShareText(BuildConfig.API_BASE_URL, recipe.publicId, recipe.name, passphrase)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)

        context.startActivity(Intent.createChooser(send, null))
    }

    RecipeSection("パスフレーズ") {
        SelectionContainer { Text(passphrase ?: "…") }
        Text(recipeOwnerMessages.passphrase.note, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { passphrase?.let(::share) }, enabled = passphrase != null) { Text("共有") }
            TextButton(onClick = onRegenerate, enabled = isEnabled && passphrase != null) { Text("作り直す") }
        }
    }
}

// 元に戻せない操作（isDestructive）や、公開の確認。
@Composable
internal fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
    isDestructive: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = { onClose(); onConfirm() }) {
                Text(confirmLabel, color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("やめる") } },
    )
}
