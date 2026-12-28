package com.wolfplayz.obsremote.preview

import android.content.Context
import android.graphics.Bitmap
import android.net.wifi.WifiManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.wolfplayz.obsremote.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer

/**
 * Real-time preview receiver using the NDI SDK (optional build).
 * Enable with -Pndi.sdk.dir=/path/to/ndi-sdk when building (see README).
 *
 * Frames arrive as BGRA in a direct ByteBuffer from JNI; BGRA byte order matches
 * Android's ARGB_8888 bitmap memory layout, so pixels are copied straight into a
 * reused Bitmap with no conversion.
 */
class NdiPreviewEngine(
    private val context: Context,
    private val sourceFilter: String,
    private val extraIps: String = "",
    private val onFrame: (ImageBitmap) -> Unit,
    private val onError: (String) -> Unit,
) {
    private var handle: Long = 0
    private var job: Job? = null
    private var buffer: ByteBuffer? = null
    private var bitmap: Bitmap? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    val isSupported: Boolean get() = BuildConfig.HAS_NDI

    fun start(scope: CoroutineScope) {
        if (!BuildConfig.HAS_NDI) {
            onError("This build does not include the NDI SDK")
            return
        }
        // Android's Wi-Fi driver filters multicast/broadcast (mDNS discovery)
        // unless the app holds a multicast lock — without it the NDI finder
        // sees nothing on a real device.
        multicastLock = try {
            val wm = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as WifiManager
            wm.createMulticastLock("obsremote-ndi").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (t: Throwable) {
            null  // e.g. Wi-Fi unavailable — discovery may still work on ethernet
        }
        handle = try {
            nativeStart(sourceFilter, extraIps)
        } catch (e: UnsatisfiedLinkError) {
            onError("NDI library failed to load: ${e.message}")
            return
        }
        if (handle == 0L) {
            onError("No NDI source found on the network${sourceFilter.ifEmpty { "" }}")
            return
        }
        job = scope.launch(Dispatchers.IO) {
            val wh = IntArray(2)
            while (isActive && handle != 0L) {
                try {
                    var buf = buffer
                    var ret = if (buf == null) {
                        nativeFetch(handle, null, 0, wh)
                    } else {
                        nativeFetch(handle, buf, buf.capacity(), wh)
                    }
                    if (ret < 0) {
                        // Buffer too small (or first call): -ret is the required byte count.
                        buf = ByteBuffer.allocateDirect(-ret)
                        buffer = buf
                        ret = nativeFetch(handle, buf, buf.capacity(), wh)
                    }
                    if (ret == 1) {
                        val w = wh[0]
                        val h = wh[1]
                        if (w > 0 && h > 0 && buf != null) {
                            val bmp = bitmap?.takeIf { it.width == w && it.height == h }
                                ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap = it }
                            buf.clear()
                            buf.limit(w * h * 4)
                            bmp.copyPixelsFromBuffer(buf)
                            onFrame(bmp.asImageBitmap())
                        }
                    } else {
                        delay(10)
                    }
                } catch (e: Throwable) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    onError("NDI receive error: ${e.message}")
                    delay(1000)
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        buffer = null
        bitmap = null
        if (handle != 0L) {
            try {
                nativeStop(handle)
            } catch (_: Exception) {
            }
            handle = 0
        }
        multicastLock?.let { lock ->
            try {
                if (lock.isHeld) lock.release()
            } catch (_: Exception) {
            }
        }
        multicastLock = null
    }

    private external fun nativeStart(sourceFilter: String, extraIps: String): Long
    private external fun nativeFetch(handle: Long, buffer: ByteBuffer?, capacity: Int, outWh: IntArray): Int
    private external fun nativeStop(handle: Long)

    companion object {
        init {
            if (BuildConfig.HAS_NDI) {
                System.loadLibrary("obsremote_ndi")
            }
        }
    }
}
