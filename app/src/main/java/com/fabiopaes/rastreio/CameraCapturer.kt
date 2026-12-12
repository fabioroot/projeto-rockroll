// Rastreio Antifurto — Criado por Fabio Paes
package com.fabiopaes.rastreio

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import android.view.Surface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Captura uma foto JPEG sem interface (sem preview na tela), a partir de um serviço.
 * Por padrão usa a câmera frontal, para registrar quem está com o aparelho.
 */
object CameraCapturer {

    private const val TAG = "RastreioCamera"

    /** Captura uma foto e devolve os bytes JPEG, ou null em caso de falha. */
    @SuppressLint("MissingPermission")
    fun capture(context: Context, preferFront: Boolean = true, timeoutMs: Long = 8000): ByteArray? {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val thread = HandlerThread("cam").apply { start() }
        val handler = Handler(thread.looper)

        var camera: CameraDevice? = null
        var session: CameraCaptureSession? = null
        var reader: ImageReader? = null
        var dummySurface: Surface? = null
        var dummyTexture: SurfaceTexture? = null
        var result: ByteArray? = null
        val done = CountDownLatch(1)

        try {
            val cameraId = pickCamera(manager, preferFront) ?: run {
                Log.e(TAG, "Nenhuma câmera encontrada")
                return null
            }
            val chars = manager.getCameraCharacteristics(cameraId)
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val jpegSize = chooseJpegSize(map?.getOutputSizes(ImageFormat.JPEG))
            val sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0

            val ir = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 1)
            reader = ir
            ir.setOnImageAvailableListener({ r ->
                try {
                    r.acquireLatestImage()?.use { img ->
                        val buf = img.planes[0].buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        result = bytes
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Erro lendo imagem", e)
                } finally {
                    done.countDown()
                }
            }, handler)

            // Surface de preview "fantasma" — alguns aparelhos exigem um alvo de preview.
            dummyTexture = SurfaceTexture(10).apply { setDefaultBufferSize(640, 480) }
            dummySurface = Surface(dummyTexture)

            val openLatch = CountDownLatch(1)
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    camera = device
                    openLatch.countDown()
                }
                override fun onDisconnected(device: CameraDevice) {
                    device.close(); openLatch.countDown(); done.countDown()
                }
                override fun onError(device: CameraDevice, error: Int) {
                    Log.e(TAG, "Erro ao abrir câmera: $error")
                    device.close(); openLatch.countDown(); done.countDown()
                }
            }, handler)

            if (!openLatch.await(timeoutMs, TimeUnit.MILLISECONDS) || camera == null) {
                Log.e(TAG, "Timeout abrindo câmera")
                return null
            }

            val dev = camera!!
            val targets = listOf(dummySurface!!, ir.surface)

            @Suppress("DEPRECATION")
            dev.createCaptureSession(targets, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(cs: CameraCaptureSession) {
                    session = cs
                    try {
                        // 1) Deixa a exposição/foco estabilizarem no preview por um instante.
                        val preview = dev.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                        preview.addTarget(dummySurface!!)
                        preview.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                        preview.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                        cs.setRepeatingRequest(preview.build(), null, handler)

                        handler.postDelayed({
                            try {
                                // 2) Captura still de fato.
                                val still = dev.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                                still.addTarget(ir.surface)
                                still.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                                still.set(CaptureRequest.JPEG_ORIENTATION, sensorOrientation)
                                still.set(CaptureRequest.JPEG_QUALITY, 80.toByte())
                                cs.stopRepeating()
                                cs.capture(still.build(), null, handler)
                            } catch (e: Exception) {
                                Log.e(TAG, "Erro na captura still", e); done.countDown()
                            }
                        }, 1200)
                    } catch (e: Exception) {
                        Log.e(TAG, "Erro configurando preview", e); done.countDown()
                    }
                }
                override fun onConfigureFailed(cs: CameraCaptureSession) {
                    Log.e(TAG, "Falha configurando sessão"); done.countDown()
                }
            }, handler)

            done.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            Log.e(TAG, "Falha geral na captura", e)
        } finally {
            try { session?.close() } catch (_: Exception) {}
            try { camera?.close() } catch (_: Exception) {}
            try { reader?.close() } catch (_: Exception) {}
            try { dummySurface?.release() } catch (_: Exception) {}
            try { dummyTexture?.release() } catch (_: Exception) {}
            thread.quitSafely()
        }
        return result
    }

    private fun pickCamera(manager: CameraManager, preferFront: Boolean): String? {
        var front: String? = null
        var back: String? = null
        for (id in manager.cameraIdList) {
            val facing = manager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.LENS_FACING)
            when (facing) {
                CameraCharacteristics.LENS_FACING_FRONT -> front = front ?: id
                CameraCharacteristics.LENS_FACING_BACK -> back = back ?: id
            }
        }
        return if (preferFront) (front ?: back) else (back ?: front)
    }

    /** Escolhe uma resolução moderada (até ~1280px de largura) para o JPEG não ficar gigante. */
    private fun chooseJpegSize(sizes: Array<Size>?): Size {
        if (sizes.isNullOrEmpty()) return Size(1024, 768)
        val good = sizes.filter { it.width in 640..1280 }
        val pick = (if (good.isNotEmpty()) good else sizes.toList())
            .maxByOrNull { it.width.toLong() * it.height }
        return pick ?: Size(1024, 768)
    }
}
