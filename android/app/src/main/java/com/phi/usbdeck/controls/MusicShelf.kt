package com.phi.usbdeck.controls

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.dashboard.AdaptiveText
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle
import kotlin.math.ceil
import kotlin.math.floor

/** A finite shelf sized from the pager's actual viewport; no nested scrolling. */
@Composable
fun MusicShelf(state: UsbUiState, open: (String) -> Unit, modifier: Modifier = Modifier,
    header: (@Composable (Modifier) -> Unit)? = null) {
    val items = remember(state.music) { state.music.sortedBy { it.order } }
    var requestedPage by rememberSaveable { mutableIntStateOf(0) }
    val density = LocalDensity.current
    BoxWithConstraints(modifier.testTag("music-page")) {
        val gap = if (maxHeight < 260.dp) 6.dp else 10.dp
        val headerHeight = if (header != null) minOf(40.dp, maxHeight * 0.16f) else 0.dp
        val footerHeight = minOf(32.dp, maxHeight * 0.16f)
        val messageHeight = minOf(20.dp, maxHeight * 0.1f)
        val gridHeight = (maxHeight - headerHeight - footerHeight - messageHeight - gap * 3).coerceAtLeast(1.dp)
        val columns = if (maxWidth >= 600.dp && density.fontScale <= 1.5f) 2 else 1
        val targetHeight = 66f * density.fontScale.coerceAtLeast(1f)
        val rows = floor((gridHeight.value + gap.value) / (targetHeight + gap.value)).toInt().coerceAtLeast(1)
        val capacity = columns * rows
        val pages = ceil(items.size.toFloat() / capacity).toInt().coerceAtLeast(1)
        val page = requestedPage.coerceIn(0, pages - 1)
        LaunchedEffect(page) { requestedPage = page }
        val cardHeight = (gridHeight - gap * (rows - 1)) / rows
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            if (header != null) header(Modifier.fillMaxWidth().height(headerHeight))
            Box(Modifier.fillMaxWidth().height(gridHeight).testTag("music-shelf")) {
                if (items.isEmpty()) Box(Modifier.fillMaxSize().testTag("music-empty"), contentAlignment = Alignment.Center) {
                    AdaptiveText("Thêm liên kết nhạc đầu tiên trên Windows", Modifier.fillMaxWidth().height(36.dp),
                        16.sp, DeckStyle.SecondaryText, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                } else Column(Modifier.fillMaxSize().semantics { collectionInfo = CollectionInfo(rows, columns) },
                    verticalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(rows) { row ->
                        Row(Modifier.fillMaxWidth().height(cardHeight), horizontalArrangement = Arrangement.spacedBy(gap)) {
                            repeat(columns) { column ->
                                val item = items.getOrNull(page * capacity + row * columns + column)
                                if (item == null) Spacer(Modifier.weight(1f).fillMaxHeight())
                                else key(item.id) {
                                    MusicCard(item, state, open, Modifier.weight(1f).fillMaxHeight(), row, column)
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(footerHeight).testTag("music-pagination"),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = { requestedPage = page - 1 }, enabled = page > 0,
                    shape = RoundedCornerShape(6.dp), color = DeckStyle.Panel,
                    modifier = Modifier.width(48.dp).fillMaxHeight().testTag("music-previous")
                        .semantics { contentDescription = "Nhóm nhạc trước" }) {
                    Box(contentAlignment = Alignment.Center) { Icon(Lucide.ChevronLeft, null, Modifier.size(18.dp),
                        tint = DeckStyle.Text.copy(alpha = if (page > 0) 1f else 0.3f)) }
                }
                AdaptiveText("${page + 1} / $pages", Modifier.width(80.dp).fillMaxHeight(), 12.sp,
                    DeckStyle.SecondaryText, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Surface(onClick = { requestedPage = page + 1 }, enabled = page + 1 < pages,
                    shape = RoundedCornerShape(6.dp), color = DeckStyle.Panel,
                    modifier = Modifier.width(48.dp).fillMaxHeight().testTag("music-next")
                        .semantics { contentDescription = "Nhóm nhạc sau" }) {
                    Box(contentAlignment = Alignment.Center) { Icon(Lucide.ChevronRight, null, Modifier.size(18.dp),
                        tint = DeckStyle.Text.copy(alpha = if (page + 1 < pages) 1f else 0.3f)) }
                }
            }
            AdaptiveText(state.musicMessage ?: if (state.connection != UsbConnectionState.CONNECTED)
                "Kết nối USB để mở nhạc trên Windows" else "Chạm để mở liên kết trên Windows",
                Modifier.fillMaxWidth().height(messageHeight).testTag("music-feedback"), 11.sp, DeckStyle.SecondaryText)
        }
    }
}

@Composable
private fun MusicCard(item: MusicShortcut, state: UsbUiState, open: (String) -> Unit,
    modifier: Modifier, row: Int, column: Int) {
    val pending = item.id in state.pendingMusicIds
    val connected = state.connection == UsbConnectionState.CONNECTED
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val artwork = rememberButtonArtwork(item.imageData)
    val feedback = state.musicFeedback[item.id]
    Surface(onClick = { open(item.id) }, enabled = connected && !pending, interactionSource = interactions,
        shape = RoundedCornerShape(10.dp),
        color = if (pressed || pending) Color(0xFF1C3022) else DeckStyle.Panel,
        border = BorderStroke(0.8.dp, if (pressed || pending) DeckStyle.Accent.copy(alpha = 0.6f) else Color(0xFF2A352D)),
        modifier = modifier.testTag("music-card:${item.id}").semantics {
            contentDescription = "${item.label}. ${item.source}. Mở trên Windows"
            stateDescription = if (!connected) "Mất kết nối USB" else if (pending) "Đang mở" else feedback?.message ?: "Sẵn sàng"
            collectionItemInfo = CollectionItemInfo(row, 1, column, 1)
        }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val pad = minOf(10.dp, maxHeight * 0.12f)
            val iconSize = minOf(48.dp, maxHeight - pad * 2)
            val fontScale = LocalDensity.current.fontScale
            val titleSize = minOf(15f, (maxHeight.value - pad.value * 2) * 0.36f / fontScale).sp
            Row(Modifier.fillMaxSize().padding(pad), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) {
                    if (artwork.image != null) Image(artwork.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    else Icon(Lucide.Music2, null, Modifier.size(iconSize * 0.65f), tint = DeckStyle.Accent)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(item.label, style = MaterialTheme.typography.bodyMedium, fontSize = titleSize,
                        lineHeight = titleSize * 1.25f, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = DeckStyle.Text.copy(alpha = if (connected) 1f else 0.65f))
                    Text(item.source, style = MaterialTheme.typography.bodySmall, fontSize = titleSize * 0.8f,
                        lineHeight = titleSize, maxLines = 1, overflow = TextOverflow.Ellipsis, color = DeckStyle.SecondaryText)
                }
                if (pending) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 1.5.dp, color = DeckStyle.Accent)
                else Icon(Lucide.ChevronRight, null, Modifier.size(18.dp), tint = DeckStyle.SecondaryText)
            }
        }
    }
}
