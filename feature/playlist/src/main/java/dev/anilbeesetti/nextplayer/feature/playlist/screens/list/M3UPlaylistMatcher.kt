package dev.anilbeesetti.nextplayer.feature.playlist.screens.list

import dev.anilbeesetti.nextplayer.core.model.M3UPlaylist
import dev.anilbeesetti.nextplayer.core.model.Video

/**
 * Re-links M3U entries to videos in the local library by filename only.
 *
 * A match must be unique. Entries with no match or an ambiguous duplicate name are omitted.
 * The original M3U order and metadata are retained for every matched entry.
 */
internal fun M3UPlaylist.matchLocalVideos(videos: List<Video>): M3UPlaylist {
    val videosByName = videos
        .flatMap { video ->
            listOf(
                video.displayName to video,
                video.nameWithExtension to video,
            )
        }
        .groupBy(
            keySelector = { it.first },
            valueTransform = { it.second },
        )

    val matchedItems = items.mapNotNull { item ->
        val title = item.title?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        val matches = videosByName[title].orEmpty().distinctBy { it.uriString }
        val video = matches.singleOrNull() ?: return@mapNotNull null
        item.copy(uri = video.uriString)
    }

    return copy(items = matchedItems)
}
