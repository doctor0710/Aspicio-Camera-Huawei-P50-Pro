# Plan: Aspicio hidden-camera lenses (Huawei P50 Pro)

## Goal

Add the Huawei P50 Pro's hidden rear lenses to Aspicio Camera as selectable
lenses, without using Huawei's proprietary Camera Kit / Camera Engine SDK.

Confirmed on the device (ProShot Evaluator):

| Camera ID | Lens |
|---|---|
| `0` | Main back sensor (50 MP, 23 mm) |
| `2` | Ultrawide (13 MP, 13 mm) |
| `3` | Telephoto (64 MP, 90 mm, 3.5x) |
| `4` | Monochrome (40 MP) |

`CameraManager.getCameraIdList()` returns only `0` (back) and `1` (front).
IDs `2`, `3`, `4` return proper `CameraCharacteristics` when queried directly.
Do **not** assume `getCameraCharacteristics()` success proves `openCamera()`
will work — that must be tested on-device (Phase 2).

## Current Aspicio architecture (verified from source)

- `app/src/main/java/com/fearmikey/camera/data/engine/LensCatalog.kt`:
  `extraLenses()` only iterates `manager.cameraIdList`. Hidden IDs are never seen.
- `app/src/main/java/com/fearmikey/camera/domain/model/LensRow.kt`:
  `extraLenses()` requires `listed == true` ("CameraX can open it").
- `app/src/main/java/com/fearmikey/camera/data/engine/LensSelectors.kt`:
  builds a CameraX selector with a `Camera2CameraInfo` filter on the camera ID.
  CameraX only enumerates `getCameraIdList()` IDs, so a filter for `2`/`3`/`4`
  matches nothing and `bindToLifecycle()` fails. **Hidden lenses cannot go
  through CameraX preview/photo/video.**
- `HybridCaptureEngine` binds CameraX for preview/standard photo/video and
  Camera2 for Night/HDR/RAW/slow-motion/lens-video.
- `Camera2Provider` already opens cameras directly by ID
  (`openCamera(cameraId, ...)`), and `findCameraId()` resolves
  `LensSelectors.idOf(selector)`. Its `capturePhoto()` falls back to
  `CapturePipeline.RAW_STILL` (`captureStill()`, JPEG + optional RAW).
  It already has a Camera2 video path (`setupLensVideoRecording()`).
