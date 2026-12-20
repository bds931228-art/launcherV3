package com.chery.eq7.launcher.cam

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import androidx.core.content.ContextCompat
import com.chery.eq7.launcher.util.CrashLogger
import java.io.File

/**
 * Real Camera2 preview controller supporting independent Left / Right / Rear / Manual slots.
 * Runs camera callbacks on a background HandlerThread so the cockpit UI stays fluid.
 */
class SideCameraController(
    private val context: Context,
    private val onStatus: (Slot, String) -> Unit
) {
    enum class Slot { NONE, LEFT, RIGHT, REAR, MANUAL }

    data class CameraInfo(val id: String, val label: String)

    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var camThread: HandlerThread? = null
    private var camHandler: Handler? = null

    var activeSlot: Slot = Slot.NONE
        private set
    var activeCameraId: String? = null
        private set

    fun listCameraIds(): List<String> = runCatching { manager.cameraIdList.toList() }.getOrDefault(emptyList())

    fun listCameraInfos(): List<CameraInfo> {
        return listCameraIds().map { id ->
            val facing = runCatching {
                val c = manager.getCameraCharacteristics(id)
                when (c.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
                    CameraCharacteristics.LENS_FACING_BACK -> "BACK"
                    CameraCharacteristics.LENS_FACING_EXTERNAL -> "EXT"
                    else -> "CAM"
                }
            }.getOrDefault("CAM")
            CameraInfo(id, "Camera $id ($facing)")
        }
    }

    fun probeV4l2Nodes(): List<String> = runCatching {
        File("/dev").listFiles { f -> f.name.startsWith("video") }
            ?.map { it.absolutePath }
            ?.sorted()
            ?: emptyList()
    }.getOrDefault(emptyList())

    fun hasPermission(): Boolean = ContextCompat.checkSelfPermission(
        context, android.Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    private fun ensureThread(): Handler {
        if (camThread == null) {
            camThread = HandlerThread("chery-cam2").also { it.start() }
            camHandler = Handler(camThread!!.looper)
        }
        return camHandler!!
    }

    @SuppressLint("MissingPermission")
    fun startPreview(slot: Slot, textureView: TextureView, preferredId: String?) {
        val ids = listCameraIds()
        val targetId = if (preferredId != null && ids.contains(preferredId)) preferredId else ids.firstOrNull()

        if (activeSlot == slot && activeCameraId == targetId && device != null) {
            return // Already streaming this exact slot & sensor
        }
        stop()
        activeSlot = slot

        if (!hasPermission()) {
            onStatus(slot, "Camera permission required")
            return
        }
        if (targetId == null) {
            val nodes = probeV4l2Nodes()
            onStatus(
                slot,
                if (nodes.isEmpty()) "No Camera2/V4L2 feed detected"
                else "Camera2 empty; V4L2 nodes: ${nodes.joinToString(", ")}"
            )
            return
        }
        activeCameraId = targetId

        val openBlock = { st: SurfaceTexture ->
            try {
                val handler = ensureThread()
                manager.openCamera(targetId, object : CameraDevice.StateCallback() {
                    override fun onOpened(cam: CameraDevice) {
                        device = cam
                        createSession(slot, cam, st, targetId, handler)
                    }

                    override fun onDisconnected(cam: CameraDevice) {
                        stop()
                        onStatus(slot, "Camera $targetId disconnected")
                    }

                    override fun onError(cam: CameraDevice, error: Int) {
                        CrashLogger.appendMessage(context, "Cam2", "Error $error on cam $targetId")
                        stop()
                        onStatus(slot, "Camera $targetId error ($error)")
                    }
                }, handler)
            } catch (t: Throwable) {
                CrashLogger.appendMessage(context, "Cam2", "Open failed: ${t.message}")
                onStatus(slot, "Camera open failed: ${t.message}")
            }
        }

        if (textureView.isAvailable && textureView.surfaceTexture != null) {
            openBlock(textureView.surfaceTexture!!)
        } else {
            textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                    if (activeSlot == slot) openBlock(st)
                }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    if (activeSlot == slot) stop()
                    return true
                }
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
        }
    }

    private fun createSession(slot: Slot, cam: CameraDevice, st: SurfaceTexture, id: String, handler: Handler) {
        try {
            st.setDefaultBufferSize(640, 480)
            val surface = Surface(st)
            val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(surface)
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            }
            @Suppress("DEPRECATION")
            cam.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    session = s
                    runCatching { s.setRepeatingRequest(req.build(), null, handler) }
                    onStatus(slot, "LIVE • ${slot.name} • CAM $id")
                }

                override fun onConfigureFailed(s: CameraCaptureSession) {
                    onStatus(slot, "Camera $id session failed")
                }
            }, handler)
        } catch (t: Throwable) {
            onStatus(slot, "Session error: ${t.message}")
        }
    }

    fun stop() {
        runCatching { session?.close() }
        session = null
        runCatching { device?.close() }
        device = null
        activeSlot = Slot.NONE
        activeCameraId = null
    }

    fun release() {
        stop()
        camThread?.quitSafely()
        camThread = null
        camHandler = null
    }
}
