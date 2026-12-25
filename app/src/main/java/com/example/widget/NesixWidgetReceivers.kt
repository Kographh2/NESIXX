package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.NesixApplication
import com.example.R

object WidgetStateBridge {
    private const val PREFS = "nesix_widget_state"
    const val ACTION_WIDGET_CONTROL = "com.aistudio.nesix.krmvqa.WIDGET_ACTION"
    const val EXTRA_CMD = "cmd"
    const val CMD_TOGGLE = "toggle"
    const val CMD_NEXT = "next"
    const val CMD_PREV = "prev"

    data class Snapshot(
        val title: String,
        val artist: String,
        val playing: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val currentLyric: String,
        val nextLyric: String
    )

    fun updateAndBroadcast(
        context: Context,
        title: String,
        artist: String,
        playing: Boolean,
        positionMs: Long,
        durationMs: Long,
        currentLyric: String,
        nextLyric: String
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("title", title)
            .putString("artist", artist)
            .putBoolean("playing", playing)
            .putLong("positionMs", positionMs)
            .putLong("durationMs", durationMs)
            .putString("currentLyric", currentLyric)
            .putString("nextLyric", nextLyric)
            .apply()

        val manager = AppWidgetManager.getInstance(context)
        updateReceiver(context, manager, NesixCompactWidgetReceiver::class.java)
        updateReceiver(context, manager, NesixExpandedWidgetReceiver::class.java)
        updateReceiver(context, manager, NesixLyricsWidgetReceiver::class.java)
    }

    private fun updateReceiver(context: Context, manager: AppWidgetManager, cls: Class<*>) {
        val ids = manager.getAppWidgetIds(ComponentName(context, cls))
        if (ids.isNotEmpty()) {
            val intent = Intent(context, cls).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }
    }

    fun read(context: Context): Snapshot {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Snapshot(
            title = p.getString("title", "").orEmpty(),
            artist = p.getString("artist", "").orEmpty(),
            playing = p.getBoolean("playing", false),
            positionMs = p.getLong("positionMs", 0L),
            durationMs = p.getLong("durationMs", 0L),
            currentLyric = p.getString("currentLyric", "").orEmpty(),
            nextLyric = p.getString("nextLyric", "").orEmpty()
        )
    }

    fun handleCommand(context: Context, intent: Intent): Boolean {
        if (intent.action != ACTION_WIDGET_CONTROL) return false
        val app = context.applicationContext as? NesixApplication ?: return false
        val ctrl = app.container.playbackController
        when (intent.getStringExtra(EXTRA_CMD)) {
            CMD_TOGGLE -> ctrl.togglePlayPause()
            CMD_NEXT -> ctrl.skipNext()
            CMD_PREV -> ctrl.skipPrevious()
        }
        return true
    }

    fun openAppPendingIntent(context: Context): PendingIntent {
        return PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun controlPendingIntent(context: Context, cls: Class<*>, cmd: String, reqCode: Int): PendingIntent {
        val i = Intent(context, cls).apply {
            action = ACTION_WIDGET_CONTROL
            putExtra(EXTRA_CMD, cmd)
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}

class NesixCompactWidgetReceiver : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (WidgetStateBridge.handleCommand(context, intent)) return
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snap = WidgetStateBridge.read(context)
        for (id in appWidgetIds) {
            val rv = RemoteViews(context.packageName, R.layout.widget_compact)
            rv.setTextViewText(R.id.widget_title, snap.title.ifBlank { context.getString(R.string.widget_empty_title) })
            rv.setTextViewText(R.id.widget_artist, snap.artist.ifBlank { context.getString(R.string.widget_empty_subtitle) })
            rv.setImageViewResource(R.id.widget_play_btn, if (snap.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            rv.setOnClickPendingIntent(R.id.widget_root, WidgetStateBridge.openAppPendingIntent(context))
            rv.setOnClickPendingIntent(R.id.widget_play_btn, WidgetStateBridge.controlPendingIntent(context, javaClass, WidgetStateBridge.CMD_TOGGLE, 201))
            rv.setOnClickPendingIntent(R.id.widget_next_btn, WidgetStateBridge.controlPendingIntent(context, javaClass, WidgetStateBridge.CMD_NEXT, 202))
            appWidgetManager.updateAppWidget(id, rv)
        }
    }
}

class NesixExpandedWidgetReceiver : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (WidgetStateBridge.handleCommand(context, intent)) return
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snap = WidgetStateBridge.read(context)
        val pct = if (snap.durationMs > 0) ((snap.positionMs * 100) / snap.durationMs).toInt().coerceIn(0, 100) else 0
        for (id in appWidgetIds) {
            val rv = RemoteViews(context.packageName, R.layout.widget_expanded)
            rv.setTextViewText(R.id.widget_title, snap.title.ifBlank { context.getString(R.string.widget_empty_title) })
            rv.setTextViewText(R.id.widget_artist, snap.artist.ifBlank { context.getString(R.string.widget_empty_subtitle) })
            rv.setProgressBar(R.id.widget_progress, 100, pct, false)
            rv.setImageViewResource(R.id.widget_play_btn, if (snap.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            rv.setOnClickPendingIntent(R.id.widget_root, WidgetStateBridge.openAppPendingIntent(context))
            rv.setOnClickPendingIntent(R.id.widget_prev_btn, WidgetStateBridge.controlPendingIntent(context, javaClass, WidgetStateBridge.CMD_PREV, 301))
            rv.setOnClickPendingIntent(R.id.widget_play_btn, WidgetStateBridge.controlPendingIntent(context, javaClass, WidgetStateBridge.CMD_TOGGLE, 302))
            rv.setOnClickPendingIntent(R.id.widget_next_btn, WidgetStateBridge.controlPendingIntent(context, javaClass, WidgetStateBridge.CMD_NEXT, 303))
            appWidgetManager.updateAppWidget(id, rv)
        }
    }
}

class NesixLyricsWidgetReceiver : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (WidgetStateBridge.handleCommand(context, intent)) return
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snap = WidgetStateBridge.read(context)
        for (id in appWidgetIds) {
            val rv = RemoteViews(context.packageName, R.layout.widget_lyrics)
            rv.setTextViewText(R.id.widget_lyric_title, snap.title.ifBlank { context.getString(R.string.app_name) })
            rv.setTextViewText(
                R.id.widget_lyric_current,
                snap.currentLyric.ifBlank { context.getString(R.string.lyrics_not_available) }
            )
            rv.setTextViewText(R.id.widget_lyric_next, snap.nextLyric)
            rv.setOnClickPendingIntent(R.id.widget_root, WidgetStateBridge.openAppPendingIntent(context))
            appWidgetManager.updateAppWidget(id, rv)
        }
    }
}
