package com.fearmikey.camera.domain.model

import com.fearmikey.camera.domain.model.VideoStreamPolicy.FpsRange
import com.fearmikey.camera.domain.model.VideoStreamPolicy.RecorderQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoStreamPolicyTest {

    private val pixelLike = listOf(
        FpsRange(15, 15), FpsRange(15, 24), FpsRange(24, 24), FpsRange(7, 30), FpsRange(15, 30),
        FpsRange(30, 30), FpsRange(15, 60), FpsRange(60, 60),
    )

    @Test
    fun autoPicksASteady30() {
        assertEquals(FpsRange(30, 30), VideoStreamPolicy.aeRange(pixelLike, null))
    }

    @Test
    fun autoWithoutAFixed30TakesTheTightestVariableRangeEndingAt30() {
        val ranges = listOf(FpsRange(7, 30), FpsRange(24, 30), FpsRange(15, 30), FpsRange(15, 15), FpsRange(30, 60))
        assertEquals(FpsRange(24, 30), VideoStreamPolicy.aeRange(ranges, null))
        // Nothing ends at 30: the camera keeps its own default.
        assertNull(VideoStreamPolicy.aeRange(listOf(FpsRange(15, 15), FpsRange(15, 24)), null))
        assertNull(VideoStreamPolicy.aeRange(emptyList(), null))
    }

    @Test
    fun fixedRatesArePinnedWhenListedElseAutosChoice() {
        assertEquals(FpsRange(60, 60), VideoStreamPolicy.aeRange(pixelLike, 60))
        assertEquals(FpsRange(30, 30), VideoStreamPolicy.aeRange(pixelLike, 30))
        val no60 = listOf(FpsRange(15, 30), FpsRange(30, 30))
        assertEquals(FpsRange(30, 30), VideoStreamPolicy.aeRange(no60, 60))
    }

    @Test
    fun streamsAllowComparesTheSlowestMinimumFrameDuration() {
        assertTrue(VideoStreamPolicy.streamsAllow(60, 16_666_666L))
        assertTrue(VideoStreamPolicy.streamsAllow(60, 16_666_667L))
        assertTrue(VideoStreamPolicy.streamsAllow(60, 16_700_000L))
        assertFalse(VideoStreamPolicy.streamsAllow(60, 33_333_333L))
        assertTrue(VideoStreamPolicy.streamsAllow(30, 33_333_333L))
        // Unknown durations don't block (the old AE-range-only behavior).
        assertTrue(VideoStreamPolicy.streamsAllow(60, null))
        assertTrue(VideoStreamPolicy.streamsAllow(60, 0L))
    }

    @Test
    fun sixtyIsPinnedOnlyWhenTheBoundStreamsCanDoIt() {
        assertEquals(FpsRange(60, 60), VideoStreamPolicy.choose(pixelLike, 60, 16_666_666L).range)
        val tooSlow = VideoStreamPolicy.choose(pixelLike, 60, 33_333_333L)
        assertEquals(FpsRange(30, 30), tooSlow.range)
        assertTrue(tooSlow.reason, tooSlow.reason.contains("max ~30 fps"))
        assertEquals(FpsRange(60, 60), VideoStreamPolicy.choose(pixelLike, 60, null).range)
    }

    @Test
    fun chooseCoversAutoThirtyAndMissingRanges() {
        assertEquals(FpsRange(30, 30), VideoStreamPolicy.choose(pixelLike, null, 33_333_333L).range)
        assertEquals(FpsRange(30, 30), VideoStreamPolicy.choose(pixelLike, 30, 33_333_333L).range)
        val no60 = VideoStreamPolicy.choose(listOf(FpsRange(15, 30), FpsRange(30, 30)), 60, 16_666_666L)
        assertEquals(FpsRange(30, 30), no60.range)
        assertTrue(no60.reason, no60.reason.contains("no (60, 60)"))
        assertNull(VideoStreamPolicy.choose(listOf(FpsRange(15, 15)), null, null).range)
    }

    @Test
    fun theRecorderIsToldOnlyARateAbove30ThatEveryStreamReaches() {
        val fast = 16_666_666L
        assertEquals(60, VideoStreamPolicy.recorderFps(pixelLike, 60, listOf(fast, fast, 16_700_000L)))
        // CameraX is at 30 on its own.
        assertNull(VideoStreamPolicy.recorderFps(pixelLike, null, listOf(fast, fast, fast)))
        assertNull(VideoStreamPolicy.recorderFps(pixelLike, 30, listOf(fast, fast, fast)))
        // One slow stream: CameraX would shrink it, or the video, to reach 60.
        assertNull(VideoStreamPolicy.recorderFps(pixelLike, 60, listOf(33_333_333L, fast, fast)))
        assertNull(VideoStreamPolicy.recorderFps(pixelLike, 60, listOf(fast, 33_333_333L, fast)))
        // 59 fps after CameraX's rounding.
        assertNull(VideoStreamPolicy.recorderFps(pixelLike, 60, listOf(fast, fast, 16_900_000L)))
        assertNull(VideoStreamPolicy.recorderFps(pixelLike, 60, listOf(fast, null, fast)))
        assertNull(VideoStreamPolicy.recorderFps(pixelLike, 60, listOf(fast, 0L, fast)))
        // The Fairphone of issue #76 lists nothing above 30.
        assertNull(VideoStreamPolicy.recorderFps(listOf(FpsRange(12, 30), FpsRange(30, 30)), 60, listOf(fast, fast, fast)))
    }

    @Test
    fun previewSizeIsTheSmallestLargeEnoughOneInTheChosenShape() {
        val sizes = listOf(1920 to 1440, 1920 to 1080, 1280 to 960, 1280 to 720, 640 to 480)
        assertEquals(1280 to 960, VideoStreamPolicy.previewSize(sizes, AspectRatio.RATIO_4_3))
        assertEquals(1280 to 960, VideoStreamPolicy.previewSize(sizes, AspectRatio.RATIO_FULL))
        assertEquals(1280 to 720, VideoStreamPolicy.previewSize(sizes, AspectRatio.RATIO_16_9))
        // What the emulator's camera has, and what CameraX picked there.
        assertEquals(1024 to 768, VideoStreamPolicy.previewSize(listOf(1856 to 1392, 1280 to 720, 1024 to 768, 640 to 480), AspectRatio.RATIO_4_3))
        assertNull(VideoStreamPolicy.previewSize(listOf(1280 to 720), AspectRatio.RATIO_4_3))
    }

    @Test
    fun at60TheViewfinderTurns16By9WhereOnlyThatReachesIt() {
        // Pixel 10 Pro XL, main camera.
        val pixel = listOf(
            LensVideoStream(1920, 1440, 33_333_333), LensVideoStream(1920, 1080, 16_666_666),
            LensVideoStream(1280, 960, 33_333_333), LensVideoStream(1280, 720, 16_666_666),
        )
        fun shape(chosen: AspectRatio, fps: Int?, sizes: List<LensVideoStream> = pixel, recorderNs: Long? = 16_666_666) =
            VideoStreamPolicy.videoViewfinderShape(chosen, fps, sizes, recorderNs)
        assertEquals(AspectRatio.RATIO_16_9, shape(AspectRatio.RATIO_4_3, 60))
        assertEquals(AspectRatio.RATIO_16_9, shape(AspectRatio.RATIO_FULL, 60))
        // 30 and Auto keep the chosen shape, as does a camera that does 4:3 at 60.
        assertEquals(AspectRatio.RATIO_4_3, shape(AspectRatio.RATIO_4_3, 30))
        assertEquals(AspectRatio.RATIO_4_3, shape(AspectRatio.RATIO_4_3, null))
        assertEquals(AspectRatio.RATIO_4_3, shape(AspectRatio.RATIO_4_3, 60, pixel.map { it.copy(minFrameDurationNs = 16_666_666) }))
        // No gain: nothing here does 60, or the recorder doesn't.
        assertEquals(AspectRatio.RATIO_4_3, shape(AspectRatio.RATIO_4_3, 60, pixel.map { it.copy(minFrameDurationNs = 33_333_333) }))
        assertEquals(AspectRatio.RATIO_4_3, shape(AspectRatio.RATIO_4_3, 60, recorderNs = 33_333_333))
    }

    @Test
    fun snapshotSizeIsTheNextSmaller16By9SizeElseTheNextLarger() {
        val sizes = listOf(4000 to 3000, 3840 to 2160, 1856 to 1392, 1280 to 720)
        assertEquals(3840 to 2160, VideoStreamPolicy.snapshotSize(sizes, VideoResolution.RES_4K))
        assertEquals(1280 to 720, VideoStreamPolicy.snapshotSize(sizes, VideoResolution.RES_1080P))
        assertEquals(3840 to 2160, VideoStreamPolicy.snapshotSize(listOf(3840 to 2160), VideoResolution.RES_1080P))
        assertNull(VideoStreamPolicy.snapshotSize(listOf(640 to 480), VideoResolution.RES_1080P))
    }

    @Test
    fun sixtyFpsIsOfferedOnlyWhereTheCameraRecordsIt() {
        val fhd = LensVideoStream(1920, 1080, 16_666_666L)
        val slow4k = LensVideoStream(3840, 2160, 33_333_333L)
        assertEquals(setOf(VideoResolution.RES_1080P), VideoStreamPolicy.fps60Resolutions(pixelLike, listOf(slow4k, fhd)))
        assertEquals(
            VideoResolution.entries.toSet(),
            VideoStreamPolicy.fps60Resolutions(pixelLike, listOf(LensVideoStream(3840, 2160, 16_666_666L), fhd)),
        )
        // The Fairphone of issue #76: nothing above 30, even if a size were fast enough.
        val fairphone = listOf(FpsRange(12, 30), FpsRange(30, 30))
        assertEquals(emptySet<VideoResolution>(), VideoStreamPolicy.fps60Resolutions(fairphone, listOf(fhd)))
    }

    @Test
    fun aStored60ShowsAs30WhereItIsNotOffered() {
        assertEquals(listOf(VideoFrameRate.AUTO, VideoFrameRate.FPS_30), VideoStreamPolicy.frameRates(offers60 = false))
        assertEquals(VideoFrameRate.entries, VideoStreamPolicy.frameRates(offers60 = true))
        assertEquals(VideoFrameRate.FPS_30, VideoStreamPolicy.shownFrameRate(VideoFrameRate.FPS_60, offers60 = false))
        assertEquals(VideoFrameRate.FPS_60, VideoStreamPolicy.shownFrameRate(VideoFrameRate.FPS_60, offers60 = true))
        assertEquals(VideoFrameRate.AUTO, VideoStreamPolicy.shownFrameRate(VideoFrameRate.AUTO, offers60 = false))
        // Unknown support doesn't take the choice away.
        assertEquals(true, VideoStreamPolicy.offers60(null, VideoResolution.RES_4K))
        assertEquals(false, VideoStreamPolicy.offers60(setOf(VideoResolution.RES_1080P), VideoResolution.RES_4K))
    }

    @Test
    fun recorderQualityFollowsTheQualitySelectorFallbacks() {
        val all = RecorderQuality.entries
        assertEquals(RecorderQuality.UHD, VideoStreamPolicy.recorderQuality(VideoResolution.RES_4K, all))
        assertEquals(RecorderQuality.FHD, VideoStreamPolicy.recorderQuality(VideoResolution.RES_1080P, all))
        val noUhd = listOf(RecorderQuality.FHD, RecorderQuality.HD)
        assertEquals(RecorderQuality.FHD, VideoStreamPolicy.recorderQuality(VideoResolution.RES_4K, noUhd))
        // 1080p falls back lower first, then higher; 4K never goes higher (there is none).
        assertEquals(RecorderQuality.HD, VideoStreamPolicy.recorderQuality(VideoResolution.RES_1080P, listOf(RecorderQuality.UHD, RecorderQuality.HD)))
        assertEquals(RecorderQuality.UHD, VideoStreamPolicy.recorderQuality(VideoResolution.RES_1080P, listOf(RecorderQuality.UHD)))
        assertNull(VideoStreamPolicy.recorderQuality(VideoResolution.RES_4K, emptyList()))
    }

    @Test
    fun theViewfinderStreamIsSmallerInVideo() {
        assertEquals(1280 to 720, VideoStreamPolicy.previewTarget(video = true))
        assertEquals(1920 to 1080, VideoStreamPolicy.previewTarget(video = false))
    }

    @Test
    fun snapshotsAimForTheVideosOwnSize() {
        assertEquals(3840 to 2160, VideoStreamPolicy.snapshotTarget(VideoResolution.RES_4K))
        assertEquals(1920 to 1080, VideoStreamPolicy.snapshotTarget(VideoResolution.RES_1080P))
    }
}
