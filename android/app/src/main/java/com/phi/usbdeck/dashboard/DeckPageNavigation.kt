package com.phi.usbdeck.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Both the moving face and the tabs read the existing pager; no separate selection animation. */
@Composable
internal fun DeckPageNavigation(pager: PagerState, enabled: Boolean, compact: Boolean, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val labels = listOf("Tổng quan", "Điều khiển nhanh", "Nhạc", "Hiệu năng").take(pager.pageCount)
    val position = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, labels.lastIndex.toFloat())
    val shape = RoundedCornerShape(8.dp)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val fontSize = if (compact) 11.sp else 12.sp
    val textStyle = MaterialTheme.typography.labelMedium.copy(fontSize = fontSize)
    BoxWithConstraints(modifier.testTag("page-indicators"), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.width(minOf(if (labels.size > 3) 640.dp else 520.dp, maxWidth)).fillMaxHeight()
            .shadow(2.dp, shape, clip = false)
            .background(NeuStyle.Face, shape)
            .border(0.75.dp, Brush.linearGradient(NeuStyle.Edge), shape)
            .clip(shape).selectableGroup().testTag("page-navigation")) {
            val segmentWidth = maxWidth / labels.size
            Box(Modifier.offset { IntOffset(with(density) { (segmentWidth * position).roundToPx() }, 0) }
                .width(segmentWidth).fillMaxHeight().padding(2.dp).testTag("page-selection")
                .background(DeckStyle.AccentDeep.copy(alpha = 0.13f), RoundedCornerShape(6.dp))) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp)
                    .height(1.5.dp).background(Brush.horizontalGradient(DeckStyle.MainGradient), RoundedCornerShape(1.dp)))
            }
            Row(Modifier.fillMaxSize()) {
                labels.forEachIndexed { page, label ->
                    val interactions = remember { MutableInteractionSource() }
                    val pressed by interactions.collectIsPressedAsState()
                    val emphasis = (1f - abs(position - page)).coerceIn(0f, 1f)
                    val labelWidth = remember(label, textStyle, density) {
                        with(density) { measurer.measure(AnnotatedString(label), textStyle).size.width.toDp() }
                    }
                    Row(Modifier.weight(1f).fillMaxHeight()
                        .background(if (pressed) DeckStyle.Accent.copy(alpha = 0.07f) else Color.Transparent)
                        .selectable(pager.currentPage == page, enabled = enabled, role = Role.Tab,
                            interactionSource = interactions, indication = null,
                            onClick = { scope.launch { pager.animateScrollToPage(page) } })
                        .semantics { this[SemanticsProperties.ContentDescription] = listOf(label, "Trang ${page + 1}") }
                        .testTag("page-tab:$page").padding(horizontal = 8.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(when (page) { 0 -> Lucide.Clock; 1 -> Lucide.LayoutGrid; 2 -> Lucide.Music2; else -> Lucide.Activity }, null, Modifier.size(14.dp),
                            tint = lerp(DeckStyle.SecondaryText, DeckStyle.Accent, emphasis))
                        Spacer(Modifier.width(5.dp))
                        AdaptiveText(label, Modifier.width(minOf(labelWidth, (segmentWidth - 35.dp).coerceAtLeast(1.dp))).fillMaxHeight(),
                            maxFontSize = fontSize, style = textStyle,
                            color = lerp(DeckStyle.SecondaryText, DeckStyle.Text, emphasis))
                    }
                }
            }
        }
    }
}
