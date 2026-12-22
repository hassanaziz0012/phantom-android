package me.hassandev.phantom.ui.written

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.model.WrittenPost
import me.hassandev.phantom.data.sheet.sameText

/** Holds the text being edited. Rotation keeps this object; [drafts] covers everything harsher. */
class PostEditorViewModel(private val postId: Long, private val repo: PhantomRepository, private val drafts: DraftStore) : ViewModel() {
    val field = TextFieldState()
    var platform by mutableStateOf("LinkedIn")
    var ready by mutableStateOf(false)
        private set
    /** The post left the sheet while its text was being edited; saving adds the text as a new draft. */
    var gone by mutableStateOf(false)
        private set
    /** The text is in the edit queue: the screen can close. */
    var saved by mutableStateOf(false)
        private set
    private var baseText by mutableStateOf("")
    private var closed = false

    val isNew get() = postId == DraftStore.NEW
    val dirty by derivedStateOf { ready && !sameText(field.text.toString(), baseText) }
    val canSave by derivedStateOf { ready && field.text.isNotBlank() && (dirty || gone) }

    init { viewModelScope.launch { load() } }

    @OptIn(FlowPreview::class)
    private suspend fun load() {
        val post = currentPost()
        val kept = drafts[postId]
        baseText = kept?.baseText ?: post?.text.orEmpty()
        platform = post?.platform ?: kept?.platform ?: platform
        gone = !isNew && post == null
        val text = kept?.text ?: baseText
        field.setTextAndPlaceCursorAtEnd(text)
        // An existing post opens at its beginning, or where the user left off.
        field.edit { placeCursorBeforeCharAt((kept?.cursor ?: if (isNew) text.length else 0).coerceIn(0, length)) }
        field.undoState.clearHistory()
        ready = true
        snapshotFlow { Triple(field.text.toString(), field.selection, platform) }.debounce(300).collect { keep() }
    }

    private suspend fun currentPost(): WrittenPost? = if (isNew) null else repo.posts.first().firstOrNull { it.id == postId }

    /** Stores what's typed so far, or forgets it if nothing changed. */
    fun keep() {
        if (!ready || closed) return
        if (dirty) drafts.put(UnsavedText(postId, platform, baseText, field.text.toString(), field.selection.end)) else drafts.remove(postId)
    }

    /** True when the text is safely in the edit queue. False if there was nothing to do, or the post has [gone]. */
    suspend fun save(): Boolean {
        if (!canSave || closed) return false
        // In the file first, then all or nothing: rotating the phone cancels the caller halfway.
        keep()
        closed = true
        return withContext(NonCancellable) {
            try {
                val text = field.text.toString()
                if (isNew || gone) {
                    repo.addDraft(text, platform)
                } else {
                    val post = currentPost()
                    if (post == null) { gone = true; return@withContext false }
                    repo.setPostText(post.copy(text = baseText), text)
                }
                drafts.remove(postId)
                saved = true
                true
            } finally {
                if (!saved) closed = false
            }
        }
    }

    fun discard() {
        closed = true
        drafts.remove(postId)
    }
}
