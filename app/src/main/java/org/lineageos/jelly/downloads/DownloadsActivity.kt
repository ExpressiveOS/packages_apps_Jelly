/*
 * SPDX-FileCopyrightText: 2026 Matt Evangelisti
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.jelly.downloads

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import org.lineageos.jelly.R

/**
 * Jelly's downloads: what is running, waiting, failed or done, with Cancel, Retry, Open and Delete.
 * Opened from the menu, and from the system's download notification (see [NotificationClickReceiver]).
 */
class DownloadsActivity : AppCompatActivity(R.layout.activity_downloads) {

    private val list by lazy { findViewById<RecyclerView>(R.id.downloadsListView) }
    private val empty by lazy { findViewById<View>(R.id.downloadsEmptyLayout) }
    private val toolbar by lazy { findViewById<Toolbar>(R.id.toolbar) }
    private val handler = Handler(Looper.getMainLooper())

    private val adapter by lazy {
        DownloadsAdapter(
            onAction = ::onAction,
            onOpen = { Downloads.open(this, it) },
            onLongPress = ::confirmDelete,
        )
    }

    // The download manager does not report progress as it goes, so refresh while the screen is shown.
    private val refresher = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setSupportActionBar(toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            setDisplayShowHomeEnabled(true)
        }
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresher)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresher)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun refresh() {
        val items = Downloads.list(this)
        adapter.submit(items)
        empty.isVisible = items.isEmpty()
        list.isVisible = items.isNotEmpty()
    }

    private fun onAction(item: DownloadItem) {
        when {
            item.isActive -> Downloads.cancel(this, item.id)
            item.status == DownloadManager.STATUS_FAILED -> {
                if (!Downloads.retry(this, item)) {
                    Snackbar.make(list, R.string.downloads_retry_failed, Snackbar.LENGTH_LONG).show()
                }
            }
        }
        refresh()
    }

    /** Finished and failed downloads can be deleted; that removes the file too, so ask first. */
    private fun confirmDelete(item: DownloadItem) {
        if (item.isActive) return
        AlertDialog.Builder(this)
            .setTitle(R.string.downloads_delete_title)
            .setMessage(getString(R.string.downloads_delete_message, item.title))
            .setPositiveButton(R.string.downloads_delete) { _, _ ->
                Downloads.cancel(this, item.id)
                refresh()
            }
            .setNegativeButton(R.string.dismiss, null)
            .show()
    }

    private companion object {
        const val REFRESH_MS = 1_000L
    }
}

/**
 * Tapping a running download's notification makes the download manager tell the app that started
 * it, and lets it open a screen. Jelly opens its downloads.
 */
class NotificationClickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_NOTIFICATION_CLICKED) return
        context.startActivity(
            Intent(context, DownloadsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }
}
