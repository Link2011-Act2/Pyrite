package jp.linkserver.pyrite.screen

import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test

class PreviewCacheTest {
    private val cache = PreviewCache<String>(limit = 3, budget = 30)
    private val outer = PreviewCache.Host()
    private val inner = PreviewCache.Host()

    private fun put(key: String, host: PreviewCache.Host = outer, bytes: Long = 10, pixels: String = key) {
        cache.navigate(host, "next", key, root = false, changedScreen = true)
        cache.reserve(host, key, bytes, Job())!!.finish(pixels)
    }

    private fun read(key: String, host: PreviewCache.Host = outer) =
        cache.pin(host, key)?.also { cache.release(host, key) }

    @Test fun accessAndReplacementPromoteEntries() {
        put("A"); put("B"); put("C")
        assertEquals("A", read("A"))
        put("D")
        assertNull(read("B"))
        put("C", pixels = "fresh")
        put("E")
        assertNull(read("A"))
        assertEquals("fresh", read("C"))
        assertEquals(30L, cache.bytes)
    }

    @Test fun currentParentsAcrossHostsOutrankNewerAncestors() {
        put("A", inner)
        put("A"); put("B"); put("C")
        assertNull(read("A"))
        assertEquals("A", read("A", inner))
        cache.clear(outer)
        assertEquals(1, cache.count)
        assertEquals(10L, cache.bytes)
    }

    @Test fun byteLimitIsSharedAndOversizedRequestsDoNotEvict() {
        put("A", bytes = 16)
        put("A", inner, bytes = 16)
        assertNull(read("A"))
        assertNull(cache.reserve(outer, "A", 31, Job()))
        assertEquals(16L, cache.bytes)
        assertEquals("A", read("A", inner))
    }

    @Test fun blockedBackPreservesLastParentAcrossStopButRootClearsHistory() {
        put("A"); put("B")
        cache.navigate(outer, "next", null, root = false, changedScreen = false)
        cache.stop(outer)
        assertNull(read("A"))
        assertEquals("B", read("B"))
        cache.navigate(outer, "A", null, root = true, changedScreen = true)
        assertEquals(0L, cache.bytes)
    }

    @Test fun uiHiddenKeepsOnlyMostRecentlyAccessedValidParent() {
        put("A"); put("B"); put("B", inner)
        read("B")
        cache.trim(background = false)
        assertEquals(1, cache.count)
        assertEquals("B", read("B"))
        assertNull(read("B", inner))
        cache.trim(background = true)
        assertEquals(0, cache.count)
    }

    @Test fun activeImageSurvivesEvictionButIsNotReusableAfterTrim() {
        put("A", bytes = 24)
        val preview = cache.pin(outer, "A")
        cache.navigate(inner, "X", "A", false, true)
        assertNull(cache.reserve(inner, "A", 8, Job()))
        cache.trim(background = true)
        assertEquals("A", preview)
        assertEquals(24L, cache.bytes)
        cache.release(outer, "A")
        assertNull(read("A"))
        assertEquals(0L, cache.bytes)
    }

    @Test fun delayedResultsCannotReplaceNewerPixelsEvenAfterRoundTrip() {
        cache.navigate(outer, "B", "A", false, true)
        val job = Job()
        val old = cache.reserve(outer, "A", 12, job)!!
        cache.navigate(outer, "A", null, true, true)
        put("A", pixels = "new")
        old.finish("stale")
        assertTrue(job.isCancelled)
        assertEquals("new", read("A"))
        assertEquals(10L, cache.bytes)
    }

    @Test fun reservationIsCountedAndCancelledByStopClearTrimOrReplacement() {
        cache.navigate(outer, "next", "A", false, true)
        for (action in listOf<() -> Unit>(
            { cache.stop(outer) }, { cache.clear(outer) }, { cache.trim(false) },
            { cache.trim(true) }, { cache.reserve(outer, "A", 5, Job())!!.finish(null) }
        )) {
            val job = Job()
            val capture = cache.reserve(outer, "A", 24, job)!!
            assertEquals(24L, cache.bytes)
            action()
            assertTrue(job.isCancelled)
            capture.finish("late")
            assertEquals(0L, cache.bytes)
            assertEquals(0, cache.count)
        }
    }
}
