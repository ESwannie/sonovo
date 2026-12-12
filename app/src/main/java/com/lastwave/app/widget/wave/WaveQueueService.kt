package com.lastwave.app.widget.wave

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.lastwave.app.R

/** Scrollable "up next" list for the queue widget; rows jump to that queue item. */
class WaveQueueService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(applicationContext)

    private class Factory(private val context: Context) : RemoteViewsFactory {
        private var tracks: List<WaveQueueTrack> = emptyList()

        override fun onDataSetChanged() {
            tracks = WaveWidgetState.read(context).nextTracks
        }

        override fun getCount() = tracks.size

        override fun getViewAt(position: Int): RemoteViews {
            val track = tracks.getOrNull(position)
                ?: return RemoteViews(context.packageName, R.layout.widget_wave_queue_row)
            return RemoteViews(context.packageName, R.layout.widget_wave_queue_row).apply {
                setTextViewText(R.id.wave_row_title, track.title)
                setTextViewText(R.id.wave_row_artist, track.artist)
                setOnClickFillInIntent(R.id.wave_row_root,
                    Intent().putExtra(WaveWidgetActions.EXTRA_TARGET, track.queueIndex.toString()))
            }
        }

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = (tracks.getOrNull(position)?.queueIndex ?: position).toLong()
        override fun hasStableIds() = true
        override fun onCreate() {}
        override fun onDestroy() {}
    }
}
