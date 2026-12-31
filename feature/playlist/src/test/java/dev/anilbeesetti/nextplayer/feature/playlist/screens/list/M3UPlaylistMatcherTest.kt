package dev.anilbeesetti.nextplayer.feature.playlist.screens.list

import dev.anilbeesetti.nextplayer.core.model.M3UPlaylist
import dev.anilbeesetti.nextplayer.core.model.M3UPlaylistItem
import dev.anilbeesetti.nextplayer.core.model.Video
import org.junit.Assert.assertEquals
import org.junit.Test

class M3UPlaylistMatcherTest {

    @Test
    fun matchesByNameOnlyAndPreservesM3UOrderAndMetadata() {
        val playlist = M3UPlaylist(
            playlistName = "Imported",
            items = listOf(
                item(
                    uri = "old/path/second.mp4",
                    title = "Second",
                ),
                item(
                    uri = "old/path/first.mp4",
                    title = "First",
                    tvgLogo = "https://art.example/first.jpg",
                    groupTitle = "Favorites",
                ),
                item(
                    uri = "old/path/missing.mp4",
                    title = "Missing",
                ),
            ),
        )

        val matched = playlist.matchLocalVideos(
            videos = listOf(
                video(
                    uri = "content://local/first",
                    name = "First.mp4",
                ),
                video(
                    uri = "content://local/second",
                    name = "Second.mp4",
                ),
            ),
        )

        assertEquals(
            listOf(
                "content://local/second",
                "content://local/first",
            ),
            matched.items.map { it.uri },
        )
        assertEquals(
            listOf(
                "Second",
                "First",
            ),
            matched.items.map { it.title },
        )
        assertEquals(
            "https://art.example/first.jpg",
            matched.items[1].tvgLogo,
        )
        assertEquals(
            "Favorites",
            matched.items[1].groupTitle,
        )
        assertEquals(
            "Imported",
            matched.playlistName,
        )
    }

    @Test
    fun skipsAmbiguousNamesAndDoesNotUsePathAsAMatch() {
        val playlist = M3UPlaylist(
            playlistName = "Imported",
            items = listOf(
                item(
                    uri = "content://old/duplicate.mp4",
                    title = "Duplicate",
                ),
                item(
                    uri = "content://local/unique.mp4",
                    title = "Unique",
                ),
            ),
        )

        val matched = playlist.matchLocalVideos(
            videos = listOf(
                video(
                    uri = "content://one/duplicate",
                    name = "Duplicate.mp4",
                ),
                video(
                    uri = "content://two/duplicate",
                    name = "Duplicate.mp4",
                ),
                video(
                    uri = "content://different/unique",
                    name = "Different.mp4",
                ),
            ),
        )

        assertEquals(
            emptyList<String>(),
            matched.items.map { it.uri },
        )
    }

    @Test
    fun matchesFullFileNameWhenM3UTitleIncludesExtension() {
        val playlist = M3UPlaylist(
            playlistName = "Imported",
            items = listOf(
                item(
                    uri = "old/path/movie.mp4",
                    title = "Movie.mp4",
                ),
            ),
        )

        val matched = playlist.matchLocalVideos(
            videos = listOf(
                video(
                    uri = "content://local/movie",
                    name = "Movie.mp4",
                ),
            ),
        )

        assertEquals(
            listOf("content://local/movie"),
            matched.items.map { it.uri },
        )
    }

    private fun item(
        uri: String,
        title: String,
        tvgLogo: String? = null,
        groupTitle: String? = null,
    ) = M3UPlaylistItem(
        uri = uri,
        title = title,
        tvgLogo = tvgLogo,
        duration = 120,
        groupTitle = groupTitle,
    )

    private fun video(uri: String, name: String) = Video(
        id = uri.hashCode().toLong(),
        path = "/local/$name",
        uriString = uri,
        nameWithExtension = name,
        duration = 120_000,
        width = 1920,
        height = 1080,
        size = 1_000,
    )
}
