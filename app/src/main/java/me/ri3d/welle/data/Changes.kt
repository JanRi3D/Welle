package me.ri3d.welle.data

/** Those who want to know when something changes. For the main thread. */
class Changes<T> {
    private val listeners = ArrayList<(T) -> Unit>()

    operator fun plusAssign(listener: (T) -> Unit) {
        listeners += listener
    }

    operator fun minusAssign(listener: (T) -> Unit) {
        listeners -= listener
    }

    fun tell(news: T) = listeners.toList().forEach { it(news) }
}
