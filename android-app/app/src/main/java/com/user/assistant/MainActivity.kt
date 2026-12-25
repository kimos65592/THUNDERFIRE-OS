package com.user.assistant.ui

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.user.assistant.ai.AiBridge
import com.user.assistant.data.EventRepository
import com.user.assistant.databinding.ActivityMainBinding
import com.user.assistant.service.AssistantAccessibilityService
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val chatLog = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        EventRepository.init(applicationContext) // تحميل التعليمات المحفوظة

        binding.btnSend.setOnClickListener { onSendClicked() }
        binding.btnAddInstruction.setOnClickListener { showAddInstructionDialog() }
        binding.btnEnableNotificationAccess.setOnClickListener {
            // بينفتح بس لما المستخدم يضغط بنفسه - مش تلقائي عند فتح التطبيق
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }

        checkPermissionsAndWarn()
    }

    override fun onResume() {
        super.onResume()
        // لو رجع من شاشة الإعدادات بعد ما فعّل الصلاحية، نحدّث حالة الزرار
        checkPermissionsAndWarn()
    }

    private fun onSendClicked() {
        val text = binding.etMessage.text.toString().trim()
        if (text.isEmpty()) return

        appendToChat("إنت: $text")
        binding.etMessage.text.clear()

        lifecycleScope.launch {
            val action = AiBridge.handleUserCommand(text)
            confirmThenExecute(action)
        }
    }

    /**
     * أي أكشن بيأثر فعلياً على الهاتف (فتح تطبيق، ضغط، كتابة) لازم يعدي
     * من هنا الأول. المستخدم هو اللي بيوافق، مش الـ AI بينفذ على طول.
     * الرد النصي العادي (reply_text) بس اللي بيعدي من غير تأكيد لأنه
     * مجرد كلام، مش فعل على الهاتف.
     */
    private fun confirmThenExecute(action: AiBridge.AssistantAction) {
        if (action.type == "reply_text") {
            handleAction(action)
            return
        }

        // تحقق من إن الأكشن له القيمة المطلوبة فعلاً قبل ما نعرضه للمستخدم
        // أصلاً - لا معنى لعرض "هل توافق على فتح تطبيق: (فاضي)"
        val isValid = when (action.type) {
            "open_app", "click_text" -> action.target.isNotBlank()
            "type_text" -> action.value.isNotBlank()
            else -> false
        }
        if (!isValid) {
            appendToChat("المساعد: الأمر الراجع ناقص بيانات، مش هنفذه (${action.type})")
            return
        }

        val description = when (action.type) {
            "open_app" -> "فتح تطبيق: ${action.target}"
            "click_text" -> "الضغط على: \"${action.target}\""
            "type_text" -> "كتابة نص: \"${action.value}\""
            else -> "أمر غير معروف (${action.type})"
        }

        AlertDialog.Builder(this)
            .setTitle("هل توافق على تنفيذ الأمر ده؟")
            .setMessage(description)
            .setPositiveButton("تنفيذ") { _, _ -> handleAction(action) }
            .setNegativeButton("إلغاء") { _, _ ->
                appendToChat("تم إلغاء: $description")
            }
            .show()
    }

    /** تنفيذ الأكشن فعلياً على الهاتف - بينادى بس بعد موافقة صريحة منك */
    private fun handleAction(action: AiBridge.AssistantAction) {
        when (action.type) {
            "open_app" -> {
                val service = AssistantAccessibilityService.instance
                if (service == null) {
                    appendToChat("المساعد: محتاج صلاحية Accessibility الأول عشان أقدر أفتح تطبيقات")
                } else {
                    when (val result = service.openApp(action.target)) {
                        is AssistantAccessibilityService.OpenAppResult.Success ->
                            appendToChat("المساعد: فتحت ${action.target}")
                        is AssistantAccessibilityService.OpenAppResult.NotFound ->
                            appendToChat("المساعد: مش لاقي تطبيق اسمه \"${action.target}\" على الهاتف")
                    }
                }
            }
            "click_text" -> {
                val service = AssistantAccessibilityService.instance
                val done = service?.clickOnText(action.target) ?: false
                appendToChat(if (done) "المساعد: ضغطت على \"${action.target}\"" else "المساعد: مش لاقي \"${action.target}\" في الشاشة")
            }
            "type_text" -> {
                val service = AssistantAccessibilityService.instance
                val done = service?.typeText(action.value) ?: false
                appendToChat(if (done) "المساعد: كتبت النص" else "المساعد: مش لاقي حقل نص أكتب فيه")
            }
            else -> {
                // reply_text أو أي حاجة تانية - رد نصي عادي
                appendToChat("المساعد: ${action.value}")
            }
        }
    }

    private fun showAddInstructionDialog() {
        val input = EditText(this)
        AlertDialog.Builder(this)
            .setTitle("تعليمة دائمة جديدة")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val instruction = input.text.toString().trim()
                if (instruction.isNotEmpty()) {
                    EventRepository.addCustomInstruction(instruction)
                    appendToChat("تم حفظ التعليمة: $instruction")
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private var accessibilityWarningShown = false

    /**
     * بتحدّث حالة الصلاحيات من غير ما توجه المستخدم لحتة تانية بنفسها.
     * بتتنادى عند الفتح وعند الرجوع من الإعدادات (onResume) عشان تعرف
     * لو المستخدم فعّل الصلاحية فعلاً، وتخفي الزرار لو بقى مش محتاجه.
     */
    private fun checkPermissionsAndWarn() {
        if (AssistantAccessibilityService.instance == null && !accessibilityWarningShown) {
            appendToChat(
                "تنبيه: فعّل صلاحية Accessibility من الإعدادات عشان أقدر أتحكم في التطبيقات " +
                    "(Settings > Accessibility > Downloaded apps > Assistant)"
            )
            accessibilityWarningShown = true
        }

        val enabledListeners = Settings.Secure.getString(
            contentResolver, "enabled_notification_listeners"
        ) ?: ""
        val notificationAccessGranted = enabledListeners.contains(packageName)
        binding.btnEnableNotificationAccess.visibility =
            if (notificationAccessGranted) android.view.View.GONE else android.view.View.VISIBLE
    }

    private fun appendToChat(line: String) {
        chatLog.append(line).append("\n\n")
        binding.tvChatLog.text = chatLog.toString()
    }
}
