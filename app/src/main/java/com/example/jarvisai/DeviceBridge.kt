package com.example.jarvisai

import android.app.Notification
import android.content.Context
import android.media.AudioManager
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.KeyEvent

object DeviceBridge {
    val recentSocialMessages = mutableListOf<String>()

    fun getRecentCalls(context: Context): String {
        val list = mutableListOf<String>()
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER),
            null, null, "${CallLog.Calls.DATE} DESC"
        )?.use { cursor ->
            while (cursor.moveToNext() && list.size < 5) {
                val name = cursor.getString(0) ?: cursor.getString(1) ?: "Unknown"
                list.add(name)
            }
        }
        return if (list.isEmpty()) "No recent calls." else "Recent calls: ${list.joinToString(", ")}"
    }

    fun getRecentSms(context: Context): String {
        val list = mutableListOf<String>()
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
            null, null, "${Telephony.Sms.DATE} DESC"
        )?.use { cursor ->
            while (cursor.moveToNext() && list.size < 5) {
                list.add("${cursor.getString(0)}: ${cursor.getString(1)}")
            }
        }
        return if (list.isEmpty()) "No recent texts." else list.joinToString(" | ")
    }

    fun getUpcomingEvents(context: Context): String {
        val list = mutableListOf<String>()
        val now = System.currentTimeMillis()
        context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART),
            "${CalendarContract.Events.DTSTART} >= ?",
            arrayOf(now.toString()),
            "${CalendarContract.Events.DTSTART} ASC"
        )?.use { cursor ->
            while (cursor.moveToNext() && list.size < 5) {
                list.add(cursor.getString(0) ?: "Untitled event")
            }
        }
        return if (list.isEmpty()) "No upcoming calendar events." else "Events: ${list.joinToString(", ")}"
    }

    fun toggleMusic(context: Context) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
    }
}

class SocialNotificationService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == "com.facebook.orca" || pkg == "com.facebook.katana") {
            val extras = sbn.notification.extras
            val sender = extras.getString(Notification.EXTRA_TITLE) ?: "Someone"
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return
            val appName = if (pkg == "com.facebook.orca") "Messenger" else "Facebook"
            DeviceBridge.recentSocialMessages.add(0, "[$appName] $sender: $text")
            if (DeviceBridge.recentSocialMessages.size > 10) {
                DeviceBridge.recentSocialMessages.removeAt(DeviceBridge.recentSocialMessages.lastIndex)
            }
        }
    }
}
