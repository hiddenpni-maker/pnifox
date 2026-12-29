package ir.pnifox.app.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.AndroidEntryPoint
import ir.pnifox.app.MainActivity
import ir.pnifox.app.widget.PnifoxSectionWidgetProvider
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.vpn.VpnController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class PniQsTileService : TileService() {

    @Inject lateinit var vpnController: VpnController
    @Inject lateinit var preferencesRepository: PreferencesRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        collectorJob?.cancel()
        collectorJob = scope.launch {
            combine(
                vpnController.tunnelState,
                preferencesRepository.appSettingsFlow,
            ) { state, settings -> state to settings }.collect { (state, settings) ->
                val tile = qsTile ?: return@collect
                val isFa = settings.language == AppLanguage.PERSIAN
                when (state) {
                    is TunnelState.Connected -> {
                        tile.state = Tile.STATE_ACTIVE
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val sec = PnifoxSectionWidgetProvider.sectionTitle(state.section, isFa)
                            tile.subtitle = if (isFa) "متصل • $sec" else "Connected • $sec"
                        }
                    }
                    is TunnelState.Connecting -> {
                        tile.state = Tile.STATE_ACTIVE
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val sec = PnifoxSectionWidgetProvider.sectionTitle(state.section, isFa)
                            tile.subtitle = if (isFa) "اتصال • $sec" else "Connecting • $sec"
                        }
                    }
                    else -> {
                        tile.state = Tile.STATE_INACTIVE
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val sec = PnifoxSectionWidgetProvider.sectionTitle(settings.activeSection, isFa)
                            tile.subtitle = if (isFa) "خاموش • $sec" else "Off • $sec"
                        }
                    }
                }
                tile.updateTile()
            }
        }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val currentState = vpnController.tunnelState.value
            val needsVpnPermission = runCatching {
                preferencesRepository.appSettingsFlow.first().connectionMode == ConnectionMode.VPN
            }.getOrDefault(true)
            if (needsVpnPermission &&
                currentState !is TunnelState.Connected &&
                currentState !is TunnelState.Connecting &&
                vpnController.prepareVpnPermissionIntent() != null
            ) {
                val intent = Intent(this@PniQsTileService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        val pi = PendingIntent.getActivity(
                            this@PniQsTileService,
                            0,
                            intent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        )
                        startActivityAndCollapse(pi)
                    } else {
                        @Suppress("DEPRECATION")
                        startActivityAndCollapse(intent)
                    }
                }
                return@launch
            }
            withContext(NonCancellable) {
                vpnController.connectOrToggle()
            }
        }
    }

    override fun onStopListening() {
        collectorJob?.cancel()
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
