/*
 * SPDX-FileCopyrightText: 2026 Matt Evangelisti
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.jelly.downloads

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.WebSettings
import android.widget.Toast
import org.lineageos.jelly.R

/** One of Jelly's downloads, as the system download manager reports it. */
data class DownloadItem(
    val id: Long,
    val title: String,
    val url: String,
    val mediaType: String?,
    val status: Int,
    val reason: Int,
    val bytesSoFar: Long,
    val totalBytes: Long,
    val lastModified: Long,
) {
    val isActive: Boolean
        get() = status == DownloadManager.STATUS_RUNNING ||
                status == DownloadManager.STATUS_PENDING ||
                status == DownloadManager.STATUS_PAUSED
}

/**
 * Starts, lists, cancels and retries Jelly's downloads through the system download manager, which
 * only reports the downloads of the app that asks.
 */
object Downloads {
    private const val TAG = "JellyDownloads"

    private fun manager(context: Context) = context.getSystemService(DownloadManager::class.java)

    /** Queues [url] for download as [fileName]. Returns the download's id, or null if it can't. */
    fun enqueue(context: Context, url: String, userAgent: String?, fileName: String): Long? {
        val request = try {
            DownloadManager.Request(Uri.parse(url))
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Cannot download non http or https scheme")
            return null
        }

        // Let this downloaded file be scanned by MediaScanner - so that it can
        // show up in Gallery app, for example.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            @Suppress("Deprecation")
            request.allowScanningByMediaScanner()
        }
        request.setNotificationVisibility(
            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
        )
        request.setTitle(fileName)
        request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        request.setMimeType(
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                MimeTypeMap.getFileExtensionFromUrl(url)
            )
        )
        userAgent?.let {
            request.addRequestHeader("User-Agent", it)
        }
        CookieManager.getInstance().getCookie(url)?.takeUnless { it.isEmpty() }?.let {
            request.addRequestHeader("Cookie", it)
        }
        return manager(context).enqueue(request)
    }

    /** Jelly's downloads, newest first. */
    fun list(context: Context): List<DownloadItem> {
        val items = mutableListOf<DownloadItem>()
        try {
            manager(context).query(DownloadManager.Query())?.use { cursor ->
                while (cursor.moveToNext()) {
                    items += cursor.toItem()
                }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't list downloads", e)
        }
        return items.sortedByDescending { it.lastModified }
    }

    /** A download of [url] that is still running, waiting or paused, if there is one. */
    fun activeFor(context: Context, url: String): DownloadItem? =
        list(context).firstOrNull { it.isActive && it.url == url }

    /** Stops a download and removes it, with whatever part of the file was downloaded. */
    fun cancel(context: Context, id: Long) {
        manager(context).remove(id)
    }

    /** Starts a failed download again from its address, then drops the failed entry. */
    fun retry(context: Context, item: DownloadItem): Boolean {
        val userAgent = try {
            WebSettings.getDefaultUserAgent(context)
        } catch (e: RuntimeException) {
            null
        }
        enqueue(context, item.url, userAgent, item.title) ?: return false
        manager(context).remove(item.id)
        return true
    }

    /** Opens a finished download in an app that can show it. */
    fun open(context: Context, item: DownloadItem) {
        val uri = manager(context).getUriForDownloadedFile(item.id)
        if (uri == null) {
            Toast.makeText(context, R.string.downloads_open_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, item.mediaType ?: manager(context).getMimeTypeForDownloadedFile(item.id))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, R.string.downloads_open_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun Cursor.toItem(): DownloadItem {
        fun str(column: String) = getString(getColumnIndexOrThrow(column))
        fun long(column: String) = getLong(getColumnIndexOrThrow(column))
        fun int(column: String) = getInt(getColumnIndexOrThrow(column))
        val url = str(DownloadManager.COLUMN_URI) ?: ""
        val title = str(DownloadManager.COLUMN_TITLE)?.takeIf { it.isNotBlank() }
            ?: Uri.parse(str(DownloadManager.COLUMN_LOCAL_URI) ?: url).lastPathSegment
            ?: url
        return DownloadItem(
            id = long(DownloadManager.COLUMN_ID),
            title = title,
            url = url,
            mediaType = str(DownloadManager.COLUMN_MEDIA_TYPE),
            status = int(DownloadManager.COLUMN_STATUS),
            reason = int(DownloadManager.COLUMN_REASON),
            bytesSoFar = long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
            totalBytes = long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES),
            lastModified = long(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP),
        )
    }
}
