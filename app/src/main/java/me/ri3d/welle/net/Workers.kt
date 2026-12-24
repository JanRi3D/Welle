package me.ri3d.welle.net

import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Threads for slow work that must not disturb the sound: as many as needed, or at most [most], and then the rest waits.
 * They end when there is nothing left to do.
 */
internal fun workers(name: String, most: Int = Int.MAX_VALUE): Executor {
    val unlimited = most == Int.MAX_VALUE
    val pool = ThreadPoolExecutor(
        if (unlimited) 0 else most, most, 20, TimeUnit.SECONDS,
        if (unlimited) SynchronousQueue() else LinkedBlockingQueue(),
    ) { task -> Thread(task, name).apply { priority = Thread.NORM_PRIORITY - 1 } }
    pool.allowCoreThreadTimeOut(true)
    return pool
}
