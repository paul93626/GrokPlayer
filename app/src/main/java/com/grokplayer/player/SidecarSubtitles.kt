package com.grokplayer.player

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File

private val SidecarExtensions = listOf("srt", "ass", "ssa", "vtt")

/**
 * The subtitle file saved next to a video ("Movie.srt", "Movie.ko.srt", ...), like other
 * players load automatically. Null when there is none or the app can't read the folder
 * (needs all-files access for non-media files on Android 11+).
 */
internal fun findSidecarSubtitle(context: Context, video: Uri): File? {
    val path = when (video.scheme) {
        "file" -> video.path
        "content" -> if (video.authority != MediaStore.AUTHORITY) {
            null
        } else {
            runCatching {
                context.contentResolver.query(video, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }.getOrNull()
        }
        else -> null
    } ?: return null
    val file = File(path)
    val siblings = file.parentFile?.list()?.toList() ?: return null
    val name = pickSidecar(file.name, siblings, java.util.Locale.getDefault().language) ?: return null
    return File(file.parentFile, name).takeIf { it.canRead() }
}

/** Siblings named "<video base>.[tag.]<ext>"; one tagged with [language] wins, then a plain one. */
internal fun pickSidecar(videoName: String, siblings: List<String>, language: String): String? {
    val base = videoName.substringBeforeLast('.')
    val matches = siblings.filter { name ->
        name.length > base.length + 1 &&
            name.startsWith("$base.", ignoreCase = true) &&
            name.substringAfterLast('.').lowercase() in SidecarExtensions
    }
    fun tag(name: String) = name.substring(base.length + 1).substringBeforeLast('.', "").lowercase()
    return matches.firstOrNull { language.isNotEmpty() && tag(it).startsWith(language.lowercase()) }
        ?: matches.firstOrNull { tag(it).isEmpty() }
        ?: matches.firstOrNull()
}