- `Camera2Provider.bindToLifecycle()` currently ignores `surfaceProvider`
  (preview is CameraX's job). A hidden-lens preview session must be built there.

## Design decision

Treat hidden lenses as **Camera2-only lenses**:

1. Discovery: probe numeric IDs beyond `cameraIdList`.
2. UI: show `2` (ultrawide) and `3` (telephoto) in the lens row.
3. Preview + stills + video for hidden lenses run through `Camera2Provider`,
   not CameraX. Switching back to `0`/`1` restores the normal CameraX bind.
4. Monochrome `4` is **deferred**. It is likely not `BACKWARD_COMPATIBLE`
   and may be a fused/auxiliary stream. Enable it only in a later
   experimental phase after an on-device open/preview/JPEG test succeeds.

Do not hardcode only `2`/`3`/`4` as the whole mechanism — probe generically,
but use the P50 Pro values as the first test case. Do not use
`vendor.camera.aux.packagelist`, root, or package-name spoofing.

## Phase 1 — Discovery only (no UI change yet)

Files: `LensCatalog.kt`, `LensRow.kt`, `LensRowTest.kt`.

1. In `LensCatalog.extraLenses()`, after the listed scan, probe IDs `0..15`
   (or `0..20`) not in `cameraIdList`, via `runCatching {
   manager.getCameraCharacteristics(id) }`. **Characteristics only — no
   `openCamera()` during discovery** (an open attempt can crash the HAL).
2. Keep a candidate only if: back-facing, not the main ID, has focal-length
   and sensor-size metadata, `BACKWARD_COMPATIBLE` (v1), not a logical
   multi-camera. Mark it `hidden = true` (add a field to `LensRow.LensInfo`).
3. Relax `LensRow.extraLenses()` to accept `hidden` candidates with the same
   focal/dedup/reachability rules as listed ones. Update the test that
   currently asserts hidden IDs are rejected.
4. Log the discovery result (ID, focal, megapixels, caps) — this is the
   on-device verification that the probe finds `2` and `3` on the P50 Pro.
5. Add JVM tests: P50-style fixture (`0` main 24 mm; `2` 13 mm hidden;
   `3` 90 mm hidden; `4` mono non-backward-compatible) → extras are
   `2` and `3`, mono excluded; duplicates by focal length collapse.

Gate: `getRearLenses()` returns `2` and `3` on the P50 Pro; unchanged on
phones with no hidden IDs.

## Phase 2 — Prove `openCamera()` works (spike, no preview yet)

On a desktop-built debug APK installed on the P50 Pro, use `logcat` and
`adb shell dumpsys media.camera`:

1. Temporarily, in `Camera2Provider`, attempt `openCamera("2")` and
   `openCamera("3")` with a minimal preview session (one `SurfaceTexture`
   output, repeat request). Record: opens or `CameraAccessException` /
   `IllegalArgumentException`?
2. If an ID fails to open, mark it unopenable and exclude it from the UI
   (cache per session; never retry aggressively on every bind).
3. This decides whether the whole plan is viable. If both fail, stop —
   the HAL is package-gated and no normal-app patch will work.

## Phase 3 — Camera2 preview + stills for hidden lenses

Files: `Camera2Provider.kt`, `HybridCaptureEngine.kt`, `CameraViewModel.kt`
(`selectorFor`/`selectRearLens` already route through `LensSelectors`).

1. Add a `hiddenLens` flag to `LensSelectors` (or a `HiddenLens` marker
   set in `LensCatalog`): `isHidden(id)`. `HybridCaptureEngine.bindToLifecycle()`
   must **skip `cameraXProvider.bindToLifecycle()`** for hidden lenses and
   instead call a new `camera2Provider.startHiddenPreview(...)`.
2. `Camera2Provider.startHiddenPreview()`: store `surfaceProvider`, open the
   ID, create a `CaptureSession` with a `Surface` over
   `surfaceProvider.surfaceTexture` (set default buffer size from a
   `SurfaceTexture` output size, respecting `SENSOR_ORIENTATION`), and
   submit a repeat preview request with `CONTROL_ZOOM_RATIO` from the
   current zoom. Mirror the existing preview handling used for Night's live
   preview / `attachRecordingPreview()`.
3. Still capture (v1, simplest): on shutter, close the preview session and
   reuse the existing `capturePhoto()` → `captureStill()` path (JPEG, plus
   RAW when `saveMode == RAW_JPEG` and supported). A brief viewfinder
   blink on shutter is acceptable for v1. (v2: add an `ImageReader` JPEG
   target to the live preview session instead of closing it.)
4. `restore()` after a Camera2 capture must **not** rebind CameraX for a
   hidden lens; it must restart the hidden preview session.
5. Zoom: hidden lenses use their own `CONTROL_ZOOM_RATIO_RANGE` via
   `Camera2Provider.getCapabilities()` (already ID-based). Test pinch /
   zoom presets on `2` and `3`.

## Phase 4 — Video for hidden lenses

Reuse the existing Camera2 lens-video path:

1. Stop the hidden preview session, then call the existing
   `setupLensVideoRecording()` flow (`MediaRecorder` + live preview surface
   via `attachRecordingPreview()`).
2. Verify 1080p and 4K (if the stream map offers it), 30/60 fps choice,
   and that stopping returns to the hidden preview session.
3. If `MediaRecorder` fails on an ID, fall back to reporting video
   unavailable for that lens rather than crashing.

## Phase 5 — Monochrome (experimental, optional)

Only after Phases 3–4 work:

1. Probe `openCamera("4")` + preview + one JPEG. Check EXIF/focal and
   whether frames are actually monochrome.
2. If it works, add it as a lens labelled "Mono" (not a zoom stop),
   excluding Portrait/Night initially. If it crashes or returns a fused
   stream, leave it out permanently and note it in the commit message.

## Tests / verification

- Unit: `./gradlew testDebugUnitTest` (LensRow fixtures above).
- Build on a desktop/CI only — the phone cannot build. `./gradlew
  assembleDebug`, install the arm64 APK.
- On-device checklist (logcat, `dumpsys media.camera`):
  - Main (`0`) and front (`1`) unchanged; switching back restores CameraX.
  - `2`: preview, photo, zoom, video.
  - `3`: preview, photo, zoom, video.
  - Night/RAW on `2`/`3` at least attempted (existing Camera2 paths).
  - A failed hidden ID never crashes the app; it falls back to `0`.
  - No regression on a phone with only listed cameras.

## Risks / known unknowns

- `getCameraCharacteristics()` success ≠ `openCamera()` success (Phase 2).
- Hidden IDs are not compliance-tested; some stream sizes / RAW / video
  modes may be buggy. Guard every open/bind with `runCatching` and
  per-lens failure caching.
- Monochrome may be fused, not standalone.
- CameraX fallback binds (`bindUseCases`) must not run for hidden lenses —
  they will clear use cases and blank the viewfinder.

## Status (2026-12-30)

Phase 1 is **done with great results** on the Huawei P50 Pro: the probe finds the hidden
lenses, and `openCamera()` works on-device — preview, photos and video on ids `2` and `3`
run through Camera2. Even the monochrome sensor (`4`) works, so Phase 2's gate (HAL
package-gating) is passed and Phase 5's open/preview test is effectively met; still to
confirm on-device that a `4` photo is genuinely monochrome (EXIF/focal) before treating
it as a first-class lens.

