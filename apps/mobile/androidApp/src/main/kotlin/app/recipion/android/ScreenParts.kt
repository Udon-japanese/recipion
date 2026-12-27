package app.recipion.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// 在庫とレシピの画面で、同じ部品。

@Composable
fun ScreenHeader(title: String, actions: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        actions()
    }
}

// ログインしていないとき。
@Composable
fun GuestScreen(title: String, onLogin: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title) {}
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("ログインすると${title}を確認できます。")
            Button(onClick = onLogin) { Text("ログイン") }
        }
    }
}

private val cachedAtFormat = DateTimeFormatter.ofPattern("M月d日 H:mm")

// 端末の控えを出しているとき。
@Composable
fun CachedNotice(subject: String, cachedAt: String, isOffline: Boolean) {
    val reason = if (isOffline) "通信できないため" else "${subject}を読み込めなかったため"
    val time = Instant.parse(cachedAt).atZone(ZoneId.systemDefault()).format(cachedAtFormat)

    Text(
        "${reason}、保存済みの${subject}を表示しています。最終更新：$time",
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}
