package android.util

/** Android's class does nothing on the computer. This one keeps what it gets. */
open class LruCache<K : Any, V : Any>(@Suppress("UNUSED_PARAMETER") maxSize: Int) {
    private val values = HashMap<K, V>()

    protected open fun sizeOf(key: K, value: V) = 1
    operator fun get(key: K): V? = values[key]
    fun put(key: K, value: V): V? = values.put(key, value)
    fun remove(key: K): V? = values.remove(key)
    fun evictAll() = values.clear()
}
