package com.plauto.waveline

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.RemoteViews
import java.io.File

/**
 * Compact Android home-screen media widget showing the current track's cover art, title/artist,
 * and Previous / Play-Pause / Next controls. Works on Android 7.0+ (API 24+).
 */
class WavelineWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val title = prefs.getString(KEY_TITLE, null)
        val artist = prefs.getString(KEY_ARTIST, null)
        val coverPath = prefs.getString(KEY_COVER, null)
        val isPlaying = prefs.getBoolean(KEY_PLAYING, false)
        val views = buildViews(context, title, artist, coverPath, isPlaying)
        appWidgetIds.forEach { appWidgetManager.updateAppWidget(it, views) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREV -> {
                val serviceIntent = Intent(context, PlaybackService::class.java).setAction(intent.action)
                val started = runCatching { context.startService(serviceIntent) }.isSuccess
                if (!started) {
                    val launch = Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    runCatching { context.startActivity(launch) }
                }
            }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.plauto.waveline.widget.PLAY_PAUSE"
        const val ACTION_NEXT = "com.plauto.waveline.widget.NEXT"
        const val ACTION_PREV = "com.plauto.waveline.widget.PREV"

        private const val PREFS_NAME = "waveline_widget"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_COVER = "cover"
        private const val KEY_PLAYING = "playing"

        fun updateAll(
            context: Context,
            title: String?,
            artist: String?,
            coverPath: String?,
            isPlaying: Boolean,
        ) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TITLE, title)
                .putString(KEY_ARTIST, artist)
                .putString(KEY_COVER, coverPath)
                .putBoolean(KEY_PLAYING, isPlaying)
                .apply()

            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WavelineWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = buildViews(context, title, artist, coverPath, isPlaying)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun buildViews(
            context: Context,
            title: String?,
            artist: String?,
            coverPath: String?,
            isPlaying: Boolean,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_waveline)
            views.setTextViewText(R.id.widget_title, title?.ifBlank { null } ?: context.getString(R.string.app_name))
            views.setTextViewText(
                R.id.widget_artist,
                artist?.ifBlank { null } ?: context.getString(R.string.widget_tap_to_play),
            )
            views.setImageViewResource(
                R.id.widget_play_pause,
                if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            )

            val bitmap = decodeCoverThumbnail(coverPath)
            if (bitmap != null) {
                views.setImageViewBitmap(R.id.widget_cover, bitmap)
            } else {
                views.setImageViewResource(R.id.widget_cover, R.mipmap.ic_launcher)
            }

            val openIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            views.setOnClickPendingIntent(R.id.widget_cover, openIntent)
            views.setOnClickPendingIntent(R.id.widget_text_area, openIntent)

            views.setOnClickPendingIntent(R.id.widget_prev, actionPendingIntent(context, ACTION_PREV, 1))
            views.setOnClickPendingIntent(R.id.widget_play_pause, actionPendingIntent(context, ACTION_PLAY_PAUSE, 2))
            views.setOnClickPendingIntent(R.id.widget_next, actionPendingIntent(context, ACTION_NEXT, 3))
            return views
        }

        private fun actionPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, WavelineWidgetProvider::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        private fun decodeCoverThumbnail(path: String?): Bitmap? {
            if (path.isNullOrBlank()) return null
            val file = File(path)
            if (!file.isFile) return null
            return runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                var sample = 1
                while (maxDim / sample > 240) sample *= 2
                BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }
}
