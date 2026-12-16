package io.github.devileyes.opticaldemo

import org.junit.Assert.assertEquals
import org.junit.Test

class RysminogTimelineTest {
    @Test fun spawnThenLoop() {
        val cases = mapOf(
            -1L to "09_spawn/000.png", 0L to "09_spawn/000.png",
            99L to "09_spawn/000.png", 100L to "09_spawn/001.png",
            2999L to "09_spawn/029.png", 3000L to "01_crawl/000.png",
            5999L to "01_crawl/029.png", 6000L to "01_crawl/000.png",
            9000L to "01_crawl/000.png"
        )
        cases.forEach { (t, expected) ->
            assertEquals("wp04/frames/$expected", RysminogTimeline.framePath(t))
        }
    }
}
