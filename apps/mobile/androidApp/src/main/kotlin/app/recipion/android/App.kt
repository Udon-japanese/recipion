package app.recipion.android

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.recipion.shared.inventory.InventoryViewModel
import app.recipion.shared.session.LoginViewModel
import app.recipion.shared.session.SessionState
import app.recipion.shared.session.SessionViewModel
import app.recipion.shared.shopping.OwnerScope
import app.recipion.shared.shopping.ShoppingMemoViewModel

private enum class Tab(val label: String, val icon: String) {
    Shopping("買い物メモ", "shopping-bag"),
    Inventory("在庫", "inventory-box"),
    Recipes("レシピ", "book"),
}

@Composable
fun App(dependencies: AppDependencies) {
    val session = viewModel { with(dependencies) { SessionViewModel(api, shoppingSyncer, purchaseSyncer, inventoryRepository, recipeRepository) } }
    val state by session.state.collectAsStateWithLifecycle()
    val updateRequired by session.updateRequired.collectAsStateWithLifecycle()
    val unsentCount by session.unsentCount.collectAsStateWithLifecycle()
    var showLogin by rememberSaveable { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        when (val current = state) {
            SessionState.Checking -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            SessionState.SignedOut ->
                if (showLogin) {
                    LoginScreen(
                        viewModel {
                            LoginViewModel(dependencies.api, onSignedIn = {
                                showLogin = false
                                session.load()
                            })
                        },
                        onCancel = { showLogin = false },
                    )
                } else {
                    TabsFor(OwnerScope.Guest, dependencies, onLogin = { showLogin = true }) {
                        TextButton(onClick = { showLogin = true }) { Text("ログイン") }
                    }
                }
            is SessionState.SignedIn -> TabsFor(current.ownerScope, dependencies, onLogin = {}) {
                AccountMenu(name = current.profile?.name, onSignOut = session::signOut)
            }
            is SessionState.LoadFailed -> LoadFailed(current.message, onRetry = session::load)
        }
    }

    unsentCount?.let { count ->
        AlertDialog(
            onDismissRequest = session::cancelSignOut,
            title = { Text("送れていない変更があります") },
            text = { Text("買い物メモの変更と、買ったものの在庫への反映を、合わせて${count}件、まだサーバーに送れていません。ログアウトすると、これらは消えます。") },
            dismissButton = { TextButton(onClick = session::cancelSignOut) { Text("やめる") } },
            confirmButton = { TextButton(onClick = session::confirmSignOut) { Text("消してログアウト") } },
        )
    }

    if (updateRequired) {
        UpdateRequiredDialog()
    }
}

// 持ち主ごとに、画面の状態を分ける（ログインの前後で、別のメモ）。
@Composable
private fun TabsFor(
    ownerScope: OwnerScope,
    dependencies: AppDependencies,
    onLogin: () -> Unit,
    account: @Composable () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.Shopping) }
    val tabs = rememberSaveableStateHolder()
    // キーボードを出している間は、ナビをたたんで、入力の場所を空ける。
    val isKeyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    BackHandler(enabled = tab != Tab.Shopping) { tab = Tab.Shopping }

    Column {
        Box(modifier = Modifier.weight(1f)) {
            // 別のタブを見て戻っても、開いていたレシピや位置を保つ（ログインする人が変わったら、別のもの）。
            tabs.SaveableStateProvider("$tab:${ownerScope.key}") {
                when (tab) {
                    Tab.Shopping -> ShoppingScreen(
                        viewModel(key = "shopping:${ownerScope.key}") {
                            ShoppingMemoViewModel(ownerScope, dependencies.shoppingSyncer, dependencies.purchaseSyncer, dependencies.inventoryRepository)
                        },
                        account = account,
                    )
                    Tab.Inventory -> when (ownerScope) {
                        OwnerScope.Guest -> GuestScreen(tab.label, onLogin)
                        is OwnerScope.User -> InventoryScreen(
                            viewModel(key = "inventory:${ownerScope.key}") {
                                InventoryViewModel(ownerScope, dependencies.inventoryRepository, dependencies.purchaseSyncer)
                            },
                            account = account,
                        )
                    }
                    Tab.Recipes -> when (ownerScope) {
                        OwnerScope.Guest -> GuestScreen(tab.label, onLogin)
                        is OwnerScope.User -> RecipesTab(ownerScope, dependencies, onOpenShopping = { tab = Tab.Shopping }, account)
                    }
                }
            }
        }

        if (!isKeyboardOpen) {
            // 画面の端の余白は、外側の safeDrawingPadding で空けている。
            NavigationBar(windowInsets = WindowInsets(0)) {
                Tab.entries.forEach { entry ->
                    NavigationBarItem(
                        selected = tab == entry,
                        onClick = { tab = entry },
                        icon = { RecipionIcon(entry.icon) },
                        label = { Text(entry.label) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountMenu(name: String?, onSignOut: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        TextButton(onClick = { expanded = true }) { Text(name?.let { "$it さん" } ?: "アカウント") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("ログアウト") },
                onClick = {
                    expanded = false
                    onSignOut()
                },
            )
        }
    }
}

@Composable
private fun LoadFailed(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message)
        Button(onClick = onRetry) { Text("もう一度読み込む") }
    }
}

@Composable
private fun UpdateRequiredDialog() {
    val context = LocalContext.current
    var dismissed by remember { mutableStateOf(false) }

    if (dismissed) return

    AlertDialog(
        onDismissRequest = { dismissed = true },
        title = { Text("アプリを更新してください") },
        text = { Text("アプリが新しくなりました。更新するまで、保存や読み込みができません。入力中の内容は、更新すると消えます。") },
        dismissButton = { TextButton(onClick = { dismissed = true }) { Text("あとで") } },
        confirmButton = {
            TextButton(
                onClick = {
                    val store = Uri.parse("https://play.google.com/store/apps/details?id=${context.packageName}")

                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, store))
                    } catch (error: ActivityNotFoundException) {
                        dismissed = true
                    }
                },
            ) { Text("更新する") }
        },
    )
}
