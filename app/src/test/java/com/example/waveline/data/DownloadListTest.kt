package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadListTest {

    private fun item(id: Long, query: String = "song $id") = DownloadItem(id = id, title = query, query = query)
    private val two = DownloadList.add(emptyList(), listOf(item(1), item(2)))

    @Test fun theSameRequestIsNotQueuedTwice() {
        assertEquals(two, DownloadList.add(two, listOf(item(3, "song 1"))))
    }

    @Test fun aFailedOneIsReplacedByANewRequest() {
        val failed = DownloadList.edit(two, 1) { it.copy(state = DownloadState.Failed) }
        assertEquals(listOf(2L, 3L), DownloadList.add(failed, listOf(item(3, "song 1"))).map { it.id })
    }

    @Test fun cancellingDependsOnWhetherItStarted() {
        val running = DownloadList.edit(two, 1) { it.copy(state = DownloadState.Running) }
        val cancelled = DownloadList.cancel(DownloadList.cancel(running, 1), 2)
        assertEquals(listOf(DownloadState.Cancelling, DownloadState.Cancelled), cancelled.map { it.state })
    }

    @Test fun retryGoesToTheBackOfTheQueue() {
        val failed = DownloadList.edit(two, 1) { it.copy(state = DownloadState.Failed, message = "no") }
        val retried = DownloadList.retry(failed, 1)
        assertEquals(listOf(2L, 1L), retried.map { it.id })
        assertEquals(DownloadState.Waiting, retried.last().state)
        assertEquals("", retried.last().message)
        assertEquals(2L, DownloadList.next(retried)?.id)
    }
}
