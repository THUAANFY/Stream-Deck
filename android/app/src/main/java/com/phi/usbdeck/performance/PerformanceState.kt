package com.phi.usbdeck.performance

import org.json.JSONObject

data class MetricInfo(val status: String = "loading", val reason: String? = null,
    val sampleId: Long = 0, val sampledAtMs: Long = 0)
data class CpuReading(val info: MetricInfo, val usage: Float?)
data class GpuReading(val id: String, val name: String, val info: MetricInfo, val usage: Float?)
data class RamReading(val info: MetricInfo, val usedBytes: Long?, val totalBytes: Long?)
data class DiskReading(val id: String, val info: MetricInfo, val usedBytes: Long?, val totalBytes: Long?)
data class ComputerPerformance(val streamId: String, val sequence: Long, val sampledAtMs: Long,
    val cpu: CpuReading, val gpu: MetricInfo, val gpus: List<GpuReading>,
    val ram: RamReading, val disks: MetricInfo, val drives: List<DiskReading>)

private fun number(raw: Any?): Long {
    require(raw is Number && raw.toDouble().isFinite() && raw.toDouble() >= 0 &&
        raw.toDouble() <= 9007199254740991.0 && raw.toDouble() == raw.toLong().toDouble())
    return raw.toLong()
}
private fun label(raw: Any?, limit: Int): String {
    require(raw is String && raw.isNotBlank() && raw.length <= limit)
    return raw
}
private fun info(raw: JSONObject, sampled: Boolean = true): MetricInfo {
    val status = raw.opt("status")
    val reason = raw.opt("reason")
    require(status in listOf("ready", "loading", "unavailable") &&
        (reason == null || reason == JSONObject.NULL || reason is String && reason.length <= 160))
    return MetricInfo(status as String, reason as? String,
        if (sampled) number(raw.opt("sampleId")) else 0,
        if (sampled) number(raw.opt("sampledAtMs")) else 0)
}
private fun usage(raw: JSONObject, metric: MetricInfo): Float? {
    if (metric.status != "ready") return null
    val value = raw.opt("usage")
    require(value is Number && value.toDouble().isFinite() && value.toDouble() in 0.0..100.0)
    return value.toFloat()
}
private fun bytes(raw: JSONObject, metric: MetricInfo): Pair<Long?, Long?> {
    if (metric.status != "ready") return null to null
    val used = number(raw.opt("usedBytes")); val total = number(raw.opt("totalBytes"))
    require(total > 0 && used <= total)
    return used to total
}

/** Each metric fails independently. Bad GPU data never discards valid CPU/RAM/disk samples. */
fun parsePerformance(message: JSONObject): ComputerPerformance {
    val stream = label(message.opt("streamId"), 80)
    val sequence = number(message.opt("sequence")); val sampledAt = number(message.opt("sampledAtMs"))
    fun unavailable(name: String) = MetricInfo("unavailable", "Không đọc được $name Windows")
    val cpu = try { val raw = message.getJSONObject("cpu"); val metric = info(raw); CpuReading(metric, usage(raw, metric)) }
        catch (_: Exception) { CpuReading(unavailable("CPU"), null) }
    val (gpu, gpus) = try {
        val raw = message.getJSONObject("gpu"); val metric = info(raw)
        val rows = raw.optJSONArray("items")
        require(rows != null || metric.status != "ready")
        require((rows?.length() ?: 0) <= 32)
        val items = (0 until (rows?.length() ?: 0)).map { index ->
            val row = rows!!.getJSONObject(index); val details = info(row, false)
            GpuReading(label(row.opt("id"), 128), label(row.opt("name"), 160), details, usage(row, details))
        }
        require(items.map { it.id }.distinct().size == items.size)
        metric to items
    } catch (_: Exception) { unavailable("GPU") to emptyList() }
    val ram = try {
        val raw = message.getJSONObject("ram"); val metric = info(raw); val values = bytes(raw, metric)
        RamReading(metric, values.first, values.second)
    } catch (_: Exception) { RamReading(unavailable("RAM"), null, null) }
    val (disks, drives) = try {
        val raw = message.getJSONObject("disks"); val metric = info(raw); val rows = raw.optJSONArray("items")
        require(rows != null || metric.status != "ready")
        require((rows?.length() ?: 0) <= 64)
        val items = (0 until (rows?.length() ?: 0)).map { index ->
            val row = rows!!.getJSONObject(index); val details = info(row, false); val values = bytes(row, details)
            DiskReading(label(row.opt("id"), 16), details, values.first, values.second)
        }
        require(items.map { it.id }.distinct().size == items.size)
        metric to items
    } catch (_: Exception) { unavailable("ổ đĩa") to emptyList() }
    return ComputerPerformance(stream, sequence, sampledAt, cpu, gpu, gpus, ram, disks, drives)
}
