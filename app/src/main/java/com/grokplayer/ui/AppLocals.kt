package com.grokplayer.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import com.grokplayer.data.UserPreferences
import com.grokplayer.data.VideoRepository
import com.grokplayer.domain.VideoItem

val LocalUserPreferences = staticCompositionLocalOf<UserPreferences> {
    error("UserPreferences is not provided")
}

val LocalVideoRepository = staticCompositionLocalOf<VideoRepository> {
    error("VideoRepository is not provided")
}

class QueueViewModel : ViewModel() {
    var items: List<VideoItem> = emptyList()
    var startIndex: Int = 0
    var pendingUri: android.net.Uri? = null
    var pendingTitle: String? = null
}

val LocalQueue = staticCompositionLocalOf<QueueViewModel> {
    error("QueueViewModel is not provided")
}
