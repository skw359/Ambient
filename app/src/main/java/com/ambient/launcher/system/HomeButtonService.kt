package com.ambient.launcher.system

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.ambient.launcher.MainActivity

/**
 * Optional "Home button" support for Google TV, where the stock launcher declares its HOME intent
 * filter with a system-only priority so the Home key ignores the user's default-home choice.
 *
 * Off until the user enables it in Android's accessibility settings. It does not read screen
 * content (canRetrieveWindowContent=false), receives window events only from the stock launcher
 * package (see res/xml/home_button_service.xml), and only reacts to the Home key:
 *  - short Home press -> open Ambient;
 *  - long Home press  -> passed to the system panel (notifications/dashboard);
 *  - if the stock home screen appears another way (e.g. leaving an app with Back), Ambient is
 *    brought back in front.
 */
class HomeButtonService : AccessibilityService() {
    private var homeDown = false
    private var longHandled = false

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) {
                    homeDown = true
                    longHandled = false
                } else if (homeDown && !longHandled && (event.isLongPress || event.repeatCount >= 1)) {
                    longHandled = true
                    performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                }
            }
            KeyEvent.ACTION_UP -> {
                if (homeDown && !longHandled && !event.isCanceled) openAmbient()
                homeDown = false
            }
        }
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString().orEmpty()
        if (pkg == STOCK_LAUNCHER && cls.endsWith("HomeActivity")) openAmbient()
    }

    override fun onInterrupt() = Unit

    private fun openAmbient() {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setComponent(ComponentName(this, MainActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Log.w("AmbientHome", "Could not open Ambient", e)
        }
    }

    companion object {
        const val STOCK_LAUNCHER = "com.google.android.apps.tv.launcherx"

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            val me = ComponentName(context, HomeButtonService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** Whether this device's stock launcher outranks third-party home apps (Google TV). */
        fun isNeeded(context: Context): Boolean = runCatching {
            context.packageManager.getPackageInfo(STOCK_LAUNCHER, 0)
            true
        }.getOrDefault(false)
    }
}
