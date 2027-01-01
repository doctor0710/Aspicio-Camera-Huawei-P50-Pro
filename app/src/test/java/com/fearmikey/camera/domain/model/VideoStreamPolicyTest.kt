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
    fun theVideoModesShowA16By9ViewfinderAndPhotosTheChosenOne() {
        for (chosen in AspectRatio.entries) {
            for (mode in CameraMode.entries) {
                val video = mode == CameraMode.VIDEO || mode == CameraMode.SLOW_MO || mode == CameraMode.TIME_LAPSE
                val wholePicture = mode == CameraMode.SCAN || mode == CameraMode.PANORAMA || mode == CameraMode.ASTRO
                val expected = when {
                    video -> AspectRatio.RATIO_16_9
                    chosen == AspectRatio.RATIO_1_1 && wholePicture -> AspectRatio.RATIO_4_3
                    else -> chosen
                }
                assertEquals("$mode", expected, VideoStreamPolicy.viewfinderShape(mode, chosen))
            }
        }
    }

    @Test
    fun theFrameTurnsWideWithTheStreamAndFullScreenStays() {
        for (chosen in listOf(AspectRatio.RATIO_4_3, AspectRatio.RATIO_1_1)) {
            // Video is picked, its stream isn't there yet; then it is; back in Photo it is still there.
            assertEquals(chosen, VideoStreamPolicy.viewfinderFrame(CameraMode.VIDEO, chosen, wideStream = false))
            assertEquals(AspectRatio.RATIO_16_9, VideoStreamPolicy.viewfinderFrame(CameraMode.VIDEO, chosen, wideStream = true))
            assertEquals(AspectRatio.RATIO_16_9, VideoStreamPolicy.viewfinderFrame(CameraMode.PHOTO, chosen, wideStream = true))
            assertEquals(chosen, VideoStreamPolicy.viewfinderFrame(CameraMode.PHOTO, chosen, wideStream = false))
        }
        assertEquals(AspectRatio.RATIO_FULL, VideoStreamPolicy.viewfinderFrame(CameraMode.VIDEO, AspectRatio.RATIO_FULL, wideStream = true))
        assertEquals(AspectRatio.RATIO_4_3, VideoStreamPolicy.viewfinderFrame(CameraMode.SCAN, AspectRatio.RATIO_1_1, wideStream = false))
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
    fun fourKIsOfferedOnlyWhereTheCameraRecordsIt() {
        val only1080 = setOf(VideoResolution.RES_1080P)
        val upTo1080 = listOf(RecorderQuality.FHD, RecorderQuality.HD, RecorderQuality.SD)
        // Pixel 10 Pro XL, front: profiles up to 1080p, and larger 16:9 sizes that aren't 4K.
        assertEquals(only1080, VideoStreamPolicy.videoResolutions(upTo1080, listOf(3264 to 1836, 1920 to 1080)))
        assertEquals(VideoResolution.entries.toSet(), VideoStreamPolicy.videoResolutions(RecorderQuality.entries, listOf(3840 to 2160)))
        // No profiles: recorded through Camera2 at the largest size.
        assertEquals(VideoResolution.entries.toSet(), VideoStreamPolicy.videoResolutions(emptyList(), listOf(3840 to 2160, 1920 to 1080)))
        assertEquals(only1080, VideoStreamPolicy.videoResolutions(emptyList(), listOf(1920 to 1080)))

        assertEquals(VideoResolution.RES_1080P, VideoStreamPolicy.recordedResolution(only1080, VideoResolution.RES_4K))
        assertEquals(VideoResolution.RES_1080P, VideoStreamPolicy.recordedResolution(VideoResolution.entries.toSet(), VideoResolution.RES_1080P))
        assertEquals(VideoResolution.RES_4K, VideoStreamPolicy.recordedResolution(VideoResolution.entries.toSet(), VideoResolution.RES_4K))
        assertEquals(VideoResolution.RES_4K, VideoStreamPolicy.recordedResolution(null, VideoResolution.RES_4K))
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
