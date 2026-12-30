package ir.pnifox.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import ir.pnifox.app.widget.PnifoxSectionWidgetProvider
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.vpn.AndroidInAppUpdater
import ir.pnifox.core.vpn.DiagnosticReportBuilder
import ir.pnifox.core.vpn.VpnController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date
import javax.inject.Inject

@HiltAndroidApp
class PnifoxApplication : Application() {

    @Inject lateinit var vpnController: VpnController
    @Inject lateinit var preferencesRepository: PreferencesRepository
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        initGoSeqContext()
        appScope.launch {
            vpnController.tunnelState
                .distinctUntilChanged { old, new ->
                    old::class == new::class &&
                        PnifoxSectionWidgetProvider.widgetSectionKey(old) == PnifoxSectionWidgetProvider.widgetSectionKey(new)
                }
                .collect { state ->
                    PnifoxSectionWidgetProvider.refreshAllWidgets(this@PnifoxApplication, state)
                }
        }
        appScope.launch {
            preferencesRepository.appSettingsFlow
                .map { it.language }
                .distinctUntilChanged()
                .collect {
                    PnifoxSectionWidgetProvider.refreshAllWidgets(
                        this@PnifoxApplication,
                        vpnController.tunnelState.value,
                    )
                }
        }
        Thread({
            AndroidInAppUpdater.cleanupStaleCaches(this, BuildConfig.VERSION_NAME)
        }, "pnifox-cache-trim").apply {
            isDaemon = true
            start()
        }
    }

    private fun initGoSeqContext() {
        runCatching {
            val seqCls = Class.forName("go.Seq")
            seqCls.getMethod("setContext", android.content.Context::class.java).invoke(null, this)
        }
    }

    private fun installCrashRecorder() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                PrintWriter(sw).use { pw ->
                    pw.println("pnifox crash at ${Date()} on thread '${thread.name}':")
                    throwable.printStackTrace(pw)
                }
                File(filesDir, "last_crash.txt").writeText(
                    DiagnosticReportBuilder.sanitizeText(sw.toString()).take(12_000),
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
