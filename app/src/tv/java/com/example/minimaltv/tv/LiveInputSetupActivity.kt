package com.example.minimaltv.tv

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.minimaltv.R
import com.example.minimaltv.data.local.AppDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LiveInputSetupActivity : AppCompatActivity() {
    private val db by lazy { AppDatabase.getDatabase(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        lifecycleScope.launch {
            val playlists = db.playlistDao().getAllPlaylists().first()
            val names = playlists.map { it.name } + getString(R.string.tv_live_remove)
            AlertDialog.Builder(this@LiveInputSetupActivity)
                .setTitle(R.string.tv_live_input_label)
                .setItems(names.toTypedArray()) { _, index ->
                    val picked = playlists.getOrNull(index)
                    val question = if (picked == null) getString(R.string.tv_live_remove_confirm)
                    else getString(R.string.tv_live_export_confirm, picked.name)
                    AlertDialog.Builder(this@LiveInputSetupActivity)
                        .setMessage(question)
                        .setOnCancelListener { finish() }
                        .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
                        .setPositiveButton(android.R.string.ok) { _, _ -> updateInput(picked?.id) }
                        .show()
                }
                .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
                .setOnCancelListener { finish() }
                .show()
        }
    }

    private fun updateInput(playlistId: String?) = lifecycleScope.launch {
        try {
            val count = withContext(Dispatchers.IO) {
                val rows = playlistId?.let { db.channelDao().getPlaylistSnapshot(it) }.orEmpty()
                    .filter(LiveInputChannels::isPlayable)
                    .distinctBy { it.id }
                when {
                    playlistId != null && rows.isEmpty() -> -1
                    rows.size > LiveInputChannels.MAX_CHANNELS -> -2
                    else -> {
                        LiveInputChannels(this@LiveInputSetupActivity).synchronize(rows)
                        rows.size
                    }
                }
            }
            when (count) {
                -1 -> Toast.makeText(this@LiveInputSetupActivity, R.string.tv_live_empty, Toast.LENGTH_LONG).show()
                -2 -> Toast.makeText(this@LiveInputSetupActivity, getString(R.string.tv_live_limit, LiveInputChannels.MAX_CHANNELS), Toast.LENGTH_LONG).show()
                else -> {
                    Toast.makeText(this@LiveInputSetupActivity, getString(R.string.tv_live_synced, count), Toast.LENGTH_LONG).show()
                    setResult(RESULT_OK)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Toast.makeText(this@LiveInputSetupActivity, R.string.tv_live_error, Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
