package com.grokplayer.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HiddenVideoScannerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun touch(path: String): File =
        File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText("x") }

    private fun found(): Set<String> =
        findHiddenVideos(tmp.root).map { it.relativeTo(tmp.root).invariantSeparatorsPath }.toSet()

    @Test
    fun listsOnlyVideosMediaStoreHides() {
        touch("DCIM/Camera/visible.mp4")
        touch("DCIM/.private/a.mp4")
        touch("DCIM/.private/deeper/b.mkv")
        touch("Movies/Secret/.nomedia")
        touch("Movies/Secret/c.mov")
        touch("Movies/Secret/sub/d.webm")
        touch("Download/.dotfile.mp4")
        touch("DCIM/.private/notes.txt")

        assertEquals(
            setOf(
                "DCIM/.private/a.mp4",
                "DCIM/.private/deeper/b.mkv",
                "Movies/Secret/c.mov",
                "Movies/Secret/sub/d.webm",
                "Download/.dotfile.mp4",
            ),
            found(),
        )
    }

    @Test
    fun skipsAppPrivateAndroidDirs() {
        touch("Android/data/com.app/.cache/e.mp4")
        touch("Android/obb/com.app/.x/f.mp4")
        touch("Android/media/com.whatsapp/.Statuses/g.mp4")

        assertEquals(setOf("Android/media/com.whatsapp/.Statuses/g.mp4"), found())
    }
    @Test
    fun cancelledWalkStopsBetweenFiles() {
        repeat(100) { touch(".hidden/$it.mp4") }
        var checks = 0
        try {
            findHiddenVideos(tmp.root, checkActive = {
                if (++checks == 8) throw kotlinx.coroutines.CancellationException("toggle off")
            })
            org.junit.Assert.fail("Cancelled scan must not complete")
        } catch (_: kotlinx.coroutines.CancellationException) {
            assertEquals(8, checks)
        }
    }

}
