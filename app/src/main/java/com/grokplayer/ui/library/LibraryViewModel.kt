package com.grokplayer.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grokplayer.domain.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class LibraryLoadState(
    val videos: List<VideoItem> = emptyList(),
    val loading: Boolean = false,
    val blocked: Boolean = false,
)

/** Entry-scoped memory cache: toggles change visibility, explicit refresh reloads storage. */
internal class LibraryViewModel(
    private val loadIndexed: suspend () -> List<VideoItem>,
    private val loadHidden: suspend (List<VideoItem>) -> List<VideoItem>,
) : ViewModel() {
    private val mutableState = MutableStateFlow(LibraryLoadState())
    val state = mutableState.asStateFlow()
    private var indexed: List<VideoItem>? = null
    private var hidden: List<VideoItem>? = null
    private var indexedStale = false
    private var hiddenStale = false
    private var job: Job? = null
    private var request = 0L

    fun invalidate() {
        indexedStale = true
        hiddenStale = true
    }

    fun stopLoading() {
        ++request
        job?.cancel()
        mutableState.value = mutableState.value.copy(loading = false)
    }

    fun load(granted: Boolean, showHidden: Boolean, hiddenAllowed: Boolean) {
        val current = ++request
        job?.cancel()
        if (!granted) {
            indexed = null
            hidden = null
            invalidate()
            mutableState.value = LibraryLoadState(blocked = true)
            return
        }
        if (!hiddenAllowed) hidden = null
        val includeHidden = showHidden && hiddenAllowed
        val cached = indexed
        val needsLoad = cached == null || indexedStale || (includeHidden && (hidden == null || hiddenStale))
        mutableState.value = LibraryLoadState(
            videos = if (includeHidden) cached.orEmpty() + hidden.orEmpty() else cached.orEmpty(),
            loading = needsLoad,
        )
        if (!needsLoad) return
        job = viewModelScope.launch {
            try {
                val base = indexed?.takeUnless { indexedStale } ?: loadIndexed()
                if (current != request) return@launch
                indexed = base
                indexedStale = false
                mutableState.value = LibraryLoadState(base, loading = includeHidden && (hidden == null || hiddenStale))
                if (includeHidden) {
                    val extra = hidden?.takeUnless { hiddenStale } ?: try {
                        loadHidden(base)
                    } catch (_: SecurityException) {
                        emptyList()
                    }
                    if (current != request) return@launch
                    hidden = extra
                    hiddenStale = false
                    mutableState.value = LibraryLoadState(base + extra)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                if (current == request) {
                    indexed = null
                    hidden = null
                    invalidate()
                    mutableState.value = LibraryLoadState(blocked = true)
                }
            }
        }
    }
}
