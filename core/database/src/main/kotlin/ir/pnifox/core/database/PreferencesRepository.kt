package ir.pnifox.core.database

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ir.pnifox.core.model.AetherNoizeProfile
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.GamingSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val migrationMutex = Mutex()
    @Volatile private var echMigrationDone = false
    @Volatile private var h3FirewallMigrationDone = false

    private companion object {
        val KEY_APP_SETTINGS = stringPreferencesKey("app_settings_json")
        val KEY_AETHER_SETTINGS = stringPreferencesKey("aether_settings_json")
        val KEY_DNS_SETTINGS = stringPreferencesKey("dns_tunnel_settings_json")
        val KEY_MHR_SETTINGS = stringPreferencesKey("mhr_settings_json")
        val KEY_GAMING_SETTINGS = stringPreferencesKey("gaming_settings_json")
        val KEY_BANDIT_SCORES = stringPreferencesKey("smart_bandit_scores_json")
        val KEY_SELECTED_SCENARIO = stringPreferencesKey("selected_scenario_id")
        val KEY_ECH_DEFAULT_OFF_MIGRATED = booleanPreferencesKey("ech_default_off_migrated")
        val KEY_H3_FIREWALL_DEFAULT_MIGRATED = booleanPreferencesKey("h3_firewall_default_migrated")
    }

    private suspend fun migrateEchDefaultOffIfNeeded() {
        if (echMigrationDone) return
        migrationMutex.withLock {
            if (echMigrationDone) return
            dataStore.edit { prefs ->
                if (prefs[KEY_ECH_DEFAULT_OFF_MIGRATED] != true) {
                    val cur = prefs[KEY_AETHER_SETTINGS]?.let { raw ->
                        runCatching { json.decodeFromString<AetherSettings>(raw) }.getOrNull()
                    }
                    if (cur != null) {
                        prefs[KEY_AETHER_SETTINGS] = json.encodeToString(
                            cur.copy(
                                echEnabled = false,
                                smartEchBootstrap = false,
                                warpApiUseEch = false,
                                echBase64Override = "",
                            ),
                        )
                    }
                    prefs[KEY_ECH_DEFAULT_OFF_MIGRATED] = true
                }
            }
            echMigrationDone = true
        }
    }

    val appSettingsFlow: Flow<AppSettings> = dataStore.data.map { prefs ->
        prefs[KEY_APP_SETTINGS]?.let { raw ->
            runCatching { json.decodeFromString<AppSettings>(raw) }.getOrNull()
        } ?: AppSettings()
    }

    private suspend fun migrateH3FirewallDefaultIfNeeded() {
        if (h3FirewallMigrationDone) return
        migrationMutex.withLock {
            if (h3FirewallMigrationDone) return
            // Non-forced policy: preserve existing users' explicit transport (e.g. HTTP/2) and noize choices;
            // adaptive runtime fallback automatically selects the best reachable path on Iran networks.
            dataStore.edit { prefs ->
                if (prefs[KEY_H3_FIREWALL_DEFAULT_MIGRATED] != true) {
                    prefs[KEY_H3_FIREWALL_DEFAULT_MIGRATED] = true
                }
            }
            h3FirewallMigrationDone = true
        }
    }

    val aetherSettingsFlow: Flow<AetherSettings> = dataStore.data
        .onStart {
            migrateEchDefaultOffIfNeeded()
            migrateH3FirewallDefaultIfNeeded()
        }
        .map { prefs ->
            prefs[KEY_AETHER_SETTINGS]?.let { raw ->
                runCatching { json.decodeFromString<AetherSettings>(raw) }.getOrNull()
            } ?: AetherSettings()
        }

    val dnsSettingsFlow: Flow<DnsTunnelSettings> = dataStore.data.map { prefs ->
        prefs[KEY_DNS_SETTINGS]?.let { raw ->
            runCatching { json.decodeFromString<DnsTunnelSettings>(raw) }.getOrNull()
        } ?: DnsTunnelSettings()
    }

    val mhrSettingsFlow: Flow<ir.pnifox.core.model.MhrSettings> = dataStore.data.map { prefs ->
        prefs[KEY_MHR_SETTINGS]?.let { raw ->
            runCatching { json.decodeFromString<ir.pnifox.core.model.MhrSettings>(raw) }.getOrNull()
        } ?: ir.pnifox.core.model.MhrSettings()
    }

    val gamingSettingsFlow: Flow<GamingSettings> = dataStore.data.map { prefs ->
        prefs[KEY_GAMING_SETTINGS]?.let { raw ->
            runCatching { json.decodeFromString<GamingSettings>(raw) }.getOrNull()
        } ?: GamingSettings()
    }

    val banditScoresFlow: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_BANDIT_SCORES].orEmpty()
    }

    val selectedScenarioIdFlow: Flow<ir.pnifox.core.model.ScenarioGoalId?> = dataStore.data.map { prefs ->
        prefs[KEY_SELECTED_SCENARIO]?.let { name ->
            runCatching { ir.pnifox.core.model.ScenarioGoalId.valueOf(name) }.getOrNull()
        }
    }

    suspend fun updateAppSettings(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            val raw = prefs[KEY_APP_SETTINGS]
            val current = if (raw.isNullOrBlank()) {
                AppSettings()
            } else {
                runCatching { json.decodeFromString<AppSettings>(raw) }.getOrNull() ?: return@edit
            }
            prefs[KEY_APP_SETTINGS] = json.encodeToString(transform(current))
        }
    }

    suspend fun updateAetherSettings(transform: (AetherSettings) -> AetherSettings) {
        dataStore.edit { prefs ->
            val raw = prefs[KEY_AETHER_SETTINGS]
            val current = if (raw.isNullOrBlank()) {
                AetherSettings()
            } else {
                runCatching { json.decodeFromString<AetherSettings>(raw) }.getOrNull() ?: return@edit
            }
            prefs[KEY_AETHER_SETTINGS] = json.encodeToString(transform(current))
        }
    }

    suspend fun updateDnsSettings(transform: (DnsTunnelSettings) -> DnsTunnelSettings) {
        dataStore.edit { prefs ->
            val raw = prefs[KEY_DNS_SETTINGS]
            val current = if (raw.isNullOrBlank()) {
                DnsTunnelSettings()
            } else {
                runCatching { json.decodeFromString<DnsTunnelSettings>(raw) }.getOrNull() ?: return@edit
            }
            prefs[KEY_DNS_SETTINGS] = json.encodeToString(transform(current))
        }
    }

    suspend fun updateMhrSettings(transform: (ir.pnifox.core.model.MhrSettings) -> ir.pnifox.core.model.MhrSettings) {
        dataStore.edit { prefs ->
            val raw = prefs[KEY_MHR_SETTINGS]
            val current = if (raw.isNullOrBlank()) {
                ir.pnifox.core.model.MhrSettings()
            } else {
                runCatching { json.decodeFromString<ir.pnifox.core.model.MhrSettings>(raw) }.getOrNull() ?: return@edit
            }
            prefs[KEY_MHR_SETTINGS] = json.encodeToString(transform(current))
        }
    }

    suspend fun updateGamingSettings(transform: (GamingSettings) -> GamingSettings) {
        dataStore.edit { prefs ->
            val raw = prefs[KEY_GAMING_SETTINGS]
            val current = if (raw.isNullOrBlank()) {
                GamingSettings()
            } else {
                runCatching { json.decodeFromString<GamingSettings>(raw) }.getOrNull() ?: return@edit
            }
            prefs[KEY_GAMING_SETTINGS] = json.encodeToString(transform(current))
        }
    }

    suspend fun saveBanditScores(scoresJson: String) {
        dataStore.edit { prefs ->
            prefs[KEY_BANDIT_SCORES] = scoresJson
        }
    }

    suspend fun saveSelectedScenarioId(goal: ir.pnifox.core.model.ScenarioGoalId?) {
        dataStore.edit { prefs ->
            if (goal == null) prefs.remove(KEY_SELECTED_SCENARIO)
            else prefs[KEY_SELECTED_SCENARIO] = goal.name
        }
    }

    suspend fun resetAllDefaults() {
        dataStore.edit { prefs ->
            prefs[KEY_APP_SETTINGS] = json.encodeToString(AppSettings())
            prefs[KEY_AETHER_SETTINGS] = json.encodeToString(AetherSettings())
            prefs[KEY_DNS_SETTINGS] = json.encodeToString(DnsTunnelSettings())
            prefs[KEY_MHR_SETTINGS] = json.encodeToString(ir.pnifox.core.model.MhrSettings())
            prefs[KEY_GAMING_SETTINGS] = json.encodeToString(GamingSettings())
            prefs[KEY_ECH_DEFAULT_OFF_MIGRATED] = true
            prefs[KEY_H3_FIREWALL_DEFAULT_MIGRATED] = true
            prefs.remove(KEY_BANDIT_SCORES)
            prefs.remove(KEY_SELECTED_SCENARIO)
        }
    }
}
