@file:OptIn(UnstableApi::class)

package com.grokplayer.ui.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.grokplayer.data.createUserPreferences
import com.grokplayer.data.createVideoRepository
import com.grokplayer.player.PlayerEngine

class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = createUserPreferences(application)
    private val repository = createVideoRepository(application)
    val engine = PlayerEngine(
        application = application,
        preferences = preferences,
        repository = repository,
        scope = viewModelScope,
    )

    override fun onCleared() {
        engine.release()
        super.onCleared()
    }
}
