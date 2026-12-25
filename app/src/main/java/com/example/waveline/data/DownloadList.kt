package com.example.waveline.data

enum class DownloadState { Waiting, Running, Cancelling, Done, Failed, Cancelled }

/** One song in the download queue. */
data class DownloadItem(
    val id: Long,
    val title: String,
    val subtitle: String = "",
    /** Link or search text. Empty for an imported song that still has to be matched. */
    val query: String,
    val state: DownloadState = DownloadState.Waiting,
    /** 0..1, or -1 while the size is unknown. */
    val progress: Float = -1f,
    val message: String = "",
    /** Set for songs of a playlist import. */
    val wanted: ImportTrack? = null,
    val playlistId: String? = null,
    val playlistName: String = "",
) {
    val pending: Boolean
        get() = state == DownloadState.Waiting || state == DownloadState.Running || state == DownloadState.Cancelling

    /** What is being fetched, to spot the same request twice. */
    val key: String get() = wanted?.let { "${it.url}|${it.title}|${it.artist}" } ?: query.trim()
}

/** The queue's rules, kept free of Android types so they can be unit tested. */
object DownloadList {
    fun next(items: List<DownloadItem>): DownloadItem? = items.firstOrNull { it.state == DownloadState.Waiting }

    /** Adds what isn't already on its way. A finished or failed entry for the same thing is replaced. */
    fun add(items: List<DownloadItem>, new: List<DownloadItem>): List<DownloadItem> {
        var list = items
        for (item in new) {
            fun same(other: DownloadItem) = other.key == item.key && other.playlistId == item.playlistId
            if (list.none { same(it) && it.pending }) list = list.filterNot { same(it) } + item
        }
        return list
    }

    /** A waiting song is cancelled at once; a running one once the transfer has stopped. */
    fun cancel(items: List<DownloadItem>, id: Long): List<DownloadItem> = edit(items, id) {
        when (it.state) {
            DownloadState.Waiting -> it.copy(state = DownloadState.Cancelled)
            DownloadState.Running -> it.copy(state = DownloadState.Cancelling)
            else -> it
        }
    }

    /** Puts a failed or cancelled song at the back of the queue. */
    fun retry(items: List<DownloadItem>, id: Long): List<DownloadItem> {
        val item = items.firstOrNull {
            it.id == id && (it.state == DownloadState.Failed || it.state == DownloadState.Cancelled)
        } ?: return items
        return items.filterNot { it.id == id } +
            item.copy(state = DownloadState.Waiting, progress = -1f, message = "")
    }

    fun edit(items: List<DownloadItem>, id: Long, change: (DownloadItem) -> DownloadItem): List<DownloadItem> =
        items.map { if (it.id == id) change(it) else it }
}
