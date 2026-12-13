package com.example.consumptionbrake

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

class BrakeAccessibilityService : AccessibilityService() {
    private val ui = Handler(Looper.getMainLooper())
    private var overlay: FrameLayout? = null
    private var card: LinearLayout? = null
    private var launcherPkg: String? = null
    private var lastPkg: String? = null   // 직전 일반 앱 (결제 앱 제외)
    private var fgPkg: String? = null     // 직전 포그라운드 패키지
    private var payUntil = 0L             // 결제 경고 후 20초간 같은 결제로 봄
    private var depth = 0
    private var ctxApp = ""
    private var ctxType = ""
    private var ctxPkg = ""
    private val ignored = mutableSetOf("com.android.systemui", "com.google.android.gms")
    private val labels = HashMap<String, String>()

    override fun onServiceConnected() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        launcherPkg = packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        try {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList.forEach { ignored.add(it.packageName) }
        } catch (_: Exception) {}
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName || pkg in ignored) return
        Log.d("Brake", "pkg=$pkg class=${e.className} last=$lastPkg")

        val prevFg = fgPkg
        fgPkg = pkg
        if (overlay != null) { if (pkg != ctxPkg) hideOverlay() else return }

        val st = Store.state(this)
        val app = matchApp(st, pkg)
        if (app == null) { lastPkg = pkg; return }

        if (app.optString("type") == "game") {
            // 결제 화면을 띄우는 앱(스토어): 다른 앱 위에 떴을 때 경고. 경고 후 20초 동안만 중복 방지
            if (System.currentTimeMillis() < payUntil) return
            val over = lastPkg == null || lastPkg != launcherPkg
            if (over || st.optBoolean("testAlways")) show(st, app, pkg)
        } else {
            // 배달 앱: 새로 실행될 때 경고. "계속 이용" 후 1시간은 면제
            lastPkg = pkg
            if (prevFg == pkg) return
            val until = st.optJSONObject("pass")?.optLong(app.optString("name"), 0L) ?: 0L
            if (until > System.currentTimeMillis()) return
            show(st, app, pkg)
        }
    }

    private fun labelOf(pkg: String): String = labels.getOrPut(pkg) {
        try { packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString() } catch (_: Exception) { "" }
    }

    private fun matchApp(st: JSONObject, pkg: String): JSONObject? {
        val apps = st.optJSONArray("apps") ?: return null
        val label = labelOf(pkg)
        var loose: JSONObject? = null
        for (i in 0 until apps.length()) {
            val a = apps.getJSONObject(i)
            if (!a.optBoolean("enabled")) continue
            val p = a.optString("pkg")
            if (p.isNotEmpty()) { if (p == pkg) return a; continue }
            val n = a.optString("name")
            if (n.isEmpty() || label.isEmpty()) continue
            if (label.equals(n, true)) return a
            if (loose == null && label.contains(n, true)) loose = a
        }
        return loose
    }

    private fun findAlert(st: JSONObject, id: String): JSONObject? {
        val arr = st.optJSONArray("alerts") ?: return null
        for (i in 0 until arr.length()) {
            val a = arr.getJSONObject(i)
            if (a.optString("id") == id) return a
        }
        return null
    }

    private fun show(st: JSONObject, app: JSONObject, pkg: String) {
        val type = app.optString("type")
        val id = st.optJSONObject("active")?.optString(type, "") ?: ""
        val first = findAlert(st, id) ?: return
        ctxApp = app.optString("name"); ctxType = type; ctxPkg = pkg; depth = 0
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(20))
            background = GradientDrawable().apply { setColor(0xFF141927.toInt()); cornerRadius = dp(24).toFloat(); setStroke(dp(1), 0xFF4B5974.toInt()) }
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(0xE603050B.toInt()); isClickable = true
            addView(c, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply { setMargins(dp(24), 0, dp(24), 0) })
        }
        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).addView(root, params)
            overlay = root; card = c
        } catch (ex: Exception) { Log.e("Brake", "overlay 실패", ex); return }
        render(first)
    }

    /** 경고창 한 장을 그린다 (질문 흐름의 한 단계) */
    private fun render(al: JSONObject) {
        val c = card ?: return
        ui.removeCallbacksAndMessages(null)
        c.removeAllViews()
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun tv(t: String, size: Float, color: Int) = TextView(this).apply {
            text = t; textSize = size; setTextColor(color); gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(10))
        }
        c.addView(tv(if (ctxType == "game") "💳" else "⚠️", 36f, Color.WHITE))
        c.addView(tv(al.optString("title"), 22f, Color.WHITE))
        c.addView(tv(al.optString("text"), 15f, 0xFFB3BFD4.toInt()))
        for ((key, bg) in listOf("b1" to 0xFF3A465D.toInt(), "b2" to 0xFF8B5CF6.toInt())) {
            val b = al.optJSONObject(key) ?: continue
            val label = b.optString("label")
            val btn = Button(this)
            btn.text = label
            btn.setTextColor(Color.WHITE)
            btn.background = GradientDrawable().apply { setColor(bg); cornerRadius = dp(12).toFloat() }
            btn.setOnClickListener { act(al, b) }
            if (b.optString("action") == "continue") {   // "그래도 이용" 버튼은 3초 뒤 활성화
                btn.isEnabled = false; btn.alpha = 0.5f; btn.text = "$label (3)"
                var left = 3
                val tick = object : Runnable {
                    override fun run() {
                        left--
                        if (left > 0) { btn.text = "$label ($left)"; ui.postDelayed(this, 1000) }
                        else { btn.text = label; btn.isEnabled = true; btn.alpha = 1f }
                    }
                }
                ui.postDelayed(tick, 1000)
            }
            c.addView(btn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        }
    }

    private fun act(al: JSONObject, b: JSONObject) {
        when (b.optString("action")) {
            "close" -> { hideOverlay(); performGlobalAction(if (ctxType == "game") GLOBAL_ACTION_BACK else GLOBAL_ACTION_HOME) }
            "continue" -> {
                if (ctxType == "delivery") setPass(ctxApp) else payUntil = System.currentTimeMillis() + 20_000
                hideOverlay()
            }
            "goto" -> {
                val nx = findAlert(Store.state(this), b.optString("target"))
                depth++
                if (nx == null || depth > 10) hideOverlay() else render(nx)
            }
            "rethink" -> rethink(al)
        }
    }

    private fun rethink(al: JSONObject) {
        val c = card ?: return
        ui.removeCallbacksAndMessages(null)
        c.removeAllViews()
        val t = TextView(this)
        t.textSize = 22f; t.setTextColor(Color.WHITE); t.gravity = Gravity.CENTER; t.setPadding(0, 40, 0, 40)
        c.addView(t)
        var n = 5
        val tick = object : Runnable {
            override fun run() {
                if (n > 0) { t.text = "🤔\n잠시 숨을 고르세요\n$n"; n--; ui.postDelayed(this, 1000) } else render(al)
            }
        }
        tick.run()
    }

    private fun setPass(name: String) {
        val st = Store.state(this)
        val p = st.optJSONObject("pass") ?: JSONObject()
        p.put(name, System.currentTimeMillis() + 3_600_000L)
        st.put("pass", p)
        Store.save(this, st.toString())
    }

    private fun hideOverlay() {
        ui.removeCallbacksAndMessages(null)
        overlay?.let { try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } catch (_: Exception) {} }
        overlay = null; card = null
    }

    override fun onInterrupt() { hideOverlay() }
    override fun onDestroy() { hideOverlay(); super.onDestroy() }
}
