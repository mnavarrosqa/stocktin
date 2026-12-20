package app.stocktin.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElasticNavGeometryTest {
    private fun bounds(first: Float, second: Float) =
        elasticNavBounds(first, second, tabWidth = 64f, gap = 4f, count = 4)

    @Test fun stableIndicatorMatchesEveryTab() {
        repeat(4) { index ->
            val b = bounds(index.toFloat(), index.toFloat())
            assertEquals(index * 68f, b.start, 0.001f)
            assertEquals(64f, b.width, 0.001f)
            assertTrue(b.covers(index * 68f + 32f))
        }
    }

    @Test fun separatesEdgesAndStretchesInBothDirections() {
        val rightward = bounds(0.25f, 0.85f)
        val leftward = bounds(0.85f, 0.25f)
        assertTrue(rightward.width > 64f)
        assertEquals(rightward, leftward)
        assertTrue(rightward.start > 0f)
        assertTrue(rightward.end < 268f)
        assertFalse(rightward.covers(3 * 68f + 32f))
    }

    @Test fun rapidRetargetAndLongJumpStayInsideCapsule() {
        val positions = listOf(-0.2f, 0f, 0.3f, 1.5f, 2.8f, 3f, 3.3f)
        for (first in positions) for (second in positions) {
            val b = bounds(first, second)
            assertTrue(b.start >= 0f)
            assertTrue(b.end <= 268.001f)
            assertTrue(b.width >= 64f)
            assertTrue(b.width <= 112.001f)
        }
    }
}
