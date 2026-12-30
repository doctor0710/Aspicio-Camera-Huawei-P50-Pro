package com.fearmikey.camera.domain.model

import com.fearmikey.camera.domain.model.VideoStreamPolicy.FpsRange
import org.junit.Assert.assertEquals
import org.junit.Test

class UnlistedFps60Test {
    /** What the phone of issue #76 lists. */
    private val listed = listOf(FpsRange(12, 30), FpsRange(30, 30))
    private val fp6 = UnlistedFps60.resolutions("Fairphone", "FP6", "0")

    @Test
    fun theFairphone6RecordsSixtyAt1080pOnItsMainAndFrontCamera() {
        assertEquals(setOf(VideoResolution.RES_1080P), fp6)
        assertEquals(setOf(VideoResolution.RES_1080P), UnlistedFps60.resolutions("Fairphone", "FP6", "1"))
        assertEquals(emptySet<VideoResolution>(), UnlistedFps60.resolutions("Fairphone", "FP6", "2"))
        assertEquals(emptySet<VideoResolution>(), UnlistedFps60.resolutions("Fairphone", "FP5", "0"))
        assertEquals(emptySet<VideoResolution>(), UnlistedFps60.resolutions("Google", "FP6", "0"))
    }

    @Test
    fun sixtyIsAddedOnlyWhenAskedForAtThatResolution() {
        val at1080 = UnlistedFps60.ranges(listed, fp6, VideoResolution.RES_1080P, 60)
        assertEquals(FpsRange(60, 60), VideoStreamPolicy.choose(at1080, 60, null).range)
        assertEquals(listed, UnlistedFps60.ranges(listed, fp6, VideoResolution.RES_4K, 60))
        assertEquals(listed, UnlistedFps60.ranges(listed, fp6, VideoResolution.RES_1080P, 30))
        assertEquals(listed, UnlistedFps60.ranges(listed, fp6, VideoResolution.RES_1080P, null))
        assertEquals(listed, UnlistedFps60.ranges(listed, emptySet(), VideoResolution.RES_1080P, 60))
    }
}
