package com.user.assistant.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * الخدمة دي بتسمح للمساعد يفتح تطبيقات وياخد أكشن جواها
 * (زي الضغط على زرار أو كتابة نص) من غير ما المستخدم يلمس الشاشة.
 *
 * ملاحظة مهمة: الخدمة دي ليها صلاحيات قوية جداً على الهاتف،
 * فلازم أي أمر جاي من الـ AI يتعمله validation قبل التنفيذ،
 * ومينفعش تتفذ أوامر من مصدر مش موثوق (زي نص جوه إشعار).
 */
class AssistantAccessibilityService : AccessibilityService() {

    companion object {
        // نسخة واحدة من الخدمة متاحة لباقي أجزاء التطبيق عشان نقدر ننفذ
        // أوامر عليها من MainActivity. لو null يبقى المستخدم لسه مفعلش الصلاحية.
        var instance: AssistantAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // ممكن نستخدم ده لمراقبة الشاشة الحالية لو احتجنا سياق إضافي
    }

    override fun onInterrupt() {}

    /**
     * أسماء شائعة بالعربي/الإنجليزي لأشهر التطبيقات، مربوطة بالـ package
     * name الحقيقي بتاعها. ده عشان الـ AI لما يرجع "افتح واتساب" أو
     * "open whatsapp" نقدر نلاقيله الـ package الصح، مش نفترض إن الاسم
     * الظاهر هو نفسه package name (ده غلط تماماً - WhatsApp مثلاً
     * package name بتاعها com.whatsapp مش "WhatsApp").
     */
    private val knownApps = mapOf(
        "whatsapp" to "com.whatsapp",
        "واتساب" to "com.whatsapp",
        "telegram" to "org.telegram.messenger",
        "تيليجرام" to "org.telegram.messenger",
        "instagram" to "com.instagram.android",
        "انستجرام" to "com.instagram.android",
        "facebook" to "com.facebook.katana",
        "فيسبوك" to "com.facebook.katana",
        "chrome" to "com.android.chrome",
        "كروم" to "com.android.chrome",
        "gmail" to "com.google.android.gm",
        "جيميل" to "com.google.android.gm",
        "youtube" to "com.google.android.youtube",
        "يوتيوب" to "com.google.android.youtube",
        "maps" to "com.google.android.apps.maps",
        "خرائط" to "com.google.android.apps.maps",
        "camera" to "com.android.camera",
        "كاميرا" to "com.android.camera",
        "settings" to "com.android.settings",
        "الإعدادات" to "com.android.settings",
        "phone" to "com.android.dialer",
        "تليفون" to "com.android.dialer"
    )

    sealed class OpenAppResult {
        data class Success(val resolvedLabel: String) : OpenAppResult()
        object NotFound : OpenAppResult()
    }

    /**
     * فتح تطبيق بناءً على اسمه الظاهر (زي "واتساب") أو الـ package name
     * بتاعه مباشرة. بيرجع نتيجة واضحة بدل ما يفشل بصمت لو التطبيق مش موجود.
     */
    fun openApp(nameOrPackage: String): OpenAppResult {
        val resolvedPackage = resolvePackageName(nameOrPackage) ?: return OpenAppResult.NotFound

        val launchIntent = packageManager.getLaunchIntentForPackage(resolvedPackage)
            ?: return OpenAppResult.NotFound

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launchIntent)
        return OpenAppResult.Success(resolvedPackage)
    }

    private fun resolvePackageName(input: String): String? {
        val trimmed = input.trim()

        // 1. لو هو أصلاً package name صحيح ومتثبت على الهاتف
        if (isPackageInstalled(trimmed)) return trimmed

        // 2. لو من ضمن الأسماء الشائعة المعروفة
        knownApps[trimmed.lowercase()]?.let { known ->
            if (isPackageInstalled(known)) return known
        }

        // 3. البحث بين أسماء التطبيقات المتثبتة فعلياً على الهاتف
        // (آخر حل، لأنه أبطأ، لكن بيغطي تطبيقات مش في القائمة فوق)
        val packages = packageManager.getInstalledApplications(0)
        return packages.firstOrNull { appInfo ->
            val label = packageManager.getApplicationLabel(appInfo).toString()
            label.equals(trimmed, ignoreCase = true) || label.contains(trimmed, ignoreCase = true)
        }?.packageName
    }

    private fun isPackageInstalled(packageName: String): Boolean =
        try {
            packageManager.getPackageInfo(packageName, 0)
            true
        } catch (e: Exception) {
            false
        }

    /** الضغط على عنصر في الشاشة بناءً على النص اللي عليه */
    fun clickOnText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findNodeByText(root, text) ?: return false
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /** كتابة نص في حقل إدخال معين (أول حقل نص موجود في الشاشة) */
    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findEditableNode(root) ?: return false
        val arguments = android.os.Bundle()
        arguments.putCharSequence(
            AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text
        )
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
    }

    /** تنفيذ ضغطة/سحب على إحداثيات معينة لو مفيش node واضح */
    fun performTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun findNodeByText(
        node: AccessibilityNodeInfo,
        text: String
    ): AccessibilityNodeInfo? {
        if (node.text?.toString()?.contains(text, ignoreCase = true) == true) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findNodeByText(child, text)?.let { return it }
        }
        return null
    }

    private fun findEditableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditableNode(child)?.let { return it }
        }
        return null
    }
}
