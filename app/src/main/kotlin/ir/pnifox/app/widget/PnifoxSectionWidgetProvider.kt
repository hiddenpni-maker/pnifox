package ir.pnifox.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import ir.pnifox.app.MainActivity
import ir.pnifox.app.R
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.CountryFlagHelper
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.vpn.VpnController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PnifoxWidgetEntryPoint {
    fun vpnController(): VpnController
    fun preferencesRepository(): PreferencesRepository
}

/**
 * Shared base [AppWidgetProvider] for dedicated per-section Android Home-Screen widgets.
 * Each section subclass binds directly to one [ActiveSectionEngine] so tapping the widget
 * connects, switches to, or disconnects that exact section in one tap.
 */
abstract class PnifoxSectionWidgetProvider(
    private val section: ActiveSectionEngine,
) : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val appContext = context.applicationContext
        val ep = runCatching {
            EntryPointAccessors.fromApplication(appContext, PnifoxWidgetEntryPoint::class.java)
        }.getOrNull()
        val state = ep?.vpnController()?.tunnelState?.value ?: TunnelState.Disconnected
        val fallbackFa = isPersianLocale(appContext)
        val initialViews = buildRemoteViews(appContext, section, state, fallbackFa, this::class.java)
        appWidgetIds.forEach { widgetId ->
            runCatching { appWidgetManager.updateAppWidget(widgetId, initialViews) }
        }
        if (ep == null) return
        val pendingResult = goAsync()
        val providerClass = this::class.java
        widgetScope.launch {
            try {
                val savedFa = runCatching {
                    ep.preferencesRepository().appSettingsFlow.first().language == AppLanguage.PERSIAN
                }.getOrDefault(fallbackFa)
                val latestState = ep.vpnController().tunnelState.value
                if (savedFa != fallbackFa || latestState != state) {
                    val updatedViews = buildRemoteViews(appContext, section, latestState, savedFa, providerClass)
                    appWidgetIds.forEach { widgetId ->
                        runCatching { appWidgetManager.updateAppWidget(widgetId, updatedViews) }
                    }
                }
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        // Exported AppWidgetProvider only handles system widget lifecycle broadcasts;
        // toggle actions are routed exclusively through non-exported PnifoxWidgetActionReceiver.
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_TOGGLE_SECTION = "ir.pnifox.app.widget.ACTION_TOGGLE_SECTION"
        const val EXTRA_SECTION = "extra_section"

        internal val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val allProviders: List<Pair<Class<out PnifoxSectionWidgetProvider>, ActiveSectionEngine>> = listOf(
            AetherSectionWidgetProvider::class.java to ActiveSectionEngine.AETHER,
            FirefoxSectionWidgetProvider::class.java to ActiveSectionEngine.FIREFOX_VPN,
            ProtonSectionWidgetProvider::class.java to ActiveSectionEngine.PROTON,
            TunnelBearSectionWidgetProvider::class.java to ActiveSectionEngine.TUNNELBEAR,
            ServersSectionWidgetProvider::class.java to ActiveSectionEngine.SERVER,
            OpenRungSectionWidgetProvider::class.java to ActiveSectionEngine.OPENRUNG,
            PnifoxCoreSectionWidgetProvider::class.java to ActiveSectionEngine.PNIFOX_CORE,
            GamingSectionWidgetProvider::class.java to ActiveSectionEngine.GAMING,
            MhrSectionWidgetProvider::class.java to ActiveSectionEngine.MHR,
            DnsSectionWidgetProvider::class.java to ActiveSectionEngine.DNS,
        )

        internal fun widgetSectionKey(state: TunnelState): Any? = when (state) {
            is TunnelState.Connected -> state.section
            is TunnelState.Connecting -> state.section
            is TunnelState.Error -> state.section
            TunnelState.Disconnected -> null
        }

        suspend fun refreshAllWidgets(context: Context, state: TunnelState) {
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
            val activeTargets = allProviders.mapNotNull { (cls, sec) ->
                val ids = runCatching { manager.getAppWidgetIds(ComponentName(context, cls)) }.getOrNull()
                if (ids != null && ids.isNotEmpty()) Triple(cls, sec, ids) else null
            }
            if (activeTargets.isEmpty()) return
            val isFa = runCatching {
                val ep = EntryPointAccessors.fromApplication(context.applicationContext, PnifoxWidgetEntryPoint::class.java)
                ep.preferencesRepository().appSettingsFlow.first().language == AppLanguage.PERSIAN
            }.getOrElse { isPersianLocale(context) }

            activeTargets.forEach { (cls, sec, ids) ->
                val views = buildRemoteViews(context, sec, state, isFa, cls)
                ids.forEach { id -> runCatching { manager.updateAppWidget(id, views) } }
            }
        }

        private fun isPersianLocale(context: Context): Boolean {
            val lang = context.resources.configuration.locales[0]?.language.orEmpty()
            return lang.equals("fa", ignoreCase = true)
        }

        internal fun sectionTitle(section: ActiveSectionEngine, isFa: Boolean): String = when (section) {
            ActiveSectionEngine.AETHER -> if (isFa) "رفع فیلتر" else "Unblock"
            ActiveSectionEngine.FIREFOX_VPN -> if (isFa) "فایرفاکس VPN" else "Firefox VPN"
            ActiveSectionEngine.PROTON -> if (isFa) "پروتون VPN" else "Proton VPN"
            ActiveSectionEngine.TUNNELBEAR -> if (isFa) "تانل‌بیر" else "TunnelBear"
            ActiveSectionEngine.SERVER -> if (isFa) "سرورها" else "Servers"
            ActiveSectionEngine.OPENRUNG -> if (isFa) "اوپن‌رانگ" else "OpenRung"
            ActiveSectionEngine.PNIFOX_CORE -> if (isFa) "هسته MASQUE" else "MASQUE Core"
            ActiveSectionEngine.GAMING -> if (isFa) "گیمینگ" else "Gaming"
            ActiveSectionEngine.MHR -> if (isFa) "رله MHR" else "MHR Relay"
            ActiveSectionEngine.DNS -> if (isFa) "تونل DNS" else "DNS Tunnel"
        }

        private fun buildRemoteViews(
            context: Context,
            section: ActiveSectionEngine,
            state: TunnelState,
            isFa: Boolean,
            providerClass: Class<out PnifoxSectionWidgetProvider>,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_pnifox_section)
            val isThisConnected = state is TunnelState.Connected && state.section == section
            val isThisConnecting = state is TunnelState.Connecting && state.section == section

            views.setTextViewText(R.id.widget_title, sectionTitle(section, isFa))

            val subtitle = when {
                isThisConnected -> {
                    val connected = state as TunnelState.Connected
                    val ipText = CountryFlagHelper.formatExitIpPlain(connected.exitIp, connected.exitLocation)
                    if (ipText.isNotBlank()) {
                        if (isFa) "متصل • $ipText" else "Connected • $ipText"
                    } else {
                        if (isFa) "متصل • لمس برای قطع" else "Connected • Tap to stop"
                    }
                }
                isThisConnecting -> if (isFa) "در حال اتصال..." else "Connecting..."
                state is TunnelState.Error && state.section == section -> if (isFa) "خطا • تلاش مجدد" else "Error • Retry"
                else -> if (isFa) "خاموش • اتصال" else "Off • Connect"
            }
            views.setTextViewText(R.id.widget_subtitle, subtitle)

            val bgRes = when {
                isThisConnected -> R.drawable.bg_widget_pnifox_on
                isThisConnecting -> R.drawable.bg_widget_pnifox_connecting
                else -> R.drawable.bg_widget_pnifox_off
            }
            val dotRes = when {
                isThisConnected -> R.drawable.bg_widget_dot_on
                isThisConnecting -> R.drawable.bg_widget_dot_connecting
                else -> R.drawable.bg_widget_dot_off
            }
            views.setInt(R.id.widget_root, "setBackgroundResource", bgRes)
            views.setImageViewResource(R.id.widget_status_dot, dotRes)

            val toggleIntent = Intent(context, PnifoxWidgetActionReceiver::class.java).apply {
                action = ACTION_TOGGLE_SECTION
                putExtra(EXTRA_SECTION, section.name)
            }
            val pending = PendingIntent.getBroadcast(
                context,
                section.ordinal + 700,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            return views
        }
    }
}

