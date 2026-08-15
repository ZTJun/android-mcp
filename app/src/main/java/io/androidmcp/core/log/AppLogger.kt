package io.androidmcp.core.log

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedWriter
import java.io.File
import java.io.RandomAccessFile
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

object AppLogger {
    data class Entry(
        val seq: Long,
        val time: Long,
        val level: String,
        val tag: String,
        val message: String,
    )

    private const val MAX_ENTRIES = 2000

    private val lock = Any()
    private val buffer = ArrayDeque<Entry>(MAX_ENTRIES + 1)
    private var snapshot: List<Entry> = emptyList()

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    private val nextSeq = java.util.concurrent.atomic.AtomicLong(0)

    private const val MAX_FILE_LINES = 5000
    private const val KEEP_ON_ROTATE = 2500
    private const val FLUSH_LINES = 50
    private const val FLUSH_INTERVAL_MS = 2000L

    private val fileLock = Any()
    private var writer: BufferedWriter? = null
    private var logFile: File? = null
    private var fileLines = 0
    private var linesSinceFlush = 0
    private var flushTask: ScheduledFuture<*>? = null
    private var rewritePending = false
    private val pendingLines = ArrayDeque<String>()
    private val rewriter = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "app-log-io").apply { isDaemon = true }
    }

    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    fun init(context: Context) {
        synchronized(fileLock) {
            if (logFile != null) return
            try {
                val dir = File(context.filesDir, "logs")
                dir.mkdirs()
                logFile = File(dir, "latest.log")
                // 追加模式打开（latest.log 跨进程/跨重启持久）；行数按现有内容初始化
                writer = java.io.FileWriter(logFile!!, Charsets.UTF_8, true).buffered()
                fileLines = countLines(logFile!!)
                linesSinceFlush = 0
                flushTask?.cancel(false)
                flushTask = null
            } catch (e: Exception) {
                writer = null
                logFile = null
            }
        }
    }

    private fun countLines(file: File): Int {
        var count = 0
        try {
            java.io.RandomAccessFile(file, "r").use { raf ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = raf.read(buf)
                    if (n < 0) break
                    for (i in 0 until n) {
                        if (buf[i] == '\n'.code.toByte()) count++
                    }
                }
            }
        } catch (_: Exception) {
        }
        return count
    }

    fun log(level: String, tag: String, message: String) {
        val entry = Entry(nextSeq.getAndIncrement(), System.currentTimeMillis(), level, tag, message)
        synchronized(lock) {
            buffer.addLast(entry)
            while (buffer.size > MAX_ENTRIES) buffer.removeFirst()
            snapshot = buffer.toList()
            _entries.value = snapshot
        }
        appendToFile(formatLine(entry.time, level, tag, message))
    }

    fun clearForTest() {
        synchronized(lock) {
            buffer.clear()
            snapshot = emptyList()
            _entries.value = emptyList()
        }
        nextSeq.set(0)
        synchronized(fileLock) {
            try {
                closeWriterQuietly()
                logFile?.delete()
                if (logFile != null) {
                    writer = logFile!!.bufferedWriter()
                    fileLines = 0
                }
            } catch (e: Exception) {
                writer = null
            }
            linesSinceFlush = 0
            flushTask?.cancel(false)
            flushTask = null
            pendingLines.clear()
            rewritePending = false
        }
    }

    private fun appendToFile(line: String) {
        synchronized(fileLock) {
            val w = writer ?: return
            try {
                if (rewritePending) {
                    pendingLines.addLast(line)
                    return
                }
                w.write(line)
                w.newLine()
                fileLines++
                linesSinceFlush++
                if (linesSinceFlush >= FLUSH_LINES) {
                    flushNow()
                } else if (flushTask == null) {
                    flushTask = rewriter.schedule(
                        { flushScheduled() },
                        FLUSH_INTERVAL_MS,
                        TimeUnit.MILLISECONDS,
                    )
                }
                if (fileLines >= MAX_FILE_LINES && !rewritePending) {
                    rewritePending = true
                    rewriter.execute { rotateFile() }
                }
            } catch (e: Exception) {
                closeWriterQuietly()
            }
        }
    }

    private fun flushScheduled() {
        synchronized(fileLock) {
            flushTask = null
            try {
                writer?.flush()
                linesSinceFlush = 0
            } catch (e: Exception) {
                closeWriterQuietly()
            }
        }
    }

    private fun flushNow() {
        try {
            writer?.flush()
        } catch (e: Exception) {
            closeWriterQuietly()
        }
        linesSinceFlush = 0
        flushTask?.cancel(false)
        flushTask = null
    }

    private fun rotateFile() {
        synchronized(fileLock) {
            try {
                closeWriterQuietly()
                val file = logFile
                if (file == null) {
                    rewritePending = false
                    return
                }
                val tail = readTailLines(file, KEEP_ON_ROTATE)
                val out = file.bufferedWriter()
                for (line in tail) {
                    out.write(line)
                    out.newLine()
                }
                for (line in pendingLines) {
                    out.write(line)
                    out.newLine()
                }
                out.flush()
                writer = out
                fileLines = tail.size + pendingLines.size
                pendingLines.clear()
                linesSinceFlush = 0
                flushTask?.cancel(false)
                flushTask = null
                rewritePending = false
            } catch (e: Exception) {
                try {
                    writer = logFile?.bufferedWriter()
                    fileLines = 0
                    pendingLines.clear()
                } catch (e2: Exception) {
                    writer = null
                }
                rewritePending = false
            }
        }
    }

    private fun closeWriterQuietly() {
        try {
            writer?.close()
        } catch (_: Exception) {
        }
        writer = null
    }

    fun readTailLines(file: File, n: Int): List<String> {
        if (n <= 0 || !file.isFile) return emptyList()
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val len = raf.length()
                if (len == 0L) return@use emptyList()
                val chunk = ByteArray(16 * 1024)
                val collected = java.io.ByteArrayOutputStream()
                var newlines = 0
                var offset = len
                while (offset > 0 && newlines <= n) {
                    val toRead = minOf(offset, chunk.size.toLong()).toInt()
                    offset -= toRead
                    raf.seek(offset)
                    raf.readFully(chunk, 0, toRead)
                    var cutAt = -1
                    for (i in toRead - 1 downTo 0) {
                        if (chunk[i] == '\n'.code.toByte()) {
                            newlines++
                            if (newlines == n + 1) {
                                cutAt = i
                                break
                            }
                        }
                    }
                    if (cutAt >= 0) {
                        val newer = collected.toByteArray()
                        val keepSize = toRead - cutAt - 1
                        val bytes = ByteArray(keepSize + newer.size)
                        System.arraycopy(chunk, cutAt + 1, bytes, 0, keepSize)
                        System.arraycopy(newer, 0, bytes, keepSize, newer.size)
                        // 首行仅当 keep 段以"行中间"开头时才需丢弃（offset>0 且有内容）
                        return@use decodeTail(bytes, offset > 0 && keepSize > 0, n)
                    }
                    val newer = collected.toByteArray()
                    val bytes = ByteArray(toRead + newer.size)
                    System.arraycopy(chunk, 0, bytes, 0, toRead)
                    System.arraycopy(newer, 0, bytes, toRead, newer.size)
                    collected.reset()
                    collected.write(bytes)
                }
                decodeTail(collected.toByteArray(), false, n)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** 字节级解码尾部窗口：整体按 UTF-8 解码（勿逐字节转 Char，否则中文损坏） */
    private fun decodeTail(bytes: ByteArray, startedMidLine: Boolean, n: Int): List<String> {
        var text = String(bytes, Charsets.UTF_8)
        if (startedMidLine) {
            val nl = text.indexOf('\n')
            text = if (nl >= 0) text.substring(nl + 1) else ""
        }
        val lines = text.split('\n')
        val trimmed = if (lines.isNotEmpty() && lines.last().isEmpty()) lines.dropLast(1) else lines
        return trimmed.takeLast(n)
    }

    internal fun formatLine(timeMillis: Long, level: String, tag: String, message: String): String {
        val time = timeFormat.format(Instant.ofEpochMilli(timeMillis).atZone(ZoneId.systemDefault()))
        val safeMessage = message.replace('\n', ' ').replace('\r', ' ')
        return "$time [$level] $tag: $safeMessage"
    }
}
