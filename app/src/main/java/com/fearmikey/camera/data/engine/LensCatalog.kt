package com.fearmikey.camera.data.engine

import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.util.Log
import com.fearmikey.camera.domain.model.LensRow
import com.fearmikey.camera.domain.model.RearLens
import kotlin.math.hypot

/**
 * Reads the camera characteristics LensRow.extraLenses decides on (issue #19). Ported from
 * @theogatsios's fork (github.com/theogatsios/Camera, commit 71d78c2b), where the same scan
 * feeds its Astro lens picker.
 */
object LensCatalog {
    private const val TAG = "LensCatalog"
    private const val FULL_FRAME_DIAGONAL_MM = 43.27f
    /** Highest numeric camera id probed for hidden lenses (characteristics only, no open). */
    private const val PROBE_MAX_ID = 19

    /**
     * Rear lenses photo and video can switch to besides the default camera [mainId] (the first
     * listed camera facing that way, as CameraX's DEFAULT_BACK_CAMERA). Reads characteristics
     * over binder: call off the main thread.
     */
    fun extraLenses(manager: CameraManager, mainId: String): List<RearLens> = try {
        val mainChars = manager.getCameraCharacteristics(mainId)
        val facing = mainChars[CameraCharacteristics.LENS_FACING]
        val main = info(mainId, mainChars, listed = true)
        val listed = manager.cameraIdList.toList()
        val candidates = listed.filter { it != mainId }.mapNotNull { id ->
            val chars = manager.getCameraCharacteristics(id)
            if (chars[CameraCharacteristics.LENS_FACING] != facing) null else info(id, chars, listed = true)
        }
        val physical = main.physicalIds.mapNotNull { id ->
            try {
                info(id, manager.getCameraCharacteristics(id), listed = id in listed)
            } catch (e: Exception) {
                null
            }
        }
        // Hidden lenses (Huawei P50 Pro: 2 ultrawide, 3 telephoto, 4 monochrome) are absent
        // from cameraIdList yet answer getCameraCharacteristics() by numeric id. Probe
        // characteristics only — never openCamera() during discovery (an open can crash the HAL).
        // LensRow.extraLenses still decides; keep only back-facing, backward-compatible,
        // non-logical candidates with focal-length and sensor-size metadata.
        val probed = (0..PROBE_MAX_ID).mapNotNull { n ->
            val id = n.toString()
            if (id == mainId || id in listed) return@mapNotNull null
            runCatching { manager.getCameraCharacteristics(id) }.getOrNull()?.let { chars ->
                if (chars[CameraCharacteristics.LENS_FACING] != facing) return@mapNotNull null
                info(id, chars, listed = false, hidden = true).takeIf {
                    it.backwardCompatible && !it.logicalMultiCamera && it.equivalentFocal != null
                }
            }
        }
        if (probed.isNotEmpty()) {
            Log.i(TAG, "probed hidden candidates " +
                probed.joinToString { "${it.id}=%.0fmm/%.0fMP".format(it.equivalentFocal ?: 0f, it.megapixels) })
        }
        val minZoom = mainChars[CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE]?.lower ?: 1f
        LensRow.extraLenses(main, candidates + probed, physical, minZoom).also { lenses ->
            Log.i(
                TAG,
                "main $mainId (physical ${main.physicalIds}, min zoom $minZoom), listed $listed, " +
                    "extra lenses " + lenses.joinToString { "${it.id}=%.2fx/%.0fMP".format(it.zoom, it.megapixels) },
            )
        }
    } catch (e: Exception) {
        Log.w(TAG, "Lens scan failed", e)
        emptyList()
    }

    private fun info(id: String, chars: CameraCharacteristics, listed: Boolean, hidden: Boolean = false): LensRow.LensInfo {
        val caps = chars[CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES] ?: IntArray(0)
        val logical = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA in caps
        val jpeg = chars[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
            ?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height }
        return LensRow.LensInfo(
            id = id,
            listed = listed,
            backwardCompatible = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE in caps,
            logicalMultiCamera = logical,
            physicalIds = if (logical) chars.physicalCameraIds else emptySet(),
            equivalentFocal = equivalentFocal(chars),
            megapixels = jpeg?.let { it.width.toLong() * it.height / 1e6f } ?: 0f,
            fixedFocus = (chars[CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE] ?: 0f) == 0f,
            hidden = hidden,
        )
    }

    /** 35 mm-equivalent focal length (diagonal), or null without the needed metadata. */
    private fun equivalentFocal(chars: CameraCharacteristics): Float? {
        val focal = chars[CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.firstOrNull() ?: return null
        val size = chars[CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE] ?: return null
        val diag = hypot(size.width, size.height)
        if (focal <= 0f || diag <= 0f) return null
        return focal * FULL_FRAME_DIAGONAL_MM / diag
    }
}
