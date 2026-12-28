/*
 * SPDX-FileCopyrightText: 2026 Matt Evangelisti
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.jelly.downloads

import android.app.DownloadManager
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import org.lineageos.jelly.R

class DownloadsAdapter(
    private val onAction: (DownloadItem) -> Unit,
    private val onOpen: (DownloadItem) -> Unit,
    private val onLongPress: (DownloadItem) -> Unit,
) : RecyclerView.Adapter<DownloadsAdapter.Holder>() {

    private var items: List<DownloadItem> = emptyList()

    init {
        setHasStableIds(true)
    }

    fun submit(newItems: List<DownloadItem>) {
        if (newItems == items) return
        items = newItems
        @Suppress("NotifyDataSetChanged") // a short list, refreshed once a second
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size

    override fun getItemId(position: Int) = items[position].id

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        LayoutInflater.from(parent.context).inflate(R.layout.item_download, parent, false)
    )

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val title = view.findViewById<TextView>(R.id.downloadTitle)
        private val summary = view.findViewById<TextView>(R.id.downloadSummary)
        private val progress = view.findViewById<LinearProgressIndicator>(R.id.downloadProgress)
        private val action = view.findViewById<MaterialButton>(R.id.downloadAction)

        fun bind(item: DownloadItem) {
            val context = itemView.context
            title.text = item.title
            summary.text = summaryOf(item)

            progress.isVisible = item.isActive
            if (item.isActive) {
                val known = item.totalBytes > 0
                progress.isIndeterminate = !known
                if (known) {
                    progress.max = 1000
                    progress.setProgressCompat((item.bytesSoFar * 1000 / item.totalBytes).toInt(), false)
                }
            }

            val label = when {
                item.isActive -> R.string.downloads_cancel
                item.status == DownloadManager.STATUS_FAILED -> R.string.downloads_retry
                else -> null
            }
            action.isVisible = label != null
            label?.let { action.setText(it) }
            action.setOnClickListener { onAction(item) }

            itemView.setOnClickListener {
                if (item.status == DownloadManager.STATUS_SUCCESSFUL) onOpen(item)
            }
            itemView.setOnLongClickListener {
                onLongPress(item)
                true
            }
            itemView.contentDescription = context.getString(
                R.string.downloads_item_description, item.title, summary.text
            )
        }

        private fun summaryOf(item: DownloadItem): String {
            val context = itemView.context
            val done = Formatter.formatShortFileSize(context, item.bytesSoFar)
            val total = Formatter.formatShortFileSize(context, item.totalBytes)
            return when (item.status) {
                DownloadManager.STATUS_RUNNING -> if (item.totalBytes > 0) {
                    context.getString(
                        R.string.downloads_status_running, done, total,
                        (item.bytesSoFar * 100 / item.totalBytes).toInt()
                    )
                } else {
                    context.getString(R.string.downloads_status_running_unknown, done)
                }
                DownloadManager.STATUS_PENDING -> context.getString(R.string.downloads_status_pending)
                DownloadManager.STATUS_PAUSED -> context.getString(
                    when (item.reason) {
                        DownloadManager.PAUSED_WAITING_FOR_NETWORK -> R.string.downloads_status_waiting_network
                        DownloadManager.PAUSED_QUEUED_FOR_WIFI -> R.string.downloads_status_waiting_wifi
                        DownloadManager.PAUSED_WAITING_TO_RETRY -> R.string.downloads_status_waiting_retry
                        else -> R.string.downloads_status_paused
                    }
                )
                DownloadManager.STATUS_FAILED -> context.getString(R.string.downloads_status_failed)
                DownloadManager.STATUS_SUCCESSFUL -> context.getString(
                    R.string.downloads_status_done, Formatter.formatShortFileSize(context, item.totalBytes)
                )
                else -> ""
            }
        }
    }
}
