package com.kei.pulse.appwatch

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.kei.pulse.AppContainer
import com.kei.pulse.data.PulseLog
import com.kei.pulse.sleep.SleepProfileMonitorService
import kotlinx.coroutines.CancellationException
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
        val openProfiles = intent.action == ACTION_OPEN_PROFILES
        if (!openProfiles && intent.action != ACTION_RESUME) return

        val reply = isOrderedBroadcast
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            var result = Activity.RESULT_CANCELED
            try {
                val container = AppContainer(app)
                val settings = container.settingsStorage.settings.first()
                if (!settings.pulseEnabled) {
                    result = Activity.RESULT_FIRST_USER
                    return@launch
                }
                val hasUsageAccess = ForegroundAppMonitorService.hasUsageAccess(app)
                val canOpenProfiles = hasUsageAccess && Settings.canDrawOverlays(app)
                if (openProfiles) {
                    if (!canOpenProfiles) {
                        result = Activity.RESULT_FIRST_USER
                        return@launch
                    }
                    if (!settings.quickAccessEnabled) {
                        container.settingsStorage.persistQuickAccessEnabled(true)
                    }
                    ForegroundAppMonitorService.openProfiles(app)
                    result = Activity.RESULT_OK
                    return@launch
                }

                if (WatcherActivation.shouldRun(
                        perAppEnabled = container.perAppConfigStorage.enabled.first(),
                        hasPerAppConfigs = container.perAppConfigStorage.configs.first().isNotEmpty(),
                        settings = settings,
                        hasUsageAccess = hasUsageAccess,
                    )
                ) {
                    ForegroundAppMonitorService.start(app)
                }
                if (settings.sleepProfileEnabled) {
                    SleepProfileMonitorService.start(app)
                }
                result = if (canOpenProfiles) Activity.RESULT_OK else Activity.RESULT_FIRST_USER
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (error: Exception) {
                PulseLog.e(TAG, "Could not resume Pulse+ automation", error)
            } finally {
                if (reply) pending.resultCode = result
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "PocketTunerReceiver"
        const val ACTION_RESUME = "app.pocketoverlay.pulse.action.RESUME"
        const val ACTION_OPEN_PROFILES = "app.pocketoverlay.pulse.action.OPEN_PROFILES"
        const val ACTION_PAUSE = "app.pocketoverlay.pulse.action.PAUSE"
    }
}
