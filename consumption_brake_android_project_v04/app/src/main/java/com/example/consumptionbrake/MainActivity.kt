package com.example.consumptionbrake

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {
    private lateinit var web: WebView

    @Suppress("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.setBackgroundColor(0xFF090B12.toInt())
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.addJavascriptInterface(Bridge(), "Android")
        web.loadUrl("file:///android_asset/index.html")
        setContentView(web)
    }

    override fun onResume() {
        super.onResume()
        web.evaluateJavascript("window.onNativeResume&&window.onNativeResume()", null)
    }

    /** HTML(자바스크립트)에서 Android.함수() 로 부르는 기능들 */
    inner class Bridge {
        @JavascriptInterface fun saveState(j: String) { Store.save(this@MainActivity, j) }
        @JavascriptInterface fun loadState(): String = Store.raw(this@MainActivity)

        @JavascriptInterface fun status(): String {
            val list = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val pm = getSystemService(PowerManager::class.java)
            val perms = packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS).requestedPermissions
            return JSONObject()
                .put("accessibility", list?.contains(packageName) == true)
                .put("battery", pm.isIgnoringBatteryOptimizations(packageName))
                .put("internet", perms?.contains(Manifest.permission.INTERNET) == true)
                .toString()
        }

        @JavascriptInterface fun openAccessibility() = runOnUiThread { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        @JavascriptInterface fun openBattery() = runOnUiThread { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }

        @JavascriptInterface fun listApps(): String {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val arr = JSONArray()
            packageManager.queryIntentActivities(i, 0)
                .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
                .distinctBy { it.second }
                .sortedBy { it.first.lowercase() }
                .forEach { (n, p) -> if (p != packageName) arr.put(JSONObject().put("name", n).put("pkg", p)) }
            return arr.toString()
        }
    }
}
