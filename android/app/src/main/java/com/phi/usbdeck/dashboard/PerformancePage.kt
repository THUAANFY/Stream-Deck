package com.phi.usbdeck.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import com.phi.usbdeck.performance.MetricInfo
import com.phi.usbdeck.ui.icons.Lucide
import com.phi.usbdeck.ui.theme.DeckStyle
import java.util.Locale

private val VietnameseNumbers = Locale.forLanguageTag("vi-VN")
private fun percent(value: Float?) = value?.let { String.format(VietnameseNumbers, "%.0f%%", it) } ?: "—"
private fun capacity(used: Long?, total: Long?) = if (used == null || total == null) "—" else
    String.format(VietnameseNumbers, "%.1f / %.1f GB", used / 1073741824.0, total / 1073741824.0)

/** Sampling is owned by the client subscription. This page renders immutable snapshots only. */
@Composable
internal fun PerformancePage(state: UsbUiState, modifier: Modifier = Modifier,
    header: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(modifier.testTag("performance-page")) {
        val compact = maxHeight < 300.dp
        val gap = if (compact) 6.dp else 10.dp
        val data = state.performance
        var gpuPage by remember { mutableIntStateOf(0) }
        var diskPage by remember { mutableIntStateOf(0) }
        val gpuPages = ((data?.gpus?.size ?: 0) + 1) / 2
        val diskPages = ((data?.drives?.size ?: 0) + 1) / 2
        val stale = state.connection != UsbConnectionState.CONNECTED || state.performanceStale
        val valueColor = if (stale) DeckStyle.SecondaryText else DeckStyle.Text
        fun status(info: MetricInfo?): String = when {
            state.connection != UsbConnectionState.CONNECTED -> if (data == null) "Mất kết nối" else "Mất kết nối · dữ liệu cũ"
            state.performanceError != null -> "Không khả dụng · ${state.performanceError}"
            state.performanceStale || info == null || info.status == "loading" -> "Đang lấy dữ liệu"
            info.status == "unavailable" -> "Không khả dụng${info.reason?.let { " · $it" } ?: ""}"
            else -> ""
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            header(Modifier.fillMaxWidth().height(if (compact) 30.dp else 38.dp))
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                MetricCard("CPU", Lucide.Cpu, Modifier.weight(1f).fillMaxHeight(), compact) {
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AdaptiveText(percent(data?.cpu?.usage), Modifier.weight(0.35f).fillMaxHeight().testTag("cpu-usage"), 32.sp, valueColor)
                        CpuChart(state.cpuHistory, Modifier.weight(0.65f).fillMaxHeight().alpha(if (stale) 0.4f else 1f))
                    }
                    MetricNote(status(data?.cpu?.info), Modifier.fillMaxWidth().height(if (compact) 15.dp else 18.dp))
                }
                MetricCard("GPU", Lucide.Monitor, Modifier.weight(1f).fillMaxHeight(), compact,
                    accessory = { MetricPagination(gpuPage, gpuPages, "gpu") { gpuPage = it } }) {
                    val rows = data?.gpus.orEmpty()
                    MetricRows(rows.size, gpuPage) { index ->
                        val gpu = rows[index]
                        Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                AdaptiveText(gpu.name, Modifier.fillMaxWidth().weight(1f).testTag("gpu-name:$index"), 13.sp, valueColor)
                                val note = status(gpu.info)
                                if (note.isNotEmpty()) MetricNote(note, Modifier.fillMaxWidth().weight(1f))
                            }
                            AdaptiveText(percent(gpu.usage), Modifier.width(58.dp).fillMaxHeight().testTag("gpu-usage:$index"), 24.sp, valueColor)
                        }
                    }
                    if (rows.isEmpty()) MetricNote(status(data?.gpu).ifEmpty { "Không khả dụng" }, Modifier.fillMaxWidth().weight(1f))
                }
            }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                MetricCard("RAM", Lucide.MemoryStick, Modifier.weight(1f).fillMaxHeight(), compact) {
                    val ram = data?.ram
                    AdaptiveText(capacity(ram?.usedBytes, ram?.totalBytes), Modifier.fillMaxWidth().weight(1f).testTag("ram-capacity"), 27.sp, valueColor)
                    UsageBar(ram?.usedBytes, ram?.totalBytes, stale, Modifier.fillMaxWidth().height(5.dp))
                    MetricNote(status(ram?.info).ifEmpty { "Bộ nhớ vật lý" }, Modifier.fillMaxWidth().height(if (compact) 17.dp else 22.dp))
                }
                MetricCard("Ổ đĩa", Lucide.HardDrive, Modifier.weight(1f).fillMaxHeight(), compact,
                    accessory = { MetricPagination(diskPage, diskPages, "disk") { diskPage = it } }) {
                    val rows = data?.drives.orEmpty()
                    MetricRows(rows.size, diskPage) { index ->
                        val disk = rows[index]
                        Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center) {
                            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                AdaptiveText(disk.id, Modifier.width(32.dp).fillMaxHeight(), 14.sp, valueColor)
                                AdaptiveText(capacity(disk.usedBytes, disk.totalBytes), Modifier.weight(1f).fillMaxHeight().testTag("disk-capacity:$index"), 18.sp, valueColor)
                            }
                            if (disk.info.status == "ready") UsageBar(disk.usedBytes, disk.totalBytes, stale, Modifier.fillMaxWidth().height(3.dp))
                            else MetricNote(status(disk.info), Modifier.fillMaxWidth().height(14.dp))
                        }
                    }
                    if (rows.isEmpty()) MetricNote(status(data?.disks).ifEmpty { "Không khả dụng" }, Modifier.fillMaxWidth().weight(1f))
                    if (rows.isNotEmpty() && stale) MetricNote(status(data?.disks), Modifier.fillMaxWidth().height(14.dp))
                }
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, icon: ImageVector, modifier: Modifier, compact: Boolean,
    accessory: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Surface(modifier.testTag("metric-card:$title"), shape = shape, color = NeuStyle.Face,
        border = BorderStroke(0.75.dp, Brush.linearGradient(NeuStyle.Edge)), shadowElevation = 2.dp) {
        Column(Modifier.fillMaxSize().padding(if (compact) 7.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth().height(if (compact) 19.dp else 24.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, null, Modifier.size(16.dp), tint = DeckStyle.Accent)
                AdaptiveText(title, Modifier.weight(1f).fillMaxHeight(), 17.sp, style = MaterialTheme.typography.titleMedium)
                accessory()
            }
            content()
        }
    }
}

