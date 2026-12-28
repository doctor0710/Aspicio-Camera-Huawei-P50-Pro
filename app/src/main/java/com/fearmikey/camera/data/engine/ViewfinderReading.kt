package com.fearmikey.camera.data.engine

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.RggbChannelVector
import android.os.Build
import com.fearmikey.camera.domain.model.LensValue
import com.fearmikey.camera.domain.model.NightExposure
import com.fearmikey.camera.domain.model.NightFocus

/**
 * What the viewfinder's camera reported with its newest frame. Night starts from it instead of
 * measuring everything again in its own session (Camera2Provider.fromViewfinder).
 */
class ViewfinderReading(
    /** Settled auto-exposure; null while it still adjusts. */
    val metered: NightExposure.Metered?,
    /** Auto-exposure reached its target; in the dark it only gets to its limit. */
    val converged: Boolean,
    /** Exposure of the newest frame, settled or not. */
    val latest: NightExposure.Metered?,
    val focus: NightFocus.Reading,
    val color: WhiteBalance?,
    val fNumber: Float?,
    /** For the test data: how the camera brightens the viewfinder. */
    private val brightening: String = "",
) {
    override fun toString() = "exposure $latest settled ${metered != null} converged $converged, focus $focus, color ${color != null}, $brightening"

    /** Auto white balance's answer, to be set by hand in another session. */
    class WhiteBalance(private val gains: RggbChannelVector, private val transform: ColorSpaceTransform) {
        fun apply(builder: CaptureRequest.Builder) {
            builder[CaptureRequest.CONTROL_AWB_MODE] = CameraMetadata.CONTROL_AWB_MODE_OFF
            builder[CaptureRequest.COLOR_CORRECTION_MODE] = CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX
            builder[CaptureRequest.COLOR_CORRECTION_GAINS] = gains
            builder[CaptureRequest.COLOR_CORRECTION_TRANSFORM] = transform
        }
    }

    /** Follows the frames of one viewfinder session. One thread. */
    class Tracker {
        private val settling = AeSettling()
        private val color = LensValue<WhiteBalance>()

        fun update(result: CaptureResult): ViewfinderReading {
            val awb = result[CaptureResult.CONTROL_AWB_STATE]
            val settled = awb == null || awb == CaptureResult.CONTROL_AWB_STATE_CONVERGED || awb == CaptureResult.CONTROL_AWB_STATE_LOCKED
            // Gains and matrix belong to one lens: after a zoom to another they don't fit any more.
            color.update(result[CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID], settled) {
                val gains = result[CaptureResult.COLOR_CORRECTION_GAINS]
                val transform = result[CaptureResult.COLOR_CORRECTION_TRANSFORM]
                if (gains != null && transform != null) WhiteBalance(gains, transform) else null
            }
            val metered = settling.settled(result)
            return ViewfinderReading(metered, settling.converged, settling.metered, NightFocusReader.read(result), color.value, result[CaptureResult.LENS_APERTURE],
                "AE mode ${result[CaptureResult.CONTROL_AE_MODE]} state ${result[CaptureResult.CONTROL_AE_STATE]}, low-light boost " +
                    "${if (Build.VERSION.SDK_INT >= 35) result[CaptureResult.CONTROL_LOW_LIGHT_BOOST_STATE] else null}, frame ${result[CaptureResult.SENSOR_FRAME_DURATION]} ns",
            )
        }
    }

    companion object {
        /** Whether a camera takes a white balance set by hand. */
        fun takesWhiteBalance(chars: CameraCharacteristics): Boolean =
            chars[CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES]
                ?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING) == true &&
                chars[CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES]?.contains(CameraMetadata.CONTROL_AWB_MODE_OFF) == true
    }
}
