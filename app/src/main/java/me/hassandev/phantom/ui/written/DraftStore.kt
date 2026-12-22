package me.hassandev.phantom.ui.written

import android.util.AtomicFile
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Text typed in the editor and not saved yet. [baseText] is the post as it was when editing began. */
@Serializable
data class UnsavedText(val postId: Long, val platform: String, val baseText: String, val text: String, val cursor: Int = text.length)

/**
 * Unsaved text by post, in a small file, so it outlives everything the app can go through: rotation,
 * the process being killed, or the app swiped away. Nothing here has been sent or queued.
 */
class DraftStore(file: File) {
    private val file = AtomicFile(file)
    private val state = MutableStateFlow(load())
    val all: StateFlow<Map<Long, UnsavedText>> = state.asStateFlow()

    operator fun get(postId: Long): UnsavedText? = state.value[postId]
    fun put(draft: UnsavedText) = change { it + (draft.postId to draft) }
    fun remove(postId: Long) = change { it - postId }
    fun clear() = change { emptyMap() }

    @Synchronized private fun change(edit: (Map<Long, UnsavedText>) -> Map<Long, UnsavedText>) {
        val new = edit(state.value)
        if (new == state.value) return
        state.value = new
        // A full disk shouldn't take the app down; the text is still in memory.
        val out = try { file.startWrite() } catch (_: IOException) { return }
        try {
            out.write(json.encodeToString(new.values.toList()).toByteArray())
            file.finishWrite(out)
        } catch (_: IOException) {
            file.failWrite(out)
        }
    }

    private fun load(): Map<Long, UnsavedText> =
        runCatching { json.decodeFromString<List<UnsavedText>>(file.readFully().decodeToString()).associateBy { it.postId } }.getOrDefault(emptyMap())

    companion object {
        /** The [UnsavedText.postId] of a post that isn't in the sheet yet. Room never gives a row this id. */
        const val NEW = 0L
        private val json = Json { ignoreUnknownKeys = true }
    }
}
