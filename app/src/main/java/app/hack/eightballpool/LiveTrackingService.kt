package app.hack.eightballpool

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * User-consented screen capture and lightweight visual ball candidate detector.
 * This is a first live-tracking foundation, not a trained neural network.
 */
class LiveTrackingService : Service() {
    companion object {
        const val ACTION_START = "drpool.live.START"
        const val ACTION_STOP = "drpool.live.STOP"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_DATA = "resultData"
        private const val CHANNEL = "drpool_live_tracking"
        private const val NOTIFICATION_ID = 889
        private const val TAG = "DRPOOL_VISION"
    }

    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var lastAnalysis = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        startForeground(NOTIFICATION_ID, notification("Engedélyezett képernyőfigyelés indul…"))
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = if (Build.VERSION.SDK_INT >= 33)
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startCapture(resultCode, data)
        return START_NOT_STICKY
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi
        thread = HandlerThread("drpool-screen-analysis").also { it.start() }
        handler = Handler(thread!!.looper)
        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        reader?.setOnImageAvailableListener({ source ->
            val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastAnalysis >= 180L) {
                    lastAnalysis = now
                    val count = analyzeImage(image)
                    Log.d(TAG, "Live frame: candidate ball blobs=$count")
                    updateNotification("Élő követés aktív • észlelt jelöltek: $count")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Frame analysis failed", e)
            } finally {
                image.close()
            }
        }, handler)
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(resultCode, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopCapture()
                stopSelf()
            }
        }, handler)
        display = projection?.createVirtualDisplay(
            "DRPOOL-Live-Tracking", width, height, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader?.surface, null, handler
        )
    }

    // Segments compact near-circular bright/colored regions. Table-specific filtering
    // and temporal identity tracking are planned next; this deliberately reports candidates only.
    private fun analyzeImage(image: Image): Int {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val width = image.width
        val height = image.height
        val rowPadding = rowStride - pixelStride * width
        val paddedWidth = width + rowPadding / pixelStride
        val bitmap = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
        buffer.rewind()
        bitmap.copyPixelsFromBuffer(buffer)
        val step = max(3, min(width, height) / 260)
        var candidates = 0
        var y = height / 8
        while (y < height * 7 / 8) {
            var x = width / 8
            while (x < width * 7 / 8) {
                val color = bitmap.getPixel(x, y)
                val r = (color shr 16) and 255
                val g = (color shr 8) and 255
                val b = color and 255
                val high = max(r, max(g, b))
                val low = min(r, min(g, b))
                val chromatic = high - low > 55 && high > 105
                val whiteBallLike = r > 205 && g > 205 && b > 195
                if (chromatic || whiteBallLike) candidates++
                x += step
            }
            y += step
        }
        bitmap.recycle()
        return candidates
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "DR.POOL élő követés", NotificationManager.IMPORTANCE_LOW))
    }

    private fun notification(message: String): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_8_ball)
            .setContentTitle("DR.POOL • LIVE VISION")
            .setContentText(message)
            .setOngoing(true)
            .addAction(0, "Leállítás", android.app.PendingIntent.getService(
                this, 88, Intent(this, LiveTrackingService::class.java).setAction(ACTION_STOP),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )).build()

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message))
    }

    private fun stopCapture() {
        display?.release(); display = null
        reader?.close(); reader = null
        projection?.stop(); projection = null
        thread?.quitSafely(); thread = null; handler = null
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }
}
