package com.phi.usbdeck.controls

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MarqueeAnimationMode
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.dashboard.AdaptiveText
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.delay

/** A finite shelf sized from the pager's actual viewport; no nested scrolling. */
@Composable
fun MusicShelf(state: UsbUiState, open: (String) -> Unit, modifier: Modifier = Modifier,
    titlesActive: Boolean = true,
    header: (@Composable (Modifier, @Composable () -> Unit) -> Unit)? = null) {
    val items = remember(state.music) { state.music.sortedBy { it.order } }
    var requestedPage by rememberSaveable { mutableIntStateOf(0) }
    val density = LocalDensity.current
    BoxWithConstraints(modifier.testTag("music-page")) {
        val compact = maxHeight < 260.dp
        val gap = if (compact) 8.dp else 12.dp
        val headerHeight = minOf(36.dp, maxHeight * 0.18f)
        val footerHeight = minOf(18.dp, maxHeight * 0.09f)
        val shelfHeight = (maxHeight - headerHeight - footerHeight - gap * 2).coerceAtLeast(1.dp)
        val columns = floor((maxWidth.value + gap.value) /
            (108f * density.fontScale.coerceIn(1f, 1.15f) + gap.value)).toInt().coerceIn(4, 6)
        val coverGap = 5.dp
        val nominalTitle = if (compact) 12f else 14f
        val titleSize = minOf(nominalTitle,
            ((shelfHeight.value - 38f - coverGap.value) / (2.5f * density.fontScale)).coerceAtLeast(1f)).sp
        val titleHeight = with(density) { (titleSize * 2.5f).toDp() }
        val rows = floor((shelfHeight.value + gap.value) /
            (38f + coverGap.value + titleHeight.value + gap.value)).toInt().coerceIn(1, 2)
        val rowBudget = (shelfHeight - gap * (rows - 1)) / rows
        val discSize = with(density) {
            minOf(if (compact) 42.dp else 46.dp, rowBudget - titleHeight - coverGap)
                .toPx().toInt().coerceAtLeast(1).toDp()
        }
        val cellWidth = with(density) {
            minOf(120.dp.roundToPx(),
                (constraints.maxWidth - gap.roundToPx() * (columns - 1)) / columns)
                .coerceAtLeast(1).toDp()
        }
        val cardHeight = discSize + coverGap + titleHeight
        val capacity = columns * rows
        val pages = ceil(items.size.toFloat() / capacity).toInt().coerceAtLeast(1)
        val page = requestedPage.coerceIn(0, pages - 1)
        LaunchedEffect(page) { requestedPage = page }
        val pagination: @Composable () -> Unit = {
            if (pages > 1) MusicPagination(page, pages, { requestedPage = page - 1 }, { requestedPage = page + 1 })
        }
        Column(Modifier.fillMaxSize()) {
            if (header != null) {
                header(Modifier.fillMaxWidth().height(headerHeight), pagination)
            } else Row(Modifier.fillMaxWidth().height(headerHeight).testTag("music-heading"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdaptiveText("Nhạc", Modifier.width(64.dp).fillMaxHeight(), 20.sp,
                    style = MaterialTheme.typography.titleMedium)
                pagination()
            }
            Spacer(Modifier.height(gap))
            Box(Modifier.fillMaxWidth().height(shelfHeight).testTag("music-shelf")) {
                if (items.isEmpty()) Box(Modifier.fillMaxSize().testTag("music-empty"), contentAlignment = Alignment.Center) {
                    AdaptiveText("Thêm liên kết nhạc đầu tiên trên Windows", Modifier.fillMaxWidth().height(36.dp),
                        16.sp, DeckStyle.SecondaryText, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                } else Column(Modifier.fillMaxWidth().semantics { collectionInfo = CollectionInfo(rows, columns) },
                    verticalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(rows) { row ->
                        Row(Modifier.fillMaxWidth().height(cardHeight), horizontalArrangement = Arrangement.spacedBy(gap)) {
                            repeat(columns) { column ->
                                val item = items.getOrNull(page * capacity + row * columns + column)
                                if (item == null) Spacer(Modifier.width(cellWidth).height(cardHeight))
                                else key(item.id) {
                                    MusicCard(item, state, open, Modifier.width(cellWidth).height(cardHeight), row, column,
                                        discSize, coverGap, titleHeight, titleSize, titlesActive)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(gap))
            AdaptiveText(state.musicMessage ?: if (state.connection != UsbConnectionState.CONNECTED)
                "Kết nối USB để mở nhạc trên Windows" else "Chạm đĩa để mở liên kết trên Windows",
                Modifier.fillMaxWidth().height(footerHeight).testTag("music-feedback"), 11.sp, DeckStyle.SecondaryText)
        }
    }
}

@Composable
private fun MusicPagination(page: Int, pages: Int, previous: () -> Unit, next: () -> Unit) {
    Row(Modifier.heightIn(max = 32.dp).fillMaxHeight().testTag("music-pagination"),
        verticalAlignment = Alignment.CenterVertically) {
        Surface(onClick = previous, enabled = page > 0, shape = RoundedCornerShape(6.dp), color = DeckStyle.Panel,
            modifier = Modifier.width(36.dp).fillMaxHeight().testTag("music-previous")
                .semantics { contentDescription = "Nhóm nhạc trước" }) {
            Box(contentAlignment = Alignment.Center) { Icon(Lucide.ChevronLeft, null, Modifier.size(17.dp),
                tint = DeckStyle.Text.copy(alpha = if (page > 0) 1f else 0.3f)) }
        }
        AdaptiveText("${page + 1} / $pages", Modifier.width(54.dp).fillMaxHeight(), 12.sp,
            DeckStyle.SecondaryText, textAlign = TextAlign.Center)
        Surface(onClick = next, enabled = page + 1 < pages, shape = RoundedCornerShape(6.dp), color = DeckStyle.Panel,
            modifier = Modifier.width(36.dp).fillMaxHeight().testTag("music-next")
                .semantics { contentDescription = "Nhóm nhạc sau" }) {
            Box(contentAlignment = Alignment.Center) { Icon(Lucide.ChevronRight, null, Modifier.size(17.dp),
                tint = DeckStyle.Text.copy(alpha = if (page + 1 < pages) 1f else 0.3f)) }
        }
    }
}

@Composable
private fun MusicCard(item: MusicShortcut, state: UsbUiState, open: (String) -> Unit,
    modifier: Modifier, row: Int, column: Int, discSize: Dp, coverGap: Dp, titleHeight: Dp, titleSize: TextUnit,
    titlesActive: Boolean) {
    val pending = item.id in state.pendingMusicIds
    val connected = state.connection == UsbConnectionState.CONNECTED
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    var flash by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(flash) { if (flash) { delay(220); flash = false } }
    val highlight by animateFloatAsState(if (connected && (pressed || flash)) 1f else 0f,
        tween(120), label = "music-open-feedback")
    val artwork = rememberButtonArtwork(item.imageData)
    val feedback = state.musicFeedback[item.id]
    Column(modifier.testTag("music-card:${item.id}").graphicsLayer { alpha = if (connected) 1f else 0.55f }
        .clickable(enabled = connected && !pending, interactionSource = interactions, indication = null,
            role = Role.Button, onClickLabel = "Mở liên kết trên Windows") { flash = true; open(item.id) }
        .semantics {
            contentDescription = listOf(item.label, item.source.takeIf { it.isNotBlank() }, "Mở trên Windows")
                .filterNotNull().joinToString(". ")
            stateDescription = if (!connected) "Mất kết nối USB" else if (pending) "Đang mở" else feedback?.message ?: "Sẵn sàng"
            collectionItemInfo = CollectionItemInfo(row, 1, column, 1)
        }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(discSize).testTag("music-cover:${item.id}"), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = (size.minDimension / 2 - 1.dp.toPx()).coerceAtLeast(0.5f)
                drawCircle(DeckStyle.Panel, radius)
                drawCircle(DeckStyle.Border.copy(alpha = 0.65f), radius, style = Stroke(0.7.dp.toPx()))
                for (fraction in listOf(0.88f, 0.77f, 0.67f)) {
                    drawCircle(DeckStyle.SecondaryText.copy(alpha = 0.12f), radius * fraction,
                        style = Stroke(0.55.dp.toPx()))
                }
                drawArc(Brush.linearGradient(DeckStyle.MainGradient, start = Offset(0f, size.height),
                    end = Offset(size.width, 0f)), startAngle = 215f, sweepAngle = 100f, useCenter = false,
                    topLeft = center - Offset(radius, radius), size = Size(radius * 2, radius * 2),
                    alpha = 0.30f + highlight * 0.65f, style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round))
            }
            if (artwork.image != null) Image(artwork.image, null, Modifier.size(discSize * 0.44f).testTag("music-image:${item.id}"),
                contentScale = ContentScale.Fit)
            else Icon(Lucide.Music2, null, Modifier.size(discSize * 0.34f).testTag("music-fallback:${item.id}"), tint = DeckStyle.Accent)
        }
        Spacer(Modifier.height(coverGap))
        MusicTitle(item.label, titlesActive,
            Modifier.fillMaxWidth().height(titleHeight).testTag("music-title:${item.id}"), titleSize)
    }
}

/** The viewport keeps the existing slot size. Only drawing moves; the parent owns taps. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MusicTitle(label: String, active: Boolean, modifier: Modifier = Modifier, fontSize: TextUnit = 14.sp) {
    val spacing = remember { MarqueeSpacing(28.dp) }
    Box(modifier.clipToBounds(), contentAlignment = Alignment.TopCenter) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(label, Modifier.basicMarquee(
                iterations = if (active) Int.MAX_VALUE else 0,
                animationMode = MarqueeAnimationMode.Immediately,
                initialDelayMillis = 900,
                repeatDelayMillis = 1100,
                spacing = spacing,
                velocity = 28.dp
            ), style = MaterialTheme.typography.bodyMedium, fontSize = fontSize,
                lineHeight = fontSize * 1.25f, softWrap = false, maxLines = 1,
                overflow = TextOverflow.Clip, color = DeckStyle.Text)
        }
    }
}
