package ir.pnifox.core.vpn

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

typealias LogLevel = ir.pnifox.core.model.LogLevel
typealias LogEntry = ir.pnifox.core.model.LogEntry

@Singleton
class LogRingBuffer @Inject constructor() {
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val lock = Any()
    private val entries = ArrayDeque<LogEntry>(MAX_ENTRIES)
    private val _logsFlow = MutableStateFlow<List<LogEntry>>(emptyList())
    val logsFlow: StateFlow<List<LogEntry>> = _logsFlow.asStateFlow()
    private val emitScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val flushScheduled = AtomicBoolean(false)

    fun append(tag: String, level: LogLevel, message: String) {
        synchronized(lock) {
            val item = LogEntry(
                timestamp = timeFmt.format(Date()),
                tag = tag,
                level = level,
                message = message,
            )
            if (entries.size >= MAX_ENTRIES) {
                entries.removeFirst()
            }
            entries.addLast(item)
        }
        if (flushScheduled.compareAndSet(false, true)) {
            emitScope.launch {
                delay(200L)
                val snapshot = synchronized(lock) {
                    flushScheduled.set(false)
                    entries.toList()
                }
                _logsFlow.value = snapshot
            }
        }
    }

    fun exportPlainText(): String = synchronized(lock) {
        entries.joinToString("\n") { "[${it.timestamp}] ${it.level.name}/${it.tag}: ${it.message}" }
    }

    fun exportRecentLines(limit: Int = 45): List<String> = synchronized(lock) {
        val takeCount = limit.coerceAtLeast(1)
        val list = entries.toList()
        val slice = if (list.size > takeCount) list.subList(list.size - takeCount, list.size) else list
        slice.map { "[${it.timestamp}] ${it.level.name}/${it.tag}: ${it.message}" }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            _logsFlow.value = emptyList()
        }
    }

    private companion object {
        const val MAX_ENTRIES = 400
    }
}
