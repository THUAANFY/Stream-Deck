package com.phi.usbdeck.controls

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.ButtonFeedback
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.dashboard.AdaptiveText
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle
import kotlinx.coroutines.delay

@Composable
fun QuickControls(state: UsbUiState, run: (String) -> Unit, modifier: Modifier = Modifier,
    headerHeight: Dp = 0.dp, headerSpacing: Dp = 0.dp, header: (@Composable (Modifier) -> Unit)? = null) {
    val buttons = remember(state.buttons) { state.buttons.sortedBy { it.order }.take(MAX_VISIBLE_BUTTONS) }
    BoxWithConstraints(modifier.testTag("quick-page")) {
        val reservedHeader = if (header != null) headerHeight else 0.dp
        val reservedSpacing = if (header != null) headerSpacing else 0.dp
        val gap = if (maxHeight - reservedHeader - reservedSpacing < 260.dp) 6.dp else 10.dp
        val density = LocalDensity.current
        // Share the grid's exact measured width with its header, including on height-limited screens.
        val geometry = with(density) {
            quickGridGeometry(constraints.maxWidth,
                (constraints.maxHeight - reservedHeader.roundToPx() - reservedSpacing.roundToPx() - 4.dp.roundToPx() - 18.dp.roundToPx()).coerceAtLeast(0),
                gap.roundToPx())
        }
        val side = with(density) { geometry.sidePx.toDp() }
        val spacing = with(density) { geometry.gapPx.toDp() }
        val gridWidth = with(density) { geometry.widthPx.toDp() }
        val gridHeight = with(density) { geometry.heightPx.toDp() }
        Column(Modifier.fillMaxSize()) {
            if (header != null) {
                header(Modifier.width(gridWidth).height(reservedHeader).align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(reservedSpacing))
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().testTag("quick-grid-area")) {
                // All 24 slots share one pixel-sized square, even when no buttons are assigned.
                Column(Modifier.size(gridWidth, gridHeight).align(Alignment.TopCenter).testTag("quick-grid")
                    .semantics { collectionInfo = CollectionInfo(QUICK_GRID_ROWS, QUICK_GRID_COLUMNS) },
                    verticalArrangement = Arrangement.spacedBy(spacing)) {
                    repeat(QUICK_GRID_ROWS) { row ->
                        Row(Modifier.fillMaxWidth().height(side), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                            repeat(QUICK_GRID_COLUMNS) { column ->
                                val button = buttons.getOrNull(row * QUICK_GRID_COLUMNS + column)
                                if (button == null) QuickPlaceholder(row, column, side, Modifier.size(side))
                                else key(button.id) {
                                    QuickTile(button, row, column, side,
                                        state.connection == UsbConnectionState.CONNECTED,
                                        button.id in state.pendingButtonIds, state.buttonFeedback[button.id], run,
                                        Modifier.size(side))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            AdaptiveText(state.actionMessage.orEmpty(), Modifier.fillMaxWidth().height(18.dp).testTag("action-feedback")
                .semantics { liveRegion = LiveRegionMode.Polite }, 11.sp, DeckStyle.SecondaryText, maxLines = 2)
        }
    }
}

@Composable
private fun QuickPlaceholder(row: Int, column: Int, side: Dp, modifier: Modifier) {
    val index = row * QUICK_GRID_COLUMNS + column
    Box(modifier.testTag("quick-placeholder:$index").semantics {
        collectionItemInfo = CollectionItemInfo(row, 1, column, 1)
    }.drawWithCache {
        val width = 1.dp.toPx()
        val inset = width / 2
        val radius = (DeckStyle.CellRadius.toPx() - inset).coerceAtLeast(0f)
        val stroke = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
        onDrawBehind {
            drawRoundRect(Color(0xFF35483E), topLeft = Offset(inset, inset),
                size = Size((size.width - width).coerceAtLeast(0f), (size.height - width).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(radius, radius), style = stroke)
        }
    }, contentAlignment = Alignment.Center) {
        Icon(Lucide.Plus, contentDescription = null,
            modifier = Modifier.size((side * 0.27f).coerceIn(16.dp, 20.dp).coerceAtMost(side))
                .testTag("quick-placeholder-icon:$index"),
            tint = Color(0xFF506557))
    }
}

@Composable
private fun QuickTile(button: QuickButton, row: Int, column: Int, side: Dp,
    connected: Boolean, pending: Boolean, feedback: ButtonFeedback?, run: (String) -> Unit, modifier: Modifier) {
    val artwork = rememberButtonArtwork(button.imageData)
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    var pulse by remember(button.id) { mutableStateOf(false) }
    LaunchedEffect(pulse) { if (pulse) { delay(220); pulse = false } }
    val active = pressed || pulse || pending
    val brightness by animateFloatAsState(if (active) 1f else if (connected) 0.78f else 0.32f,
        animationSpec = tween(110), label = "key-brightness")
    val failed = feedback?.ok == false
    val palette = artwork.gradient
    val edge = remember(palette, brightness) {
        Brush.linearGradient(
            0f to lerp(palette.first(), Color.White, 0.12f).copy(alpha = brightness),
            0.35f to palette[palette.size / 2].copy(alpha = brightness * 0.75f),
            0.80f to palette.last().copy(alpha = brightness * 0.38f),
            1f to palette.last().copy(alpha = brightness * 0.62f))
    }
    val faceColors = when {
        active -> artwork.pressedFace
        !connected -> artwork.disconnectedFace
        else -> artwork.face
    }
    val face = remember(faceColors) { Brush.linearGradient(faceColors) }
    val pad = if (side < 70.dp) 4.dp else 6.dp
    val inside = (side - pad * 2).coerceAtLeast(1.dp)
    val fontScale = LocalDensity.current.fontScale
    val labelHeight = minOf((11f * 1.35f * fontScale).dp, inside * 0.30f)
    val font = minOf(11f, labelHeight.value / (1.35f * fontScale)).coerceAtLeast(1f).sp
    val iconGap = minOf(4.dp, inside * 0.10f)
    val nameDrop = minOf(2.dp, inside * 0.05f)
    val iconSize = minOf(side * 0.45f, (inside - labelHeight - iconGap - nameDrop).coerceAtLeast(1.dp))
    // The bounded grid owns the size, including on screens too short for Material's 48 dp minimum.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(onClick = { pulse = true; run(button.id) }, enabled = connected && !pending,
            interactionSource = interactions, shape = RoundedCornerShape(DeckStyle.CellRadius),
            color = DeckStyle.Panel,
            contentColor = DeckStyle.Text, border = BorderStroke(DeckStyle.NeonWidth, edge),
            modifier = modifier.testTag("quick-button:${button.id}").semantics {
                collectionItemInfo = CollectionItemInfo(row, 1, column, 1)
                stateDescription = when {
                    pending -> "Đang chờ kết quả"
                    !connected -> "Mất kết nối USB"
                    feedback != null -> feedback.message
                    else -> "Sẵn sàng"
                }
            }) {
            Box(Modifier.fillMaxSize().background(face), contentAlignment = Alignment.Center) {
              Column(Modifier.fillMaxWidth().padding(horizontal = pad).padding(bottom = nameDrop),
                  horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(iconSize).testTag("quick-icon:${button.id}"), contentAlignment = Alignment.Center) {
                    if (artwork.image != null) Image(artwork.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    else Icon(when (button.actionType) {
                        "link" -> Lucide.Globe
                        "folder", "explorer" -> Lucide.FolderOpen
                        "shortcut" -> Lucide.Keyboard
                        "application" -> Lucide.AppWindow
                        else -> Lucide.LayoutGrid
                    }, null, Modifier.fillMaxSize(), tint = artwork.accent)
                    val badgeSize = minOf(10.dp, iconSize * 0.30f)
                    if (pending) CircularProgressIndicator(Modifier.size(badgeSize).align(Alignment.TopEnd),
                        color = artwork.accent, strokeWidth = 1.dp)
                    else if (failed) Box(Modifier.size(badgeSize).align(Alignment.TopEnd), contentAlignment = Alignment.Center) {
                        AdaptiveText("!", Modifier.fillMaxSize(), 9.sp, DeckStyle.Error, textAlign = TextAlign.Center)
                    }
                    else if (!connected) Icon(Lucide.Usb, null, Modifier.size(badgeSize).align(Alignment.TopEnd),
                        tint = DeckStyle.SecondaryText)
                }
                Spacer(Modifier.height(iconGap))
                Box(Modifier.fillMaxWidth().height(labelHeight).offset(y = nameDrop).testTag("quick-label:${button.id}"), contentAlignment = Alignment.Center) {
                    // Text semantics retain the complete label even when its single visible line is ellipsized.
                    Text(button.label, Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelMedium,
                        fontSize = font, lineHeight = (font.value * 1.35f).sp,
                        textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
              }
            }
        }
    }
}
