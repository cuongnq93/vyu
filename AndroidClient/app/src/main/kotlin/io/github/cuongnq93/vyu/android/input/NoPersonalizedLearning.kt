package io.github.cuongnq93.vyu.android.input

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/** What this app asks of every input method it talks to (the security review of 2026-11-08, I3). */
object ImeFlags {
    /**
     * [imeOptions] with IME_FLAG_NO_PERSONALIZED_LEARNING: the keyboard keeps no record of what is
     * typed (an address, a pairing code, or what goes to the Mac) to learn from or to suggest later.
     */
    fun noLearning(imeOptions: Int): Int = imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING

    /**
     * KeyboardSink's: no full-screen editor, no action key, and nothing learned from what is typed,
     * which goes to the Mac (its passwords among the rest).
     */
    val KEYBOARD_SINK: Int = noLearning(EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE)
}

/**
 * The text fields in [content] ask the keyboard not to learn from what is typed in them ([ImeFlags]).
 * Compose's KeyboardOptions cannot set an imeOptions flag (its PlatformImeOptions carries only
 * privateImeOptions), so each field's request to the input method is wrapped, and the flag added to
 * the EditorInfo Compose has filled in.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NoPersonalizedLearning(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            val asked = object : PlatformTextInputMethodRequest {
                override fun createInputConnection(outAttributes: EditorInfo): InputConnection =
                    request.createInputConnection(outAttributes).also { outAttributes.imeOptions = ImeFlags.noLearning(outAttributes.imeOptions) }
            }
            nextHandler.startInputMethod(asked)
        },
        content = content,
    )
}
