package com.user.assistant.ai

import com.user.assistant.data.EventRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * الطبقة دي هي "العقل": بتاخد حدث (إشعار، أمر صوتي، نص من المستخدم)
 * وتبعته لباكند بتاعك (مش مباشرة لـ api.anthropic.com من التطبيق،
 * عشان متحطش الـ API key جوه التطبيق نفسه - ده أهم نقطة أمان هنا).
 */
object AiBridge {

    // رابط الباكند بتاعك اللي هو اللي فيه الـ API key الحقيقي
    private const val BACKEND_URL = "https://your-backend.example.com/assistant/respond"

    // توكن بسيط يثبت إن الطلب جاي فعلاً من تطبيقك، مش من أي حد عارف رابط السيرفر.
    // غيّره لقيمة عشوائية طويلة، ونفس القيمة تتحط في environment variable
    // اسمها APP_AUTH_TOKEN على السيرفر.
    private const val APP_AUTH_TOKEN = "CHANGE_ME_TO_A_LONG_RANDOM_SECRET"

    private val client = OkHttpClient()

    suspend fun summarizeNotification(event: EventRepository.NotificationEvent): String =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("type", "notification_summary")
                put("app", event.app)
                put("title", event.title)
                put("text", event.text)
                put("custom_instructions", EventRepository.getCustomInstructions())
            }
            callBackend(payload)
        }

    /** تنفيذ أمر نصي من المستخدم (زي "افتح واتساب وابعت لأحمد إني هتأخر") */
    suspend fun handleUserCommand(command: String): AssistantAction =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("type", "user_command")
                put("command", command)
                put("custom_instructions", EventRepository.getCustomInstructions())
            }
            val response = callBackend(payload)
            parseAction(response)
        }

    private fun callBackend(payload: JSONObject): String {
        val body = payload.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url(BACKEND_URL)
            .addHeader("Authorization", "Bearer $APP_AUTH_TOKEN")
            .post(body)
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    "{\"action_type\":\"reply_text\",\"value\":\"السيرفر رجع خطأ (${response.code})\"}"
                } else {
                    response.body?.string() ?: "{\"action_type\":\"reply_text\",\"value\":\"رد فاضي من السيرفر\"}"
                }
            }
        } catch (e: Exception) {
            // فشل الاتصال (مفيش نت، السيرفر واقع، إلخ) - رد آمن بدل ما يكراش
            "{\"action_type\":\"reply_text\",\"value\":\"مش قادر أوصل للسيرفر دلوقتي: ${e.message}\"}"
        }
    }

    // نفس القائمة المسموح بيها على السيرفر، لكن متكررة هنا كمان قصداً:
    // لو حصل أي تلاعب أو باغ في السيرفر ورجع action_type غريب، التطبيق
    // نفسه برضو مش هينفذه عمياني. مبدأ "defense in depth" - أكتر من طبقة حماية.
    private val ALLOWED_ACTION_TYPES = setOf("open_app", "click_text", "type_text", "reply_text")

    private fun parseAction(raw: String): AssistantAction {
        // الباكند المفروض يرجع JSON فيه نوع الأكشن المطلوب تنفيذه على الهاتف.
        // لو الرد مش JSON صحيح، أو نوع الأكشن مش معروف، منرجعش كراش ولا
        // ننفذ حاجة غير متوقعة - نرجع رد نصي عادي بدل كده.
        val action = try {
            val json = JSONObject(raw)
            AssistantAction(
                type = json.optString("action_type", "reply_text"),
                target = json.optString("target"),
                value = json.optString("value")
            )
        } catch (e: Exception) {
            AssistantAction(type = "reply_text", target = "", value = raw)
        }

        return if (action.type in ALLOWED_ACTION_TYPES) {
            action
        } else {
            AssistantAction(type = "reply_text", target = "", value = "أمر غير مدعوم من السيرفر: ${action.type}")
        }
    }

    data class AssistantAction(
        val type: String,
        val target: String,
        val value: String
    )
}
