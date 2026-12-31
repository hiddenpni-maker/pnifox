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

    private fun redactSensitive(raw: String): String {
        var out = raw
        for ((pattern, replacement) in REDACT_RULES) {
            out = pattern.replace(out, replacement)
        }
        return out
    }

    fun append(tag: String, level: LogLevel, message: String) {
        val safeMessage = redactSensitive(message)
        synchronized(lock) {
            val item = LogEntry(
                timestamp = timeFmt.format(Date()),
                tag = tag,
                level = level,
                message = safeMessage,
            )
            if (entries.size >= MAX_ENTRIES) {
                entries.removeFirst()
            }
            entries.addLast(item)
        }
        if (flushScheduled.compareAndSet(false, true)) {
            emitScope.launch {
                delay(200L)
                synchronized(lock) {
                    flushScheduled.set(false)
                    _logsFlow.value = entries.toList()
                }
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
        val REDACT_RULES: List<Pair<Regex, String>> = listOf(
            Regex("""(?i)\b(private_key|preshared_key|wg_private_key|access_token|license_key|auth_key|secret_key|password|passphrase)\s*[:=]\s*["']?([^\s"',;]+)["']?""") to "$1=[REDACTED]",
            Regex("""(?i)(--?(?:auth-key|token|password|passphrase|secret|private-key|license-key))(\s+|=)([^\s"']+)""") to "$1$2[REDACTED]",
            Regex("""(?i)\b(Authorization:\s*Bearer)\s+([^\s]+)""") to "$1 [REDACTED]",
        )
    }
}
