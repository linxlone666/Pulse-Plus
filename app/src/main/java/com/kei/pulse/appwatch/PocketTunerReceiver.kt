package com.kei.pulse.appwatch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.kei.pulse.AppContainer
import com.kei.pulse.sleep.SleepProfileMonitorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Pocket+ uses this signature-protected entry point to resume saved automation without an activity. */
class PocketTunerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_PAUSE) {
            ForegroundAppMonitorService.stop(context)
            context.stopService(Intent(context, SleepProfileMonitorService::class.java))
            return
        }
        if (intent.action != ACTION_RESUME) return

        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val container = AppContainer(app)
                val settings = container.settingsStorage.settings.first()
                if (!settings.pulseEnabled) return@launch

                if (WatcherActivation.shouldRun(
                        perAppEnabled = container.perAppConfigStorage.enabled.first(),
                        hasPerAppConfigs = container.perAppConfigStorage.configs.first().isNotEmpty(),
                        settings = settings,
                        hasUsageAccess = ForegroundAppMonitorService.hasUsageAccess(app),
                    )
                ) {
                    ForegroundAppMonitorService.start(app)
                }
                if (settings.sleepProfileEnabled) {
                    SleepProfileMonitorService.start(app)
                }
            } catch (error: RuntimeException) {
                Log.w(TAG, "Could not resume Pulse+ automation", error)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "PocketTunerReceiver"
        const val ACTION_RESUME = "app.pocketoverlay.pulse.action.RESUME"
        const val ACTION_PAUSE = "app.pocketoverlay.pulse.action.PAUSE"
    }
}
