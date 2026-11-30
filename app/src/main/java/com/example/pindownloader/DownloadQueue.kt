package com.example.pindownloader

data class DownloadBatchResult(
    val acceptedItems: List<Pair<String, String>>,
    val failedItems: List<Pair<String, String>>
) {
    val acceptedCount: Int get() = acceptedItems.size
    val failedCount: Int get() = failedItems.size
}

object DownloadQueue {
    /**
     * Android's DownloadManager owns the persistent system queue. We submit every
     * distinct discovered URL instead of keeping a small in-memory queue here.
     * Each accepted request survives process death and continues under Android.
     */
    fun enqueue(items: List<Pair<String, String>>): DownloadBatchResult {
        val accepted = ArrayList<Pair<String, String>>()
        val failed = ArrayList<Pair<String, String>>()
        val unique = items.distinctBy { it.first to it.second }

        unique.forEach { item ->
            val (url, type) = item
            if (Store.enqueueDownload(url, type) != null) {
                accepted.add(item)
            } else {
                failed.add(item)
            }
        }
        return DownloadBatchResult(accepted, failed)
    }
}
