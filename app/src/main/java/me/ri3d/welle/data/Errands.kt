package me.ri3d.welle.data

import android.os.Process
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * A thread for slow things such as files, which does them one after the other. It gives way to the
 * sound, and it goes away while there is nothing to do.
 */
internal fun errands(name: String): (() -> Unit) -> Unit {
    val pool = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, LinkedBlockingQueue()) { worker ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            worker.run()
        }, name)
    }
    pool.allowCoreThreadTimeOut(true)
    return { errand -> pool.execute(errand) }
}
