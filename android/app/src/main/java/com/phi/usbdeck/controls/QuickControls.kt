package com.phi.usbdeck.controls

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.dashboard.DashboardCard
import com.phi.usbdeck.dashboard.AdaptiveText

private val iconPaths = mapOf(
    "grid" to "M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h6v6h-6z",
    "app" to "M4 4h16v16H4z M4 9h16 M8 4v5",
    "folder" to "M3 7V4h7l2 3h9v13H3z M3 9h18",
    "keyboard" to "M3 6h18v12H3z M6 9h1 M10 9h1 M14 9h1 M18 9h1 M6 12h1 M10 12h1 M14 12h1 M18 12h1 M7 15h10",
    "note" to "M6 3h9l4 4v14H6z M14 3v5h5 M9 12h7 M9 16h7",
    "browser" to "M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0 M3 12h18 M12 3c-5 5-5 13 0 18 M12 3c5 5 5 13 0 18",
    "music" to "M9 18V5l11-2v13 M9 8l11-2 M9 18a3 2 0 1 1-3-2 3 2 0 0 1 3 2 M20 16a3 2 0 1 1-3-2 3 2 0 0 1 3 2",
    "terminal" to "M3 4h18v16H3z M6 8l4 4-4 4 M13 16h5",
    "star" to "M12 3l3 6 6 1-4.5 4.5 1 6.5-5.5-3-5.5 3 1-6.5L3 10l6-1z"
)

@Composable
private fun QuickIcon(code: String, modifier: Modifier) {
    val vector = remember(code) {
        ImageVector.Builder("Quick control", 24.dp, 24.dp, 24f, 24f).addPath(
            pathData = PathParser().parsePathString(iconPaths[code] ?: iconPaths.getValue("grid")).toNodes(),
            fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        ).build()
    }
    Icon(vector, contentDescription = null, modifier = modifier)
}

@Composable
fun QuickControls(state: UsbUiState, run: (String) -> Unit, modifier: Modifier = Modifier) {
    val buttons = remember(state.buttons) { state.buttons.sortedBy { it.order }.take(18) }
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.testTag("quick-page")) {
        val compact = maxHeight < 300.dp
        val gap = if (compact) 4.dp else 8.dp
        DashboardCard(Modifier.fillMaxSize(), if (compact) 4.dp else 8.dp) {
            Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                AdaptiveText(if (state.buttons.size > 18) "Điều khiển nhanh (18/${state.buttons.size})" else "Điều khiển nhanh",
                    Modifier.weight(2f).fillMaxHeight(), 20.sp, style = MaterialTheme.typography.titleMedium)
                AdaptiveText(state.connection.label, Modifier.weight(1f).fillMaxHeight(), 14.sp,
                    MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
            }
            Spacer(Modifier.height(gap))
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().testTag("quick-grid").semantics { collectionInfo = CollectionInfo(3, 6) }) {
                if (buttons.isEmpty()) {
                    AdaptiveText("Thêm nút trong USB Deck trên Windows", Modifier.fillMaxSize().testTag("empty-grid"),
                        18.sp, MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                } else {
                    val cellHeight = ((maxHeight - gap * 2) / 3).coerceAtLeast(1.dp)
                    val pad = if (cellHeight < 90.dp) 4.dp else 8.dp
                    val inside = (cellHeight - pad * 2).coerceAtLeast(1.dp)
                    val iconSize = minOf(40.dp, inside * 0.5f)
                    val iconGap = if (cellHeight < 90.dp) 2.dp else 4.dp
                    val labelHeight = (inside - iconSize - iconGap).coerceAtLeast(1.dp)
                    val font = minOf(14f, labelHeight.value / (2f * 1.15f * fontScale)).coerceAtLeast(1f).sp
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                        repeat(3) { row ->
                            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                                repeat(6) { column ->
                                    val button = buttons.getOrNull(row * 6 + column)
                                    if (button == null) Spacer(Modifier.weight(1f).fillMaxHeight())
                                    else {
                                        val pending = button.id in state.pendingButtonIds
                                        val image = remember(button.imageData) { decodeButtonImage(button.imageData) }
                                        val enabled = state.connection == UsbConnectionState.CONNECTED && !pending
                                        Surface(onClick = { run(button.id) }, enabled = enabled,
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (enabled) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                            contentColor = if (enabled) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f).fillMaxHeight().testTag("quick-button:${button.id}").semantics {
                                                collectionItemInfo = CollectionItemInfo(row, 1, column, 1)
                                                if (pending) stateDescription = "Đang chờ kết quả"
                                            }) {
                                            Column(Modifier.fillMaxSize().padding(pad), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center) {
                                                if (pending) CircularProgressIndicator(Modifier.size(iconSize), strokeWidth = 2.dp)
                                                else if (image != null) Image(image, null, Modifier.size(iconSize), contentScale = ContentScale.Fit)
                                                else QuickIcon(button.icon, Modifier.size(iconSize))
                                                Spacer(Modifier.height(iconGap))
                                                Text(button.label, Modifier.fillMaxWidth().height(labelHeight), fontSize = font,
                                                    lineHeight = (font.value * 1.15f).sp, textAlign = TextAlign.Center,
                                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(gap))
            AdaptiveText(state.actionMessage.orEmpty(), Modifier.fillMaxWidth().height(24.dp).testTag("action-feedback")
                .semantics { liveRegion = LiveRegionMode.Polite }, 12.sp, MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}