class AetherSectionWidgetProvider : PnifoxSectionWidgetProvider(ActiveSectionEngine.AETHER)
class FirefoxSectionWidgetProvider : PnifoxSectionWidgetProvider(ActiveSectionEngine.FIREFOX_VPN)
class ProtonSectionWidgetProvider : PnifoxSectionWidgetProvider(ActiveSectionEngine.PROTON)
class TunnelBearSectionWidgetProvider : PnifoxSectionWidgetProvider(ActiveSectionEngine.TUNNELBEAR)
class ServersSectionWidgetProvider : PnifoxSectionWidgetProvider(ActiveSectionEngine.SERVER)
class OpenRungSectionWidgetProvider : PnifoxSectionWidgetProvider(ActiveSectionEngine.OPENRUNG)
class PnifoxCoreSectionWidgetProvider : PnifoxSectionWidgetProvider(ActiveSectionEngine.PNIFOX_CORE)
class GamingSectionWidgetProvider : PnifoxSectionWidgetProvider(ActiveSectionEngine.GAMING)
class MhrSectionWidgetProvider : PnifoxSectionWidgetProvider(ActiveSectionEngine.MHR)
class DnsSectionWidgetProvider : PnifoxSectionWidgetProvider(ActiveSectionEngine.DNS)

class PnifoxWidgetActionReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PnifoxSectionWidgetProvider.ACTION_TOGGLE_SECTION) return
        val targetName = intent.getStringExtra(PnifoxSectionWidgetProvider.EXTRA_SECTION) ?: return
        val targetSection = runCatching { ActiveSectionEngine.valueOf(targetName) }.getOrNull() ?: return
        val ep = runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, PnifoxWidgetEntryPoint::class.java)
        }.getOrNull() ?: return
        val controller = ep.vpnController()

        // Check VPN permission synchronously inside onReceive to preserve Android 12-15 BAL exemption.
        val currentStateSync = controller.tunnelState.value
        val isTogglingOffSameSection = (currentStateSync is TunnelState.Connected && currentStateSync.section == targetSection) ||
            (currentStateSync is TunnelState.Connecting && currentStateSync.section == targetSection)
        if (!isTogglingOffSameSection && controller.prepareVpnPermissionIntent() != null) {
            val launch = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("section", targetSection.name)
            }
            runCatching { context.startActivity(launch) }
            return
        }

        val pendingResult = goAsync()
        PnifoxSectionWidgetProvider.widgetScope.launch {
            try {
                controller.toggleOrSwitchSection(targetSection)
                PnifoxSectionWidgetProvider.refreshAllWidgets(context.applicationContext, controller.tunnelState.value)
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }
}
