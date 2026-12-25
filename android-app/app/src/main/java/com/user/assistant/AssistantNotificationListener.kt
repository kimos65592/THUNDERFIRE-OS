package com.user.assistant.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.user.assistant.ai.AiBridge
import com.user.assistant.data.EventRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * الخدمة دي بتتفعل مرة واحدة من إعدادات الهاتف (مش من غير علم المستخدم).
 * بتستقبل كل إشعار بييجي للهاتف، وتقدر تفلتره أو تبعته للـ AI يلخصه أو يرد عليه.
 */
class AssistantNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val notification = sbn.notification
        val extras = notification.extras

        val title = extras.getString(Notification.EXTRA_TITLE) ?: return
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val appPackage = sbn.packageName

        // تجاهل إشعارات التطبيق نفسه عشان ميبقاش فيه loop
        if (appPackage == packageName) return

        val event = EventRepository.NotificationEvent(
            app = appPackage,
            title = title,
            text = text,
            timestamp = sbn.postTime
        )

        scope.launch {
            // يتسجل محلياً أولاً
            EventRepository.saveNotification(event)

            // لو المستخدم فعّل خاصية "التلخيص التلقائي" في إعدادات التطبيق
            if (EventRepository.isAutoSummaryEnabled()) {
                val summary = AiBridge.summarizeNotification(event)
                EventRepository.pushToUserFeed(summary)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // مفيش حاجة مطلوبة هنا دلوقتي
    }
}
