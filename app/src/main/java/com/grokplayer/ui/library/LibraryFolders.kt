package com.grokplayer.ui.library

import com.grokplayer.domain.VideoItem

internal fun normalizedFolderPath(relativePath: String, fallback: String): String =
    relativePath.split('/').filter { it.isNotBlank() }.joinToString("/")
        .ifBlank { fallback }

internal fun libraryFolderPath(item: VideoItem, unknown: String): String =
    folderPathForVolume(item.relativePath, item.storageVolume, folderLabel(item.bucketId, item.bucketDisplayName, unknown))

internal fun isWithinFolder(path: String, parent: String): Boolean =
    parent.isEmpty() || path == parent || path.startsWith("$parent/")

internal fun parentFolderPath(path: String): String = path.substringBeforeLast('/', "")

/** Only a direct child, so Movies/Travel/Jeju appears as Travel under Movies. */
internal fun directChildFolderPath(path: String, parent: String): String? {
    if (path == parent || !isWithinFolder(path, parent)) return null
    val prefix = if (parent.isEmpty()) "" else "$parent/"
    val child = path.removePrefix(prefix).substringBefore('/')
    return (prefix + child).takeIf { child.isNotEmpty() }
}

internal fun folderPathForVolume(relativePath: String, volume: String, fallback: String): String =
    "@${volume.ifBlank { "external_primary" }}/" + normalizedFolderPath(relativePath, fallback)

internal fun folderDisplayName(path: String, volumeLabels: Map<String, String>, unknown: String): String {
    val leaf = path.substringAfterLast('/')
    return if (path.startsWith('@') && '/' !in path) volumeLabels[path.drop(1)] ?: unknown else leaf
}
