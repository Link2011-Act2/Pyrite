package jp.linkserver.pyrite.screen

import kotlinx.coroutines.Job

/**
 * Main-thread only. A host is an identity token, never a View or an Activity.
 * Budget full-size RGBA equivalents including pinned frames and in-flight captures.
 */
internal class PreviewCache<T : Any>(private val limit: Int, private val budget: Long) {
    class Host {
        internal var parent: Any? = null
    }

    private data class Slot(val owner: Host, val key: Any) {
        val preferred get() = owner.parent == key
    }

    private class Entry<T>(val value: T, val bytes: Long) {
        var pinned = false
        var discarded = false
    }

    private val images = LinkedHashMap<Slot, Entry<T>>(4, .75f, true)
    private val pending = mutableMapOf<Host, Capture>()
    val count get() = images.size
    var bytes = 0L
        private set

    /** The reservation itself is the generation token, including across A → B → A. */
    inner class Capture(
        internal val owner: Host,
        internal val key: Any,
        internal val size: Long,
        internal val job: Job
    ) {
        fun finish(value: T?) {
            if (pending[owner] !== this) return
            pending.remove(owner)
            if (value == null || !job.isActive || owner.parent != key) bytes -= size
            else images[Slot(owner, key)] = Entry(value, size)
        }
    }

    fun cancel(owner: Host) {
        val old = pending.remove(owner) ?: return
        bytes -= old.size
        old.job.cancel()
    }

    fun reserve(owner: Host, key: Any, size: Long, job: Job): Capture? {
        cancel(owner)
        if (size !in 1..budget || owner.parent != key) return null
        val slot = Slot(owner, key)
        discard { it == slot }
        if (images.containsKey(slot)) return null // Still in use by an animation.
        while (count + pending.size >= limit || bytes + size > budget) {
            val victim = images.entries.firstOrNull { !it.value.pinned && !it.key.preferred }
                ?: images.entries.firstOrNull { !it.value.pinned }
                ?: return null
            bytes -= victim.value.bytes
            images.remove(victim.key)
        }
        bytes += size
        return Capture(owner, key, size, job).also { pending[owner] = it }
    }

    /** Only navigation changes update recency. A temporary null parent is not a pop. */
    fun navigate(owner: Host, current: Any, parent: Any?, root: Boolean, changedScreen: Boolean) {
        cancel(owner)
        if (root) {
            clear(owner)
            owner.parent = null
            return
        }
        if (changedScreen) discard { it.owner == owner && it.key == current }
        if (changedScreen || parent != null) owner.parent = parent
        if (parent != null) images[Slot(owner, parent)] // promote on returning to a branch
    }

    fun pin(owner: Host, key: Any): T? {
        val entry = images[Slot(owner, key)] ?: return null
        if (entry.discarded || entry.pinned) return null
        entry.pinned = true
        return entry.value
    }

    fun release(owner: Host, key: Any) {
        val slot = Slot(owner, key)
        val entry = images[slot] ?: return
        entry.pinned = false
        if (entry.discarded) discard { it == slot }
    }

    fun stop(owner: Host) {
        cancel(owner)
        discard { it.owner == owner && !it.preferred }
    }

    fun clear(owner: Host) {
        cancel(owner)
        discard { it.owner == owner }
    }

    fun trim(background: Boolean) {
        pending.keys.toList().forEach(::cancel)
        val keep = if (background) null else images.entries.lastOrNull {
            it.key.preferred && !it.value.discarded
        }?.key
        discard { it != keep }
    }

    private inline fun discard(matches: (Slot) -> Boolean) {
        val iterator = images.entries.iterator()
        while (iterator.hasNext()) {
            val (slot, entry) = iterator.next()
            if (!matches(slot)) continue
            if (entry.pinned) entry.discarded = true
            else {
                bytes -= entry.bytes
                iterator.remove()
            }
        }
    }
}
