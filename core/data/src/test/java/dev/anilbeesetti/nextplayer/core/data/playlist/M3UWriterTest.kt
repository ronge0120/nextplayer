package dev.anilbeesetti.nextplayer.core.data.playlist

import dev.anilbeesetti.nextplayer.core.model.PlaylistItemRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistRecord
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import org.junit.Assert.assertEquals
import org.junit.Test

class M3UWriterTest {

    @Test
    fun writesPlaylistInPositionOrderAndPreservesDuplicateEntries() {
        val playlist = PlaylistRecord(
            id = 1,
            name = "Car Mix",
            type = PlaylistType.LOCAL,
            source = null,
            items = listOf(
                PlaylistItemRecord(
                    id = 2,
                    position = 1,
                    uri = "file:///music/b.mp3",
                ),
                PlaylistItemRecord(
                    id = 1,
                    position = 0,
                    uri = "file:///music/a.mp3",
                ),
                PlaylistItemRecord(
                    id = 3,
                    position = 2,
                    uri = "file:///music/a.mp3",
                ),
            ),
            lastRefreshedAt = null,
        )

        assertEquals(
            "#EXTM3U\n" +
                "#PLAYLIST:Car Mix\n" +
                "#EXTINF:-1,\n" +
                "file:///music/a.mp3\n" +
                "#EXTINF:-1,\n" +
                "file:///music/b.mp3\n" +
                "#EXTINF:-1,\n" +
                "file:///music/a.mp3\n",
            M3UWriter.write(playlist),
        )
    }

    @Test
    fun writesExtendedMetadata() {
        val playlist = PlaylistRecord(
            id = 1,
            name = "Favorites",
            type = PlaylistType.LOCAL,
            source = null,
            items = listOf(
                PlaylistItemRecord(
                    id = 1,
                    position = 0,
                    uri = "https://example.com/song.mp3",
                    title = "Song",
                    tvgLogo = "https://example.com/logo.png",
                    duration = 125,
                    groupTitle = "J-Pop",
                ),
            ),
            lastRefreshedAt = null,
        )

        assertEquals(
            "#EXTM3U\n" +
                "#PLAYLIST:Favorites\n" +
                "#EXTINF:125 tvg-name=\"Song\" " +
                "tvg-logo=\"https://example.com/logo.png\" " +
                "group-title=\"J-Pop\",Song\n" +
                "https://example.com/song.mp3\n",
            M3UWriter.write(playlist),
        )
    }
}
