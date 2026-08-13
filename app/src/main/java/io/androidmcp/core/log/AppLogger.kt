package io.androidmcp.core.log

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object AppLogger {
    data class Entry(
        val seq: Long,
        val time: Long,
        val level: String,
        val tag: String,
        val message: String,
    )

    private const val MAX_ENTRIES = 2000

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    private val nextSeq = java.util.concurrent.atomic.AtomicLong(0)

    fun log(level: String, tag: String, message: String) {
        val entry = Entry(nextSeq.getAndIncrement(), System.currentTimeMillis(), level, tag, message)
        _entries.update { (it + entry).takeLast(MAX_ENTRIES) }
    }

    fun clearForTest() {
        _entries.value = emptyList()
        nextSeq.set(0)
    }
}
