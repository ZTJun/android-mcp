package io.androidmcp.core.router

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class Operation(val supportedChannels: Set<Channel>) {
    SNAPSHOT(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    TAP(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    SWIPE(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    LONG_PRESS(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    DOUBLE_TAP(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    TYPE_TEXT(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    PRESS_KEY(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    SCREENSHOT(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    LIST_APPS(setOf(Channel.SHIZUKU)),
    OPEN_APP(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    GLOBAL_ACTION(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    DISMISS_KEYBOARD(setOf(Channel.SHIZUKU)),
    CLOSE_APP(setOf(Channel.SHIZUKU)),
    FILE(setOf(Channel.SHIZUKU)),
    PINCH(setOf(Channel.SHIZUKU)),
    NET_CONNECTIONS(setOf(Channel.SHIZUKU)),
    NOTIFICATIONS(setOf(Channel.SHIZUKU));

    companion object {
        fun fromName(name: String?): Operation? = entries.firstOrNull { it.name == name }
    }
}

enum class Channel {
    ACCESSIBILITY, SHIZUKU;

    companion object {
        fun fromName(name: String?): Channel? = entries.firstOrNull { it.name == name }
    }
}

@Serializable
private data class MatrixDto(val entries: List<OpEntryDto>)

@Serializable
private data class OpEntryDto(val op: String, val channels: List<String>)

@Serializable
private data class BenchmarkDto(val entries: List<BmEntryDto>)

@Serializable
private data class BmEntryDto(val op: String, val channel: String, val ms: Long)

private val codecJson = Json { ignoreUnknownKeys = true }

fun Map<Operation, Set<Channel>>.toCodec(): String {
    val dto = MatrixDto(entries.map { (op, channels) ->
        OpEntryDto(op.name, channels.map { it.name }.sorted())
    })
    return codecJson.encodeToString(MatrixDto.serializer(), dto)
}

fun String.toMatrix(): Map<Operation, Set<Channel>> {
    if (isBlank()) return emptyMap()
    val dto = codecJson.decodeFromString(MatrixDto.serializer(), this)
    return dto.entries.associate { entry ->
        Operation.fromName(entry.op) to entry.channels.mapNotNull { Channel.fromName(it) }.toSet()
    }.filterKeys { it != null }
        .mapKeys { it.key!! }
}

@JvmName("toBenchmarkCodec")
fun Map<Operation, Map<Channel, Long>>.toCodec(): String {
    val dto = BenchmarkDto(flatMap { (op, byChannel) ->
        byChannel.entries.map { (ch, ms) -> BmEntryDto(op.name, ch.name, ms) }
    })
    return codecJson.encodeToString(BenchmarkDto.serializer(), dto)
}

fun String.toBenchmark(): Map<Operation, Map<Channel, Long>> {
    if (isBlank()) return emptyMap()
    val dto = codecJson.decodeFromString(BenchmarkDto.serializer(), this)
    return dto.entries
        .mapNotNull { e ->
            val op = Operation.fromName(e.op) ?: return@mapNotNull null
            val ch = Channel.fromName(e.channel) ?: return@mapNotNull null
            op to (ch to e.ms)
        }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, pairs) -> pairs.toMap() }
}
