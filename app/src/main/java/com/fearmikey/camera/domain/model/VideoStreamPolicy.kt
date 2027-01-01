package com.fearmikey.camera.domain.model

/**
 * Video mode's stream choices in CameraXProvider, kept free of Android types so they can be
 * unit tested (VideoStreamPolicyTest):
 * - the AE target frame rate range ([aeRange]): Auto runs a steady 30 fps instead of leaving the
 *   range to the camera (which may drop to 15-24 fps indoors and makes the viewfinder lag);
 * - whether the bound streams can really run 60 fps ([streamsAllow]): the AE range list alone
 *   says nothing about the recorder's size (e.g. many phones list (60,60) but record 4K at 30);
 * - the recorder quality the QualitySelector settles on ([recorderQuality]) and the size the
 *   snapshot-while-recording ImageCapture asks for ([snapshotTarget]): the video's size, not the
 *   sensor's ~50 MP, which keeps the three-stream session light.
 */
object VideoStreamPolicy {

    /** A CONTROL_AE_TARGET_FPS_RANGE entry. */
    data class FpsRange(val lower: Int, val upper: Int) {
        override fun toString() = "[$lower, $upper]"
    }

    /** Auto's frame rate: what phone video apps record at by default. */
    const val AUTO_FPS = 30

    /**
     * Two percent slack on frame durations: HALs report 1/60 s as 16_666_666 ns, 16_666_667 ns
     * or a rounded 16_700_000 ns.
     */
    private const val FRAME_DURATION_SLACK = 1.02

    /** The decision applied in Video mode and the reason it is logged with. */
    data class Choice(val range: FpsRange?, val reason: String)

    /**
     * AE range for [requestedFps] (null = Auto) from the camera's [available] ranges:
     * - a fixed rate the camera lists as (fps, fps) is pinned as is;
     * - Auto (and a fixed rate the camera doesn't list) prefers a steady (30, 30); when the camera
     *   has none, the variable range ending at 30 with the highest lower bound (e.g. (24, 30) over
     *   (15, 30)), so dim scenes may stretch the exposure as little as possible;
     * - null when nothing ends at 30 either: the camera picks on its own, as before.
     */
    fun aeRange(available: List<FpsRange>, requestedFps: Int?): FpsRange? {
        if (requestedFps != null) {
            available.firstOrNull { it.lower == requestedFps && it.upper == requestedFps }?.let { return it }
        }
        return available.firstOrNull { it.lower == AUTO_FPS && it.upper == AUTO_FPS }
            ?: available.filter { it.upper == AUTO_FPS && it.lower in 1 until AUTO_FPS }.maxByOrNull { it.lower }
    }

    /**
     * Whether streams whose slowest minimum frame duration is [minFrameDurationNs] can run at
     * [fps]. Null or non-positive (unknown) counts as yes, like before this check existed.
     */
    fun streamsAllow(fps: Int, minFrameDurationNs: Long?): Boolean {
        if (minFrameDurationNs == null || minFrameDurationNs <= 0L || fps <= 0) return true
        return minFrameDurationNs <= 1_000_000_000.0 / fps * FRAME_DURATION_SLACK
    }

    /**
     * The full Video decision: [aeRange], except that a fixed rate above 30 (60 fps) is only
     * pinned when the bound streams can deliver it ([streamsAllow] with
     * [streamMinFrameDurationNs], the slowest of the preview's and recorder's sizes); otherwise
     * it falls back to Auto's steady 30 and says why.
     */
    fun choose(available: List<FpsRange>, requestedFps: Int?, streamMinFrameDurationNs: Long?): Choice {
        val wanted = aeRange(available, requestedFps)
        val label = requestedFps?.let { "$it fps" } ?: "Auto"
        if (wanted == null) return Choice(null, "$label: no AE range ending at $AUTO_FPS, camera default")
        if (requestedFps != null && wanted.lower != requestedFps) {
            return Choice(wanted, "$label: camera has no ($requestedFps, $requestedFps) range, using $wanted")
        }
        if (wanted.lower > AUTO_FPS && !streamsAllow(wanted.lower, streamMinFrameDurationNs)) {
            val fallback = aeRange(available, null)
            val maxFps = streamMinFrameDurationNs?.let { 1_000_000_000L / it }
            return Choice(
                fallback,
                "$label: bound streams need $streamMinFrameDurationNs ns per frame (max ~$maxFps fps), using ${fallback ?: "camera default"}"
            )
        }
        return Choice(wanted, "$label: $wanted")
    }

