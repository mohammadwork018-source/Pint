package com.example.pindownloader

import android.app.DownloadManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale

class DownloadAdapter : RecyclerView.Adapter<DownloadAdapter.VH>() {
    private val items = ArrayList<DownloadItem>()

    fun submit(list: List<DownloadItem>) {
        items.clear(); items.addAll(list); notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_download, parent, false)
        return VH(v)
    }
    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])
    override fun getItemCount() = items.size

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvName: TextView = v.findViewById(R.id.tvName)
        val tvInfo: TextView = v.findViewById(R.id.tvInfo)
        val progress: ProgressBar = v.findViewById(R.id.progress)

        fun bind(item: DownloadItem) {
            tvName.text = item.name
            val pct = if (item.total > 0) (item.done * 100 / item.total).toInt() else 0
            progress.progress = pct
            val sizeStr = formatSize(item.done) + " / " + (if (item.total > 0) formatSize(item.total) else "?")
            val statusStr = when (item.status) {
                DownloadManager.STATUS_SUCCESSFUL -> "مكتمل"
                DownloadManager.STATUS_FAILED -> "فشل"
                DownloadManager.STATUS_RUNNING -> "جاري ($pct%)"
                DownloadManager.STATUS_PAUSED -> "متوقف"
                else -> "بالانتظار"
            }
            tvInfo.text = "$statusStr • $sizeStr"
        }

        private fun formatSize(b: Long): String {
            if (b <= 0) return "0 B"
            val kb = b / 1024.0
            return when {
                kb < 1024 -> String.format(Locale.US, "%.1f KB", kb)
                kb < 1024 * 1024 -> String.format(Locale.US, "%.1f MB", kb / 1024)
                else -> String.format(Locale.US, "%.1f GB", kb / 1024 / 1024)
            }
        }
    }
}
