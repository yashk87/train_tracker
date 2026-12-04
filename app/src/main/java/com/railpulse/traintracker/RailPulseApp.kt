package com.railpulse.traintracker

import android.app.Application
import com.railpulse.traintracker.data.repository.TrackerPreferencesRepository
import com.railpulse.traintracker.notifications.NotificationHelper
import com.railpulse.traintracker.worker.NotificationScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RailPulseApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        com.railpulse.traintracker.data.model.StationCatalog.init(this)
        NotificationHelper.ensureChannel(this)
        appScope.launch {
            val settings = TrackerPreferencesRepository(this@RailPulseApp).getSettings()
            NotificationScheduler.scheduleDailyCheck(
                context = this@RailPulseApp,
                hour = settings.dailyNotificationHour,
                minute = settings.dailyNotificationMinute
            )
        }
    }
}
