package ir.pnifox.desktop.storage

import ir.pnifox.core.model.AetherNoizeProfile
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.GamingSettings
import ir.pnifox.core.model.MhrSettings
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ScenarioGoalId
import ir.pnifox.core.model.SubscriptionGroup
import ir.pnifox.core.model.WarpKey
import ir.pnifox.desktop.model.DesktopPersistedState
import ir.pnifox.desktop.model.WindowsTunnelMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class WindowsStore(
    val dataDir: File = defaultDataDir(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val lock = Any()
    private val stateFile = File(dataDir, "pnifox-state.json")
    private val backupFile = File(dataDir, "pnifox-state.json.bak")

    private val _stateFlow = MutableStateFlow(loadInitial())
    val stateFlow: StateFlow<DesktopPersistedState> = _stateFlow.asStateFlow()

    val aetherDir: File get() = File(dataDir, "aether").apply { mkdirs() }
    val mhrDir: File get() = File(dataDir, "mhr").apply { mkdirs() }
    val geoDir: File get() = File(dataDir, "geo").apply { mkdirs() }
    val runtimeDir: File get() = File(dataDir, "runtime").apply { mkdirs() }

    private fun loadInitial(): DesktopPersistedState {
        dataDir.mkdirs()
        if (!stateFile.exists() && !backupFile.exists()) {
            return DesktopPersistedState(echDefaultOffMigrated = true, h3FirewallDefaultMigrated = true)
        }
        val primary = if (stateFile.exists()) {
            runCatching {
                json.decodeFromString<DesktopPersistedState>(stateFile.readText(Charsets.UTF_8))
            }.getOrNull()
        } else {
            null
        }
        val loaded = primary ?: run {
            if (stateFile.exists()) {
                runCatching {
                    val corruptFile = File(dataDir, "pnifox-state.json.corrupt")
                    stateFile.copyTo(corruptFile, overwrite = true)
                }
            }
            if (backupFile.exists()) {
                runCatching {
                    json.decodeFromString<DesktopPersistedState>(backupFile.readText(Charsets.UTF_8))
                }.getOrNull()
            } else {
                null
            }
        } ?: return DesktopPersistedState(echDefaultOffMigrated = true, h3FirewallDefaultMigrated = true)
        var migrated = loaded
        var changed = false
        if (!migrated.echDefaultOffMigrated) {
            migrated = migrated.copy(
                echDefaultOffMigrated = true,
                aetherSettings = migrated.aetherSettings.copy(
                    echEnabled = false,
                    smartEchBootstrap = false,
                    warpApiUseEch = false,
                    echBase64Override = "",
                ),
            )
            changed = true
        }
        if (!migrated.h3FirewallDefaultMigrated) {
            // Non-forced policy: preserve existing users' explicit transport (e.g. HTTP/2) and noize choices;
            // adaptive fallback picks the best reachable path automatically on Iran networks.
            migrated = migrated.copy(h3FirewallDefaultMigrated = true)
            changed = true
        }
        if (changed) {
            writeStateAtomically(migrated)
        }
        return migrated
    }

    private fun writeStateAtomically(state: DesktopPersistedState) {
        runCatching {
            dataDir.mkdirs()
            val tmpFile = File(dataDir, "pnifox-state.json.tmp")
            val payloadBytes = json.encodeToString(state).toByteArray(Charsets.UTF_8)
            java.io.FileOutputStream(tmpFile).use { fos ->
                fos.write(payloadBytes)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (stateFile.exists() && stateFile.length() > 2L) {
                runCatching {
                    Files.copy(
                        stateFile.toPath(),
                        backupFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                }
            }
            try {
                Files.move(
                    tmpFile.toPath(),
                    stateFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Throwable) {
                Files.move(
                    tmpFile.toPath(),
                    stateFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
            ir.pnifox.desktop.core.WindowsSecurityHelper.restoreLinuxOwnerIfRoot(dataDir, stateFile, backupFile)
        }.onFailure { err ->
            System.err.println("[WindowsStore] Failed to persist desktop state to ${stateFile.absolutePath}: ${err.message}")
        }
    }

    private val writeDirty = java.util.concurrent.atomic.AtomicBoolean(false)
    private val scheduledWrite = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun scheduleAsyncWrite() {
        writeDirty.set(true)
        if (scheduledWrite.compareAndSet(false, true)) {
            DesktopWriteScheduler.executor.schedule(
                {
                    scheduledWrite.set(false)
                    synchronized(lock) {
                        if (writeDirty.getAndSet(false)) {
                            writeStateAtomically(_stateFlow.value)
                        }
                    }
                },
                350L,
                java.util.concurrent.TimeUnit.MILLISECONDS,
            )
        }
    }

    fun update(transform: (DesktopPersistedState) -> DesktopPersistedState): DesktopPersistedState {
        synchronized(lock) {
            val updated = transform(_stateFlow.value)
            _stateFlow.value = updated
            scheduleAsyncWrite()
            return updated
        }
    }

    fun updateAppSettings(transform: (AppSettings) -> AppSettings) = update {
        it.copy(appSettings = transform(it.appSettings))
    }

    fun updateAetherSettings(transform: (AetherSettings) -> AetherSettings) = update {
        it.copy(aetherSettings = transform(it.aetherSettings))
    }

    fun updateDnsSettings(transform: (DnsTunnelSettings) -> DnsTunnelSettings) = update {
        it.copy(dnsSettings = transform(it.dnsSettings))
    }

    fun updateMhrSettings(transform: (MhrSettings) -> MhrSettings) = update {
        it.copy(mhrSettings = transform(it.mhrSettings))
    }

    fun setWindowsTunnelMode(mode: WindowsTunnelMode) = update {
        it.copy(windowsTunnelMode = mode)
    }

    fun updateGamingSettings(transform: (GamingSettings) -> GamingSettings) = update {
        it.copy(gamingSettings = transform(it.gamingSettings))
    }

    fun setSelectedScenario(scenarioId: ScenarioGoalId?) = update {
        it.copy(selectedScenarioId = scenarioId)
    }

    fun updateBanditState(nextJson: String) = update {
        it.copy(banditStateJson = nextJson)
    }

    fun setTunPromptDismissed(dismissed: Boolean) = update {
        it.copy(tunPromptDismissed = dismissed)
    }

    fun saveProfiles(newProfiles: List<ProxyProfile>) = update { cur ->
        val map = cur.profiles.associateBy { it.id }.toMutableMap()
        newProfiles.forEach { map[it.id] = it }
        val sorted = map.values.sortedWith(
            compareByDescending<ProxyProfile> { it.isPinned }.thenByDescending { it.updatedAtEpochMs },
        )
        cur.copy(profiles = sorted)
    }

    fun deleteProfile(id: String) = update { cur ->
        val nextApp = if (cur.appSettings.activeProfileId == id) {
            cur.appSettings.copy(activeProfileId = null)
        } else {
            cur.appSettings
        }
        cur.copy(profiles = cur.profiles.filterNot { it.id == id }, appSettings = nextApp)
    }

    fun saveSubscription(sub: SubscriptionGroup) = update { cur ->
        val next = cur.subscriptions.filterNot { it.id == sub.id } + sub
        cur.copy(subscriptions = next)
    }

    fun deleteGroupProfiles(groupId: String) = update { cur ->
        cur.copy(profiles = cur.profiles.filterNot { it.groupId == groupId })
    }

    fun deleteSubscription(id: String) = update { cur ->
        val remaining = cur.profiles.filterNot { it.groupId == id }
        val activeStillExists = cur.appSettings.activeProfileId == null ||
            remaining.any { it.id == cur.appSettings.activeProfileId }
        cur.copy(
            subscriptions = cur.subscriptions.filterNot { it.id == id },
            profiles = remaining,
            appSettings = if (activeStillExists) cur.appSettings else cur.appSettings.copy(activeProfileId = null),
        )
    }

    fun saveWarpKey(key: WarpKey) = update { cur ->
        val next = cur.warpKeys.filterNot { it.protocolTag == key.protocolTag && it.id == key.id } + key
        cur.copy(warpKeys = next)
    }

    private var pendingTrafficBytes = 0L
    private var lastTrafficFlushMs = System.currentTimeMillis()

    fun recordTrafficDelta(rxDelta: Long, txDelta: Long, flushNow: Boolean = false) {
        if (rxDelta <= 0L && txDelta <= 0L && !flushNow) return
        synchronized(lock) {
            val cur = _stateFlow.value
            val updated = cur.copy(
                totalRxBytes = cur.totalRxBytes + rxDelta.coerceAtLeast(0L),
                totalTxBytes = cur.totalTxBytes + txDelta.coerceAtLeast(0L),
            )
            _stateFlow.value = updated
            pendingTrafficBytes += (rxDelta.coerceAtLeast(0L) + txDelta.coerceAtLeast(0L))
            val now = System.currentTimeMillis()
            val shouldFlush = flushNow ||
                pendingTrafficBytes >= 5L * 1024L * 1024L ||
                (pendingTrafficBytes > 0L && (now - lastTrafficFlushMs) >= 60_000L)
            if (shouldFlush) {
                pendingTrafficBytes = 0L
                lastTrafficFlushMs = now
                writeStateAtomically(updated)
            }
        }
    }

    fun flushState() {
        synchronized(lock) {
            pendingTrafficBytes = 0L
            writeDirty.set(false)
            lastTrafficFlushMs = System.currentTimeMillis()
            writeStateAtomically(_stateFlow.value)
        }
    }

    fun resetDefaults() = update { cur ->
        DesktopPersistedState(
            echDefaultOffMigrated = true,
            h3FirewallDefaultMigrated = true,
            profiles = cur.profiles,
            subscriptions = cur.subscriptions,
            warpKeys = cur.warpKeys,
            totalRxBytes = cur.totalRxBytes,
            totalTxBytes = cur.totalTxBytes,
        )
    }

    companion object {
        fun defaultDataDir(): File {
            val overrideDir = System.getenv("PNIFOX_DATA_DIR")?.takeIf { it.isNotBlank() }
            if (overrideDir != null) return File(overrideDir)
            val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                ?: System.getProperty("user.home")
            return File(appData, "pnifox")
        }
    }
}

private object DesktopWriteScheduler {
    val executor: java.util.concurrent.ScheduledExecutorService =
        java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "pnifox-desktop-store-writer").apply { isDaemon = true }
        }
}
