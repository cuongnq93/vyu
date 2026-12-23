package io.github.cuongnq93.vyu.android.input

import android.os.Handler
import android.os.Looper
import io.github.cuongnq93.vyu.protocol.input.Scheduler

/** DeckKeys' clock on the main thread: a Handler of the main looper. */
object MainScheduler : Scheduler {
    private val handler = Handler(Looper.getMainLooper())
    override fun after(delayMs: Long, action: () -> Unit): () -> Unit {
        val r = Runnable(action)
        handler.postDelayed(r, delayMs)
        return { handler.removeCallbacks(r) }
    }
}