    /**
     * The resolutions a camera offers 60 fps at: it lists (60, 60) and its video size there
     * reaches it ([streamsAllow]). [recorderStreams] are its MediaRecorder sizes.
     */
    fun fps60Resolutions(available: List<FpsRange>, recorderStreams: List<LensVideoStream>): Set<VideoResolution> {
        if (FpsRange(60, 60) !in available) return emptySet()
        return VideoResolution.entries.filterTo(mutableSetOf()) { resolution ->
            val width = snapshotTarget(resolution).first
            val (smaller, larger) = recorderStreams.filter { it.width * 9 == it.height * 16 }.partition { it.width <= width }
            val stream = smaller.maxByOrNull { it.width } ?: larger.minByOrNull { it.width }
            streamsAllow(60, stream?.minFrameDurationNs)
        }
    }

    /**
     * The resolutions a camera records: 4K needs a 4K recorder profile. A camera without any
     * profile ([profiles] empty) records through Camera2, at 4K the largest 16:9 size it has.
     */
    fun videoResolutions(profiles: Collection<RecorderQuality>, recorderSizes: List<Pair<Int, Int>>): Set<VideoResolution> {
        val has4k = if (profiles.isNotEmpty()) RecorderQuality.UHD in profiles
        else recorderSizes.any { (w, h) -> w * 9 == h * 16 && w > 1920 }
        return if (has4k) VideoResolution.entries.toSet() else setOf(VideoResolution.RES_1080P)
    }

    /** What a camera offering [offered] records with [chosen] set; unknown support (null) changes nothing. */
    fun recordedResolution(offered: Set<VideoResolution>?, chosen: VideoResolution): VideoResolution =
        if (offered == null || chosen in offered) chosen else VideoResolution.RES_1080P

    /** Whether 60 fps can be chosen at [resolution]; unknown support (null) counts as yes. */
    fun offers60(fps60Resolutions: Set<VideoResolution>?, resolution: VideoResolution): Boolean =
        fps60Resolutions == null || resolution in fps60Resolutions

    /** The Frame rate choices to show. */
    fun frameRates(offers60: Boolean): List<VideoFrameRate> =
        VideoFrameRate.entries.filter { offers60 || it != VideoFrameRate.FPS_60 }

    /** The choice to show as selected: a stored 60 fps records at 30 where 60 isn't offered. */
    fun shownFrameRate(stored: VideoFrameRate, offers60: Boolean): VideoFrameRate =
        if (stored == VideoFrameRate.FPS_60 && !offers60) VideoFrameRate.FPS_30 else stored

    /** The rate CameraX's recorder has to be told ([recorderFps]); null = it needs none. */
    fun recorderFpsWanted(requestedFps: Int?): Int? = requestedFps?.takeIf { it > AUTO_FPS }

    /**
     * The fixed rate to give CameraX's VideoCapture, or null to leave it out. Without one CameraX
     * sets the encoder up for 30 fps, bit rate included, so each frame of a 60 fps clip gets half
     * the bits. With one it also looks for stream sizes that reach the rate, and would make the
     * snapshot, the viewfinder or the video itself smaller. So only when the camera lists the
     * rate and every stream reaches it at the size it has anyway ([minFrameDurationsNs]; null or
     * 0 = unknown, counts as no).
     */
    fun recorderFps(available: List<FpsRange>, requestedFps: Int?, minFrameDurationsNs: List<Long?>): Int? {
        val fps = recorderFpsWanted(requestedFps) ?: return null
        if (FpsRange(fps, fps) !in available) return null
        // Rounded like CameraX does it, stricter than [streamsAllow].
        val reached = minFrameDurationsNs.all { it != null && it > 0L && (1_000_000_000.0 / it + 0.5).toInt() >= fps }
        return fps.takeIf { reached }
    }

    /** CameraX recorder qualities, highest first (Quality.UHD/FHD/HD/SD). */
    enum class RecorderQuality { UHD, FHD, HD, SD }

