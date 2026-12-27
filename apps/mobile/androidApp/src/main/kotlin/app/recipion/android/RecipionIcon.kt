package app.recipion.android

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import app.recipion.shared.config.iconPaths

private const val VIEWPORT = 24f

// Web と同じ線のアイコン（shared-data/generated/icons.json）。色は、まわりの文字の色に従う。
@Composable
fun RecipionIcon(name: String) {
    val image = remember(name) {
        ImageVector.Builder(name, VIEWPORT.dp, VIEWPORT.dp, VIEWPORT, VIEWPORT)
            .addPath(
                pathData = addPathNodes(iconPaths.getValue(name)),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
    }

    Icon(image, contentDescription = null)
}
