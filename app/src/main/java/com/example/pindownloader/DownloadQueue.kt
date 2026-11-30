package com.example.pindownloader

object DownloadQueue {
    private val pending = mutableListOf<Pair<String, String>>()
    private val activeIds = mutableSetOf<Long>()
    private var maxConcurrent = 3
    private var onChanged: (() -> Unit)? = null

    fun attach() {
        maxConcurrent = Store.getConcurrency()
        tick()
    }

    fun enqueue(items: List<Pair<String, String>>) {
        pending.addAll(items)
        tick()
    }

    fun onComplete(id: Long) {
        activeIds.remove(id)
        tick()
    }

    fun setListener(l: (() -> Unit)?) { onChanged = l }
    fun pendingCount() = pending.size
    fun activeCount() = activeIds.size

    private fun tick() {
        while (activeIds.size < maxConcurrent && pending.isNotEmpty()) {
            val (url, type) = pending.removeAt(0)
            val id = Store.enqueueDownload(url, type) ?: continue
            activeIds.add(id)
        }
        onChanged?.invoke()
    }
}
