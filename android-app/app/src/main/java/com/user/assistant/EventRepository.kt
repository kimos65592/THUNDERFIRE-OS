package com.user.assistant.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * نقطة واحدة لتخزين واسترجاع:
 * - الإشعارات اللي بتتسجل (لسه in-memory - تاني تحديث هنحولها لـ Room)
 * - "صفحة التعليمات" اللي المستخدم بيضيفها - دي بقت متخزنة فعلياً
 *   في SharedPreferences، يعني بتفضل موجودة حتى لو التطبيق اتقفل
 *   أو الهاتف اتعمله restart، لحد ما المستخدم يمسحها بنفسه.
 */
object EventRepository {

    data class NotificationEvent(
        val app: String,
        val title: String,
        val text: String,
        val timestamp: Long
    )

    private const val PREFS_NAME = "assistant_prefs"
    private const val KEY_INSTRUCTIONS = "custom_instructions"
    private const val KEY_AUTO_SUMMARY = "auto_summary_enabled"

    private lateinit var prefs: SharedPreferences
    private val notifications = mutableListOf<NotificationEvent>()

    /** لازم تتنادي مرة واحدة من MainActivity.onCreate قبل أي استخدام تاني */
    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun saveNotification(event: NotificationEvent) {
        notifications.add(event)
    }

    fun getRecentNotifications(limit: Int = 50): List<NotificationEvent> =
        notifications.takeLast(limit)

    /** إضافة تعليمة جديدة دائمة - بتتخزن فعلياً على الهاتف */
    fun addCustomInstruction(instruction: String) {
        val current = getCustomInstructions().toMutableList()
        current.add(instruction)
        saveInstructions(current)
    }

    fun removeCustomInstruction(instruction: String) {
        val current = getCustomInstructions().toMutableList()
        current.remove(instruction)
        saveInstructions(current)
    }

    fun getCustomInstructions(): List<String> {
        val raw = prefs.getString(KEY_INSTRUCTIONS, null) ?: return emptyList()
        val array = JSONArray(raw)
        return (0 until array.length()).map { array.getString(it) }
    }

    private fun saveInstructions(instructions: List<String>) {
        val array = JSONArray(instructions)
        prefs.edit().putString(KEY_INSTRUCTIONS, array.toString()).apply()
    }

    fun setAutoSummary(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SUMMARY, enabled).apply()
    }

    fun isAutoSummaryEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_SUMMARY, false)

    fun pushToUserFeed(message: String) {
        // هنا تقدر تبعت notification محلية للمستخدم فيها التلخيص
        // أو تضيفها لقائمة تظهر جوه التطبيق
    }
}
