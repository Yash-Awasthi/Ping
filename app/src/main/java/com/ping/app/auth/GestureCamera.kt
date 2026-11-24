package com.ping.app.auth

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import timber.log.Timber
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Front-camera hand pipeline for Ping.
 *
 * Runs MediaPipe [HandLandmarker] in LIVE_STREAM mode and, for each frame with
 * a hand, computes a [GestureFingerprint]. When the same fingerprint code holds
 * steady for [GestureLock.COMMIT_FRAMES] frames it emits [State.Locked] — that locked code
 * is the pairing secret handed to the exchange service.
 *
 * There is no per-person enrollment: the fingerprint is a pure function of the
 * hand pose, so two strangers doing the same agreed gesture lock the same code.
 */
@Singleton
class GestureCamera
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {

        sealed class State {
            /** No hand in frame. */
            object NoHand : State()

            /** A hand is visible; [stability] is 0..1 progress toward locking. */
            data class Detecting(
                val fingerprint: GestureFingerprint,
                val stability: Float,
                /** The last lock was unsure, so the hold is being asked for once more. */
                val askAgain: Boolean = false,
            ) : State()

            /** The fingerprint held steady long enough — [fingerprint].code is the pairing key. */
            data class Locked(
                val fingerprint: GestureFingerprint,
            ) : State()

            /** MediaPipe failed to initialise. */
            data class ModelError(
                val message: String,
            ) : State()

            /**
             * The camera permission is gone - revoked in settings while a swap was open, or never
             * granted. Distinct from [ModelError]: nothing is broken, the user has a way out, and
             * [start] must retry instead of leaving the screen stuck on a failure message.
             */
            data class PermissionLost(
                val message: String,
            ) : State()
        }

        private val _state = MutableStateFlow<State>(State.NoHand)
        val state: StateFlow<State> = _state

        private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)

        /** Where the preview wants to draw; null while the camera is stopped. */
        val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest

        /** Optional callback for raw landmark data (used by air-drawing overlay) */
        var onLandmarks: ((List<Triple<Float, Float, Float>>) -> Unit)? = null

        @Volatile private var landmarker: HandLandmarker? = null
        private var cameraProvider: ProcessCameraProvider? = null
        private var executor: ExecutorService? = null

        /** Results arrive on MediaPipe's thread and resets on main, so the streak below is held under [streak]. */
        private val streak = Any()
        private val lock = GestureLock()
        private val gate = LockGate()

        /** True while a low-confidence lock is waiting on a second hold. Guarded by [streak]. */
        private var askAgain = false
        private val tracker = MotionTracker()
        private val palmVotes = ArrayDeque<GestureFingerprint.Palm>()
        private val handedness = Handedness()

        /** Results for frames older than this are dropped; MAX_VALUE while stopped. Guarded by [streak]. */
        private var acceptFrom = Long.MAX_VALUE

        /** Main thread only: bumped by each start and stop so a late provider callback cannot bind. */
        private var generation = 0

        fun start(owner: LifecycleOwner) {
            // Checked before the provider: a revoked permission must not reach camera hardware, and
            // this is also the clean retry path - the screen calls start() again on resume, so coming
            // back from the settings screen recovers without a restart.
            if (!granted()) {
                _state.value = State.PermissionLost("camera permission not granted")
                return
            }
            if (_state.value is State.PermissionLost) _state.value = State.NoHand
            val gen = ++generation
            cameraProvider?.unbindAll()
            executor?.shutdown()
            // Off main: warmUp() is synchronized, so it would block on a load still running from app start.
            val exec = Executors.newSingleThreadExecutor().also { it.execute(::warmUp) }
            executor = exec
            synchronized(streak) {
                clearStreak()
                acceptFrom = SystemClock.uptimeMillis()
            }
            // No usable camera (none fitted, or blocked by policy) must end in an error state, not a crash.
            val future =
                runCatching { ProcessCameraProvider.getInstance(context) }
                    .getOrElse {
                        cameraFailed(it)
                        return
                    }
            future.addListener({
                if (gen != generation || executor !== exec) return@addListener
                cameraProvider =
                    runCatching { future.get() }.getOrElse {
                        cameraFailed(it)
                        return@addListener
                    }
                bind(owner, exec)
            }, ContextCompat.getMainExecutor(context))
        }

        fun stop() {
            generation++
            // The landmarker stays loaded: building it costs a noticeable pause on every open.
            cameraProvider?.unbindAll()
            cameraProvider = null
            _surfaceRequest.value = null
            executor?.shutdown()
            executor = null
            synchronized(streak) {
                acceptFrom = Long.MAX_VALUE
                forget()
                _state.value = State.NoHand
            }
        }

        /** Forget the current streak so the next lock is a fresh capture. */
        fun reset() = synchronized(streak) { clearStreak() }

        private fun cameraFailed(e: Throwable) {
            Timber.e(e, "Camera unavailable")
            _state.value = failureState(e, granted())
        }

        /** Whether this app may open the camera right now. */
        private fun granted() =
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED

        private fun clearStreak() {
            forget()
            val shown = _state.value
            if (shown is State.NoHand || shown is State.Detecting || shown is State.Locked) {
                _state.value = State.NoHand
            }
        }

        private fun forget() {
            lock.clear()
            gate.clear()
            askAgain = false
            palmVotes.clear()
            handedness.clear()
            tracker.clear()
        }

        /** Load the hand model once; safe to call from a background thread at app start. */
        @Synchronized
        fun warmUp() {
            if (landmarker != null) return
            // Starts CameraX's camera enumeration now so the first bind does not pay for it.
            runCatching {
                ProcessCameraProvider.getInstance(
                    context,
                )
            }.onFailure { Timber.w(it, "CameraX warm-up failed") }
            try {
                val options =
                    HandLandmarker.HandLandmarkerOptions
                        .builder()
                        // ponytail: CPU delegate; GPU may cut inference time but fp16 shifts landmarks across phones,
                        // so try Delegate.GPU with a CPU fallback only after measuring code agreement on devices.
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL_ASSET).build())
                        .setRunningMode(RunningMode.LIVE_STREAM)
                        .setNumHands(2)
                        .setMinHandDetectionConfidence(0.6f)
                        .setMinHandPresenceConfidence(0.6f)
                        .setMinTrackingConfidence(0.6f)
                        .setResultListener(::onResult)
                        .setErrorListener { e -> Timber.e(e, "HandLandmarker error") }
                        .build()
                landmarker = HandLandmarker.createFromOptions(context, options)
            } catch (e: Throwable) {
                val msg = "Failed to load hand model: ${e.message}"
                Timber.e(e, msg)
                _state.value = State.ModelError(msg)
            }
        }

        private fun bind(
            owner: LifecycleOwner,
            exec: ExecutorService,
        ) {
            val provider = cameraProvider ?: return
            val preview =
                Preview.Builder().build().also {
                    it.setSurfaceProvider { request -> _surfaceRequest.value = request }
                }
            val analysis =
                ImageAnalysis
                    .Builder()
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { ia -> ia.setAnalyzer(exec) { proxy -> process(proxy) } }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
            } catch (e: Exception) {
                Timber.e(e, "Camera bind failed")
                cameraFailed(e)
            }
        }

        private fun process(proxy: ImageProxy) {
            val lm =
                landmarker ?: run {
                    proxy.close()
                    return
                }
            val upright =
                try {
                    upright(proxy)
                } finally {
                    proxy.close()
                }
            try {
                lm.detectAsync(BitmapImageBuilder(upright).build(), SystemClock.uptimeMillis())
            } catch (e: Exception) {
                Timber.w(e, "detectAsync failed")
            }
        }

        private val copier = FrameCopier()

        /**
         * The frame turned upright and mirrored like the preview, so "up" and "right" mean what the
         * user sees on any phone. The bitmaps are reused: detectAsync copies the pixels before returning.
         */
        private fun upright(proxy: ImageProxy): Bitmap {
            val plane = proxy.planes[0]
            val raw =
                if (plane.pixelStride == 4 && plane.rowStride == proxy.width * 4) {
                    copier.rawBuffer(proxy.width, proxy.height).also {
                        it.copyPixelsFromBuffer(plane.buffer.rewind())
                    }
                } else {
                    proxy.toBitmap()
                }
            return copier.upright(raw, proxy.imageInfo.rotationDegrees)
        }

        private fun onResult(
            result: HandLandmarkerResult,
            @Suppress("UNUSED_PARAMETER") image: com.google.mediapipe.framework.image.MPImage,
        ) {
            synchronized(streak) { if (result.timestampMs() >= acceptFrom) analyse(result) }
        }

        private fun analyse(result: HandLandmarkerResult) {
            val hands = result.landmarks()
            if (hands.isEmpty()) {
                clearStreak()
                return
            }

            fun flatten(i: Int): FloatArray {
                val pts = hands[i]
                return FloatArray(pts.size * 3).also { out ->
                    for (k in pts.indices) {
                        out[k * 3] = pts[k].x()
                        out[k * 3 + 1] = pts[k].y()
                        out[k * 3 + 2] = pts[k].z()
                    }
                }
            }

            fun isRight(i: Int): Boolean? =
                result
                    .handedness()
                    .getOrNull(i)
                    ?.firstOrNull()
                    ?.categoryName()
                    ?.let { it == "Right" }

            onLandmarks?.invoke(hands[0].map { Triple(it.x(), it.y(), it.z()) })

            val first = flatten(0)
            // The detector sees the mirrored frame, so its "Right" is the user's left hand.
            val hand = handedness.update(isRight(0)?.let { !it }, GestureFingerprint.shapeIsRight(first))
            val detectorRight = hand?.let { it == GestureFingerprint.Hand.LEFT } ?: isRight(0)
            var fp =
                GestureFingerprint.fromLandmarks(first, detectorRight) ?: run {
                    clearStreak()
                    return
                }
            var pointerSource = first

            // Two hands held together make one gesture; each phone must pick the same "main" hand.
            if (hands.size > 1) {
                val second = flatten(1)
                val other = GestureFingerprint.fromLandmarks(second, isRight(1))
                if (other != null && GestureFingerprint.handsTogether(first, second)) {
                    val firstIsMain = fp.code <= other.code
                    val main = if (firstIsMain) fp else other
                    val partner = if (firstIsMain) other else fp
                    fp = main.copy(partner = partner.fingerMask)
                    pointerSource = if (firstIsMain) first else second
                }
            }

            fp = fp.copy(hand = hand)

            // The left/right call can flicker, so the palm is the majority of the last frames.
            if (fp.palm == GestureFingerprint.Palm.FACING || fp.palm == GestureFingerprint.Palm.AWAY) {
                palmVotes.addLast(fp.palm)
                while (palmVotes.size > PALM_VOTES) palmVotes.removeFirst()
                val facing = palmVotes.count { it == GestureFingerprint.Palm.FACING }
                fp =
                    fp.copy(
                        palm =
                            if (facing * 2 >=
                                palmVotes.size
                            ) {
                                GestureFingerprint.Palm.FACING
                            } else {
                                GestureFingerprint.Palm.AWAY
                            },
                    )
            }

            val (px, py) = GestureFingerprint.pointer(pointerSource, fp.fingerMask)
            tracker.add(px, py)
            val motion = tracker.classify()

            val confidence = result.handedness().flatten().minOfOrNull { it.score() } ?: 1f
            val locked = lock.update(fp, motion, tracker.isStill(GestureLock.COMMIT_FRAMES), confidence)
            _state.value =
                when {
                    locked == null -> State.Detecting(fp, lock.stability, askAgain)
                    // A motion read carries its own evidence, so it is never re-asked.
                    motion != null -> {
                        askAgain = false
                        Timber.d("Gesture locked")
                        State.Locked(locked)
                    }
                    else ->
                        when (gate.decide(locked, lock.confidence)) {
                            is LockGate.Decision.Locked -> {
                                askAgain = false
                                Timber.d("Gesture locked")
                                State.Locked(locked)
                            }
                            is LockGate.Decision.AskAgain -> {
                                askAgain = true
                                lock.clear()
                                State.Detecting(fp, 0f, askAgain = true)
                            }
                            is LockGate.Decision.Refused -> {
                                askAgain = false
                                lock.clear()
                                State.Detecting(fp, 0f)
                            }
                        }
                }
        }

        companion object {
            private const val MODEL_ASSET = "hand_landmarker.task"
            private const val PALM_VOTES = 9
        }
    }

/**
 * Which failure to show: a permission that is gone is something the user can fix, anything else is
 * the model failing to load. Kept pure so both branches are testable without camera hardware.
 */
internal fun failureState(
    e: Throwable,
    granted: Boolean,
): GestureCamera.State =
    if (e is SecurityException || !granted) {
        GestureCamera.State.PermissionLost(e.message ?: "camera permission not granted")
    } else {
        GestureCamera.State.ModelError(e.message ?: "camera unavailable")
    }
