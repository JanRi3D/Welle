package me.ri3d.welle.net

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * The threads that receive. One is enough; the others are there so that a new station need not wait until
 * the one before has let go. Only the latest work counts: what still waits when something else comes never begins.
 */
internal class Loaders {
    private val waiting = AtomicReference<(() -> Unit)?>()

    private val threads = ThreadPoolExecutor(3, 3, 5, TimeUnit.SECONDS, LinkedBlockingQueue()) { work ->
        Thread(work, "Welle stream").apply { isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }

    fun start(work: () -> Unit) {
        if (waiting.getAndSet(work) == null) threads.execute { waiting.getAndSet(null)?.invoke() }
    }
}
