package com.example.downloader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles Pause, Resume, and Cancel action buttons directly from the
 * Android notification shade for active online video downloads.
 */
class DownloadNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val downloadId = intent.getStringExtra(VideoDownloadManager.EXTRA_DOWNLOAD_ID) ?: return
        VideoDownloadManager.handleNotificationAction(
            context = context.applicationContext,
            action = action,
            downloadId = downloadId
        )
    }
}
