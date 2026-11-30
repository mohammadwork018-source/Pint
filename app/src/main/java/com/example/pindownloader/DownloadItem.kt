package com.example.pindownloader

data class DownloadItem(
    val id: Long,
    val name: String,
    val type: String,
    val status: Int,
    val total: Long,
    val done: Long
)
