package dev.skydive.agent

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import dev.skydive.agent.runtime.SkydiveRuntime

class SkydiveApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SkydiveRuntime.init(this)
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "skydive_agent_session"
    }
}
