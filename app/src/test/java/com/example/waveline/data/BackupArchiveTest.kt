package com.example.waveline.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupArchiveTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun song(music: File): Track {
        val audio = File(music, "Youtube-abc.m4a").apply { writeBytes(ByteArray(4_000) { it.toByte() }) }
        val cover = File(music, "Youtube-abc.cover").apply { writeText("picture") }
        return Track("Youtube-abc", "Title", "Artist", "Artist", "Album", 1_000, audio.path, cover.path, "url", 5)
    }

    private fun backup(): ByteArray {
        val music = tmp.newFolder("source")
        val lyrics = tmp.newFolder("sourceLyrics")
        File(lyrics, "Youtube-abc.json").writeText("""{"status":"found","plain":"la"}""")
        val data = UserData().toggleLike("Youtube-abc", 1)
        val out = ByteArrayOutputStream()
        BackupArchive.write(out, listOf(song(music)), data, lyrics)
        return out.toByteArray()
    }

    private fun read(bytes: ByteArray, staging: File, onPhone: Map<String, Track> = emptyMap()) =
        BackupArchive.read(ByteArrayInputStream(bytes), staging, onPhone)

    @Test fun restoresSongsFilesAndUserData() {
        val bytes = backup()
        val music = tmp.newFolder("music")
        val lyrics = tmp.newFolder("lyrics")
        val staged = read(bytes, File(music, ".import"))
        val installed = BackupArchive.install(staged, emptyMap(), music, lyrics)

        val track = installed.tracks.single()
        assertEquals("Title", track.title)
        assertEquals(4_000L, File(track.filePath).length())
        assertEquals("picture", File(track.coverPath!!).readText())
        assertEquals(true, File(lyrics, "Youtube-abc.json").isFile)
        assertEquals(setOf("Youtube-abc"), staged.userData.likedIds)
    }

    @Test fun aSongAlreadyOnThePhoneIsNotCopiedAgain() {
        val bytes = backup()
        val music = tmp.newFolder("music")
        val have = song(music)
        val staged = read(bytes, File(music, ".import"), mapOf(have.id to have))
        assertNull(staged.tracks.single().audio)
        assertEquals(emptyList<Track>(), BackupArchive.install(staged, mapOf(have.id to have), music, tmp.newFolder("l")).tracks)
    }

    @Test fun aCutOffFileIsRejectedAndCleanedUp() {
        val bytes = backup()
        val staging = File(tmp.newFolder("music"), ".import")
        for (length in listOf(10, bytes.size / 2, 3_000)) {
            assertThrows(BackupException::class.java) { read(bytes.copyOf(length), staging) }
            assertFalse(staging.exists())
        }
    }

    @Test fun otherFilesAndUnsafeNamesAreRejected() {
        val staging = File(tmp.newFolder("music"), ".import")
        assertThrows(BackupException::class.java) { read("hello".toByteArray(), staging) }

        val manifest = """{"format":"waveline-backup","version":1,"userData":{},
            "tracks":[{"id":"../evil","ext":"m4a","filePath":"x","size":1}]}"""
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use {
            it.putNextEntry(ZipEntry("waveline-backup.json"))
            it.write(manifest.toByteArray())
            it.closeEntry()
        }
        assertThrows(BackupException::class.java) { read(out.toByteArray(), staging) }
        assertFalse(staging.exists())
    }
}
