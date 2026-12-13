package com.example.minimaltv.update

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.example.minimaltv.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val PREFS = "release_updates"
private const val AUTO_ENABLED = "auto_enabled"
private const val LAST_ATTEMPT = "last_attempt"
private const val LAST_NOTIFIED = "last_notified"
private const val CHECK_INTERVAL = 24L * 60 * 60 * 1000

internal fun AppCompatActivity.checkForUpdateOnLaunch() {
    val client = ReleaseClient(applicationContext)
    if (client.target == null) return
    val prefs = getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    val previous = prefs.getLong(LAST_ATTEMPT, 0L)
    if (!prefs.getBoolean(AUTO_ENABLED, true) || now - previous in 0L until CHECK_INTERVAL) return
    prefs.edit().putLong(LAST_ATTEMPT, now).apply()
    lifecycleScope.launch {
        val update = try {
            withContext(Dispatchers.IO) { client.latest() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (update != null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            prefs.getString(LAST_NOTIFIED, null) != update.version) {
            prefs.edit().putString(LAST_NOTIFIED, update.version).apply()
            Toast.makeText(this@checkForUpdateOnLaunch, getString(R.string.release_update_toast, update.version), Toast.LENGTH_LONG).show()
        }
    }
}

class UpdateActivity : AppCompatActivity() {
    private val client by lazy { ReleaseClient(applicationContext) }
    private lateinit var status: TextView
    private lateinit var action: Button
    private lateinit var refresh: Button
    private var file: File? = null
    private var handoff = false
    private var busy = false
    private var asset: ReleaseAsset? = null
    private fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(36), dp(32), dp(36), dp(32))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(0xff0b1324.toInt())
            isFillViewport = true
            addView(panel)
        }
        fun label(text: CharSequence, size: Float) = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(Color.WHITE)
            gravity = Gravity.START
            setPadding(0, dp(8), 0, dp(12))
            panel.addView(this)
        }
        fun button(caption: Int, onClick: (View) -> Unit) = Button(this).apply {
            setText(caption)
            setOnClickListener(onClick)
            panel.addView(this, LinearLayout.LayoutParams(-2, -2))
        }
        label(getString(R.string.release_update_title), 26f)
        label(getString(R.string.release_update_current, client.installedVersion), 18f)
        status = label("", 18f).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        refresh = button(R.string.release_update_check) { checkLatest() }
        action = button(R.string.release_update_install) {
            val downloaded = file
            if (downloaded?.isFile == true) requestSystemInstall(downloaded)
            else asset?.let { download(it) }
        }.apply { isEnabled = false }
        val prefs = getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        panel.addView(Switch(this).apply {
            setText(R.string.release_update_auto)
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean(AUTO_ENABLED, true)
            setOnCheckedChangeListener { _, enabled -> prefs.edit().putBoolean(AUTO_ENABLED, enabled).apply() }
        }, LinearLayout.LayoutParams(-2, -2))
        button(android.R.string.cancel) { finish() }
        setContentView(scroll)
        if (client.target == null) {
            status.setText(R.string.release_update_unsupported)
            refresh.isEnabled = false
        } else {
            // Leave remote focus visible even while the initial read is in flight.
            refresh.requestFocus()
            checkLatest()
        }
    }

    private fun setBusy(value: Boolean) {
        busy = value
        refresh.isEnabled = !value
        action.isEnabled = !value && (file != null || asset != null)
    }

    private fun checkLatest() {
        if (busy || client.target == null) return
        setBusy(true)
        status.setText(R.string.release_update_checking)
        lifecycleScope.launch {
            try {
                asset = withContext(Dispatchers.IO) { client.latest() }
                if (!handoff) file?.delete()
                file = null
                handoff = false
                action.setText(R.string.release_update_install)
                val update = asset
                if (update == null) status.setText(R.string.release_update_latest)
                else status.text = getString(R.string.release_update_found, update.version)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status.setText(R.string.release_update_check_error)
            } finally {
                setBusy(false)
                if (asset != null) action.requestFocus() else refresh.requestFocus()
            }
        }
    }

    private fun download(update: ReleaseAsset) {
        if (busy) return
        setBusy(true)
        status.text = getString(R.string.release_update_progress, 0)
        lifecycleScope.launch {
            try {
                val ready = withContext(Dispatchers.IO) {
                    client.download(update) { percent ->
                        if (percent % 5 == 0) runOnUiThread {
                            if (busy && !isFinishing && !isDestroyed)
                                status.text = getString(R.string.release_update_progress, percent)
                        }
                    }
                }
                file = ready
                requestSystemInstall(ready)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status.setText(R.string.release_update_download_error)
            } finally {
                setBusy(false)
                if (file != null) action.requestFocus()
            }
        }
    }

    private fun requestSystemInstall(apk: File) {
        try {
            if (!packageManager.canRequestPackageInstalls()) {
                status.setText(R.string.release_update_allow_source)
                action.setText(R.string.release_update_continue)
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                return
            }
            val uri = FileProvider.getUriForFile(this, "$packageName.releasefiles", apk)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            @Suppress("DEPRECATION")
            val installer = packageManager.queryIntentActivities(
                intent, PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY
            ).firstOrNull()?.activityInfo ?: error("No system APK installer")
            intent.component = ComponentName(installer.packageName, installer.name)
            startActivity(intent)
            handoff = true
            status.setText(R.string.release_update_system_confirm)
        } catch (_: Exception) {
            status.setText(R.string.release_update_installer_error)
        }
    }

    override fun onDestroy() {
        if (!handoff) file?.delete()
        super.onDestroy()
    }
}
