package com.odakkilidi.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/**
 * Ön plandaki uygulamayı izler:
 *  1) Yasak saatlerde engelli uygulamaları ve tarayıcıdaki engelli siteleri kapatır.
 *  2) Her zaman (kaldırma izni günü hariç) Ayarlar'da bu uygulamayı kapatma/silme ekranlarını kapatır.
 *  3) Günlük limitli uygulama/sitelerde geçen süreyi sayar (5 sn'de bir, ekran açıkken), limit dolunca kapatır.
 */
class BlockService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastContentCheck = 0L
    private var lastBlockShown = 0L

    // Tarayıcıların adres çubuğu kimlikleri
    private val urlBars = mapOf(
        "com.android.chrome" to "com.android.chrome:id/url_bar",
        "com.chrome.beta" to "com.chrome.beta:id/url_bar",
        "com.chrome.dev" to "com.chrome.dev:id/url_bar",
        "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar",
        "com.brave.browser" to "com.brave.browser:id/url_bar",
        "com.opera.browser" to "com.opera.browser:id/url_field",
        "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view"
    )

    private fun isSettingsLike(pkg: String): Boolean =
        pkg.contains("settings") || pkg.contains("packageinstaller") ||
            pkg.contains("permissioncontroller") || pkg == "com.samsung.android.lool"

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        val isStateChange = e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED

        // --- Koruma: Ayarlar'da bu uygulamanın sayfası açılırsa kapat ---
        if (isSettingsLike(pkg)) {
            if (isStateChange && Store.guardActive(this)) {
                guardCheck()
                // Sayfa içeriği geç yüklenebilir, biraz sonra tekrar bak
                handler.postDelayed({ guardCheck() }, 400)
                handler.postDelayed({ guardCheck() }, 1200)
            }
            return
        }

        // İçerik değişimlerinde çok sık kontrol etme
        if (!isStateChange) {
            val now = SystemClock.uptimeMillis()
            if (now - lastContentCheck < 700) return
            lastContentCheck = now
        }

        val st = Store.blockState(this)
        if (st.apps.isEmpty() && st.sites.isEmpty() && st.words.isEmpty()) return

        st.apps[pkg]?.let { rule ->
            block("app", "a:$pkg", rule)
            return
        }

        val barId = urlBars[pkg] ?: return
        if (st.sites.isEmpty() && st.words.isEmpty()) return
        val url = readUrl(barId) ?: return
        val hit = st.sites.keys.firstOrNull { Rules.hostMatches(url, it) }
        if (hit != null) {
            block("site", "s:$hit", st.sites[hit] ?: "")
            return
        }
        // Yasaklı kelime: adreste ya da Google aramasında tek başına geçiyorsa
        if (st.words.isNotEmpty()) {
            val prepared = Rules.wordText(url)
            val w = st.words.keys.firstOrNull { Rules.containsWord(prepared, it) } ?: return
            block("word", "w:$w", st.words[w] ?: "")
        }
    }

    private fun readUrl(viewId: String): String? {
        val root = rootInActiveWindow ?: return null
        return try {
            val nodes = root.findAccessibilityNodeInfosByViewId(viewId)
            nodes.firstOrNull()?.text?.toString()
        } catch (e: Exception) {
            null
        }
    }

    private fun guardCheck() {
        if (!Store.guardActive(this)) return
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (!isSettingsLike(pkg)) return
        val name = getString(R.string.app_name)
        val found = try {
            root.findAccessibilityNodeInfosByText(name).isNotEmpty()
        } catch (e: Exception) {
            false
        }
        if (found) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            block("guard", "", "")
        }
    }

    private fun block(reason: String, target: String, rule: String) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        val now = SystemClock.uptimeMillis()
        if (now - lastBlockShown < 1500) return
        lastBlockShown = now
        val i = Intent(this, BlockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("reason", reason)
            .putExtra("target", target)
            .putExtra("rule", rule)
        try {
            startActivity(i)
        } catch (e: Exception) {
            // yoksay
        }
    }

    // ---------------- Günlük limit sayacı ----------------
    private var lastTick = 0L

    private val usageTick = object : Runnable {
        override fun run() {
            try { sampleUsage() } catch (e: Exception) { /* yoksay */ }
            handler.postDelayed(this, 5_000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        lastTick = SystemClock.elapsedRealtime()
        handler.postDelayed(usageTick, 5_000L)
    }

    override fun onDestroy() {
        handler.removeCallbacks(usageTick)
        super.onDestroy()
    }

    /** Öndeki uygulama/site limitliyse geçen süreyi ekle; limit dolduysa kapat. */
    private fun sampleUsage() {
        val now = SystemClock.elapsedRealtime()
        val dtMs = (now - lastTick).coerceIn(0L, 10_000L)
        lastTick = now
        val pm = getSystemService(android.content.Context.POWER_SERVICE) as PowerManager
        if (!pm.isInteractive) return                       // ekran kapalıyken sayma
        val limits = Store.todaysLimits(Store.active(this))
        if (limits.isEmpty()) return
        val fg = rootInActiveWindow?.packageName?.toString() ?: return
        if (fg == packageName) return

        var target: String? = null
        if (limits.any { fg in it.apps }) {
            target = "a:$fg"
        } else {
            val bar = urlBars[fg]
            if (bar != null && limits.any { it.sites.isNotEmpty() }) {
                val url = readUrl(bar)
                if (url != null) {
                    val site = limits.flatMap { it.sites }.firstOrNull { Rules.hostMatches(url, it) }
                    if (site != null) target = "s:$site"
                }
            }
        }
        val t = target ?: return
        Store.addUsage(this, t, (dtMs + 500) / 1000)

        // Limit doldu mu?
        val st = Store.blockState(this)
        if (t.startsWith("a:")) {
            st.apps[fg]?.let { block("app", t, it) }
        } else {
            val site = t.substring(2)
            st.sites[site]?.let { block("site", t, it) }
        }
    }

    override fun onInterrupt() {}
}
