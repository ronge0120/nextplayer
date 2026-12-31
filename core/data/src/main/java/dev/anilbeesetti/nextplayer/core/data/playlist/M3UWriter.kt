package dev.anilbeesetti.nextplayer.core.data.playlist

import dev.anilbeesetti.nextplayer.core.model.PlaylistRecord

/**
 * Serializes a stored playlist to the UTF-8 extended M3U format.
 * Item order and duplicate entries are intentionally preserved.
 */
object M3UWriter {

    fun write(playlist: PlaylistRecord): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#PLAYLIST:${playlist.name.toM3UValue()}")
        playlist.items.sortedBy { it.position }.forEach { item ->
            val attributes = buildList {
                item.title?.takeIf(String::isNotBlank)?.let {
                    add("""tvg-name="${it.toM3UAttribute()}"""")
                }
                item.tvgLogo?.takeIf(String::isNotBlank)?.let {
                    add("""tvg-logo="${it.toM3UAttribute()}"""")
                }
                item.groupTitle?.takeIf(String::isNotBlank)?.let {
                    add("""group-title="${it.toM3UAttribute()}"""")
                }
            }
            append("#EXTINF:")
            append(item.duration)
            if (attributes.isNotEmpty()) {
                append(' ')
                append(attributes.joinToString(" "))
            }
            append(',')
            appendLine(item.title?.toM3UValue().orEmpty())
            appendLine(item.uri)
        }
    }

    private fun String.toM3UAttribute(): String = replace(
        "\\",
        "\\\\",
    ).replace(
        "\"",
        "\\\"",
    ).replace(
        "\r",
        " ",
    ).replace(
        "\n",
        " ",
    )

    private fun String.toM3UValue(): String = replace(
        "\r",
        " ",
    ).replace(
        "\n",
        " ",
    )
}