    /**
     * The quality CameraXProvider's QualitySelector resolves to on a camera supporting
     * [supported]: 4K = UHD, else the next lower one; 1080p = FHD, else lower, else higher.
     */
    fun recorderQuality(resolution: VideoResolution, supported: Collection<RecorderQuality>): RecorderQuality? {
        val all = RecorderQuality.entries
        val target = when (resolution) {
            VideoResolution.RES_4K -> RecorderQuality.UHD
            VideoResolution.RES_1080P -> RecorderQuality.FHD
        }
        if (target in supported) return target
        val lower = all.drop(target.ordinal + 1).firstOrNull { it in supported }
        if (lower != null || resolution == VideoResolution.RES_4K) return lower
        return all.take(target.ordinal).lastOrNull { it in supported }
    }

    /**
     * Landscape size the viewfinder asks for (the next larger one the camera lists in the chosen
     * shape). Smaller in the video modes: while recording, the camera, the encoder and the screen
     * share the phone's memory bandwidth, and the recorder's own stream keeps the full size.
     */
    fun previewTarget(video: Boolean): Pair<Int, Int> = if (video) 1280 to 720 else 1920 to 1080

    /**
     * The size [previewTarget] leads to in Video for the camera's [available] viewfinder sizes, in
     * the chosen shape: the smallest one at least that large, else the largest. CameraX gives a
     * viewfinder no more than 1080p's pixels here. Null = none in that shape.
     */
    fun previewSize(available: List<Pair<Int, Int>>, aspectRatio: AspectRatio): Pair<Int, Int>? {
        val (minW, minH) = previewTarget(video = true)
        val (a, b) = if (aspectRatio == AspectRatio.RATIO_16_9) 16 to 9 else 4 to 3
        val (enough, smaller) = available.filter { (w, h) -> w * b == h * a && w * h <= 1920 * 1080 }
            .partition { (w, h) -> w >= minW && h >= minH }
        return enough.minByOrNull { (w, h) -> w * h } ?: smaller.maxByOrNull { (w, h) -> w * h }
    }

    /**
     * The viewfinder stream's shape. Clips are always 16:9, so the video modes show that, whatever
     * is [chosen] for photos: the viewfinder shows what is recorded and stays the same before,
     * during and between them. Some cameras also run 60 fps only on 16:9 sizes (Pixel 10 Pro XL:
     * every 4:3 one needs 33 ms per frame), and one slow stream holds the whole camera at 30.
     * Page Scan, Panorama and Astro save the whole 4:3 picture, so they don't show a square.
     */
    fun viewfinderShape(mode: CameraMode, chosen: AspectRatio): AspectRatio = when {
        CameraModes.isVideo(mode) -> AspectRatio.RATIO_16_9
        chosen == AspectRatio.RATIO_1_1 && mode in WHOLE_PICTURE_MODES -> AspectRatio.RATIO_4_3
        else -> chosen
    }

    private val WHOLE_PICTURE_MODES = setOf(CameraMode.SCAN, CameraMode.PANORAMA, CameraMode.ASTRO)

    /**
     * The shape of the frame on the screen. It turns 16:9 when the stream does ([wideStream],
     * CaptureEngine.wideVideoViewfinder), not already when a video [mode] is picked: a 4:3 or square
     * one would hide the ends of what is recorded. Full screen stays full screen.
     */
    fun viewfinderFrame(mode: CameraMode, chosen: AspectRatio, wideStream: Boolean): AspectRatio = when {
        chosen == AspectRatio.RATIO_FULL -> chosen
        wideStream -> AspectRatio.RATIO_16_9
        CameraModes.isVideo(mode) -> chosen
        else -> viewfinderShape(mode, chosen)
    }

    /**
     * Landscape size the video modes' ImageCapture (snapshot while recording) aims for: the
     * video's own 16:9 size, so a snapshot matches the clip and the session stays light.
     */
    fun snapshotTarget(resolution: VideoResolution): Pair<Int, Int> = when (resolution) {
        VideoResolution.RES_4K -> 3840 to 2160
        VideoResolution.RES_1080P -> 1920 to 1080
    }

    /**
     * The size [snapshotTarget] leads to for the camera's [available] JPEG sizes: the next
     * smaller 16:9 one, else the next larger.
     */
    fun snapshotSize(available: List<Pair<Int, Int>>, resolution: VideoResolution): Pair<Int, Int>? {
        val target = snapshotTarget(resolution)
        val (smaller, larger) = available.filter { (w, h) -> w * 9 == h * 16 }.partition { it.first <= target.first }
        return smaller.maxByOrNull { it.first } ?: larger.minByOrNull { it.first }
    }
}
