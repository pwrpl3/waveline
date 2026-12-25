package com.example.waveline

import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.example.waveline.data.DownloadException
import com.example.waveline.data.Downloader
import java.io.FileNotFoundException

/**
 * Songs you haven't downloaded sit in the queue as `waveline-yt://video/<id>`. When the player opens
 * one (on its loading thread, never the UI thread) the audio is fetched into a temporary file.
 */
class StreamResolver(private val downloader: Downloader) : ResolvingDataSource.Resolver {

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val uri = dataSpec.uri
        if (uri.scheme != SCHEME) return dataSpec
        val videoId = uri.lastPathSegment ?: throw FileNotFoundException("Missing video id")
        val file = try {
            downloader.fetchForListening(videoId)
        } catch (e: DownloadException) {
            // FileNotFoundException is one the player does not retry.
            throw FileNotFoundException(e.message)
        }
        return dataSpec.buildUpon().setUri(Uri.fromFile(file)).build()
    }

    companion object {
        private const val SCHEME = "waveline-yt"

        fun uriFor(videoId: String): Uri = Uri.parse("$SCHEME://video/$videoId")
    }
}
