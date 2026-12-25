package com.user.assistant

import android.app.Application
import com.user.assistant.data.EventRepository

/**
 * ليه محتاجين الكلاس ده: خدمة الإشعارات (NotificationListenerService) ممكن
 * تبدأ شغل قبل ما المستخدم يفتح MainActivity أصلاً (مثلاً بعد إعادة تشغيل
 * الهاتف)، وكانت قبل كده بتعتمد إن EventRepository.init() اتنادى من
 * MainActivity.onCreate بس - لو الخدمة اشتغلت الأول كان ممكن يحصل crash.
 *
 * Application.onCreate() بتتنفذ دايماً أول حاجة في أي عملية للتطبيق،
 * قبل أي Activity أو Service، فده بيضمن التهيئة في كل الحالات.
 */
class AssistantApp : Application() {
    override fun onCreate() {
        super.onCreate()
        EventRepository.init(applicationContext)
    }
}
