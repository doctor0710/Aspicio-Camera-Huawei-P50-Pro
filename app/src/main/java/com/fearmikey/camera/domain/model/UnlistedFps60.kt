package com.fearmikey.camera.domain.model

/**
 * Cameras that record 60 fps although their driver doesn't list it (no (60, 60) range, 33 ms per
 * frame): asking for (60, 60) anyway works there. Only phones where another app is known to do
 * it, since on others the request may be ignored or fail (issue #76, UnlistedFps60Test).
 */
object UnlistedFps60 {
    /**
     * Fairphone (Gen. 6) and 6+: LineageOS's camera app, Aperture, also shipped by CalyxOS,
     * offers 60 fps up to 1080p on the main (0) and front (1) camera through the same exception
     * (config_additionalVideoConfigurations in LineageOS/android_device_fairphone_FP6).
     */
    private val CAMERAS = mapOf(
        "fairphone/fp6" to mapOf(
            "0" to setOf(VideoResolution.RES_1080P),
            "1" to setOf(VideoResolution.RES_1080P),
        ),
    )

    /** The resolutions camera [cameraId] of this phone does 60 fps at without listing it. */
    fun resolutions(manufacturer: String, device: String, cameraId: String): Set<VideoResolution> =
        CAMERAS["$manufacturer/$device".lowercase()]?.get(cameraId).orEmpty()

    /** [listed], plus (60, 60) when it is wanted and [unlisted] has [resolution]. */
    fun ranges(
        listed: List<VideoStreamPolicy.FpsRange>,
        unlisted: Set<VideoResolution>,
        resolution: VideoResolution,
        requestedFps: Int?,
    ): List<VideoStreamPolicy.FpsRange> {
        val sixty = VideoStreamPolicy.FpsRange(60, 60)
        return if (requestedFps == 60 && resolution in unlisted && sixty !in listed) listed + sixty else listed
    }
}