One bug found on-device: switching back from a hidden lens to the main sensor (`0`) failed
(especially after selecting other zoom levels) — the hidden preview session was still holding
the device when CameraX rebound. First fixed by closing the hidden preview session before
the main-camera bind (`HybridCaptureEngine` / `Camera2Provider.bindToLifecycle`).
On the next APK it was better but still sometimes left the preview frozen, and switching
from the 3.5/7.7 lenses to the main sensor stayed in the 2x zoomed view: the close was
still posted asynchronously to the Camera2 background thread, so CameraX sometimes bound
while the hidden device was still closing, and the failed bind had no retry. Fixed by
making `stopHiddenPreview()` wait for the close (CountDownLatch, 1 s cap) before CameraX
binds. That was better, but switching back to 1x still froze the preview only (photos
saved the live view; switching to Video and back to Photo fixed it) — a stale bound
`Preview` left the PreviewView at a stopped stream with a held frame over a working
ImageCapture. Fixed by also calling `CameraXProvider.unbind()` before the rebind when
leaving a hidden lens. Rebuilt and unit-test-verified on desktop; re-test the switch-back
on the phone with the new APK.

Monochrome (`4`) has no special treatment in the code: it is probed like any hidden id
(and appears when its characteristics pass the backward-compatible / focal filters). It
sometimes failed to switch, especially after backgrounding: `startHiddenPreview()` gave up
if the RecordingPreview texture had not arrived yet, and a failed session blacklisted the
id for the whole session. Fixed by retrying up to 5 times (300 ms apart) when the texture
is missing, and clearing the failed mark on a new bind. Rebuilt and unit-test-verified on
desktop; re-test the monochrome switch after backgrounding.

## Deliverable

A branch (not a release) implementing Phases 1–4, with:
- discovery + hidden flag,
- Camera2 preview/still/video for `2` and `3`,
- unit tests,
- a commit message listing what was verified on-device vs. only built.