/** Two rows per group keep all adapter/drive names accessible without nested scrolling. */
@Composable
private fun ColumnScope.MetricRows(count: Int, page: Int, row: @Composable ColumnScope.(Int) -> Unit) {
    if (count == 0) return
    val pages = (count + 1) / 2
    val shownPage = page.coerceIn(0, pages - 1)
    for (index in shownPage * 2 until minOf(shownPage * 2 + 2, count)) row(index)
}

@Composable
private fun MetricPagination(page: Int, pages: Int, tag: String, change: (Int) -> Unit) {
    val shownPage = page.coerceIn(0, (pages - 1).coerceAtLeast(0))
    if (pages > 1) Row(Modifier.fillMaxHeight(), horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { change(shownPage - 1) }, enabled = shownPage > 0,
            modifier = Modifier.width(32.dp).fillMaxHeight().testTag("$tag-previous")) {
            Icon(Lucide.ChevronLeft, "Nhóm $tag trước", Modifier.size(16.dp))
        }
        AdaptiveText("${shownPage + 1}/$pages", Modifier.width(36.dp).fillMaxHeight(), 11.sp)
        IconButton(onClick = { change(shownPage + 1) }, enabled = shownPage + 1 < pages,
            modifier = Modifier.width(32.dp).fillMaxHeight().testTag("$tag-next")) {
            Icon(Lucide.ChevronRight, "Nhóm $tag sau", Modifier.size(16.dp))
        }
    }
}

@Composable
private fun MetricNote(text: String, modifier: Modifier) {
    AdaptiveText(text, modifier, 11.sp, DeckStyle.SecondaryText)
}

@Composable
private fun UsageBar(used: Long?, total: Long?, stale: Boolean, modifier: Modifier) {
    Box(modifier.background(NeuStyle.Well, RoundedCornerShape(3.dp))) {
        if (used != null && total != null && total > 0) Box(Modifier.fillMaxHeight()
            .fillMaxWidth((used.toDouble() / total).toFloat().coerceIn(0f, 1f))
            .alpha(if (stale) 0.35f else 1f).background(Brush.horizontalGradient(DeckStyle.MainGradient), RoundedCornerShape(3.dp)))
    }
}

@Composable
private fun CpuChart(samples: List<Float>, modifier: Modifier) {
    Canvas(modifier.testTag("cpu-chart").semantics { contentDescription = "Biểu đồ CPU: ${samples.size} mẫu gần nhất" }) {
        val bottom = size.height - 1.dp.toPx()
        val top = 1.dp.toPx()
        for (fraction in listOf(0f, 0.5f, 1f)) {
            val y = top + (bottom - top) * fraction
            drawLine(DeckStyle.SecondaryText.copy(alpha = 0.12f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        if (samples.isEmpty()) return@Canvas
        val points = samples.takeLast(30).mapIndexed { index, sample ->
            Offset(size.width * (30 - minOf(30, samples.size) + index) / 29f, bottom - (bottom - top) * sample.coerceIn(0f, 100f) / 100f)
        }
        if (points.size == 1) drawCircle(DeckStyle.Accent, 2.dp.toPx(), points[0])
        else drawPath(Path().apply { moveTo(points[0].x, points[0].y); points.drop(1).forEach { lineTo(it.x, it.y) } },
            Brush.horizontalGradient(DeckStyle.MainGradient), style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
    }
}
