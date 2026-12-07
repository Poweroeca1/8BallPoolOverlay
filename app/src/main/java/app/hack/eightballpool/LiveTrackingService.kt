package app.hack.eightballpool

import android.app.*
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import java.util.ArrayDeque
import kotlin.math.max
import kotlin.math.min

/** Consent-based visual ball candidate detector. Visual guidance only; never controls the game. */
class LiveTrackingService : Service() {
    companion object {
        const val ACTION_START = "drpool.live.START"
        const val ACTION_STOP = "drpool.live.STOP"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_DATA = "resultData"
        private const val CHANNEL = "drpool_live_tracking"
        private const val NOTIFICATION_ID = 889
    }
    private data class Ball(val x: Float, val y: Float, val radius: Float, val white: Boolean)
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var guideView: LiveGuideView? = null
    private var lastAnalysis = 0L
    private var stopping = false
    private val wm by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopCapture(); stopSelf(); return START_NOT_STICKY }
        createChannel()
        startForeground(NOTIFICATION_ID, notification("Élő képelemzés indul…"))
        val code = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = if (Build.VERSION.SDK_INT >= 33)
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        startCapture(code, data)
        return START_NOT_STICKY
    }

    private fun startCapture(code: Int, data: Intent) {
        val m = resources.displayMetrics
        thread = HandlerThread("drpool-vision").also { it.start() }
        handler = Handler(thread!!.looper)
        if (Settings.canDrawOverlays(this)) {
            guideView = LiveGuideView()
            val p = WindowManager.LayoutParams(
                -1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START }
            try { wm.addView(guideView, p) } catch (_: Exception) { guideView = null }
        }
        reader = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 3)
        reader!!.setOnImageAvailableListener({ src ->
            val image = src.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastAnalysis > 160L) {
                    lastAnalysis = now
                    val balls = detectBalls(image)
                    val w = image.width; val h = image.height
                    handler?.post { guideView?.update(balls, w, h) }
                    updateNotification("Élő követés • golyójelöltek: " + balls.size)
                }
            } catch (e: Exception) { android.util.Log.e("DRPOOL", "Vision frame failed", e) }
            finally { image.close() }
        }, handler)
        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mgr.getMediaProjection(code, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                if (!stopping) { handler?.post { stopCapture(); stopSelf() } }
            }
        }, handler)
        display = projection?.createVirtualDisplay(
            "DRPOOL-Live-Vision", m.widthPixels, m.heightPixels, m.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader?.surface, null, handler
        )
    }

    // Downsampled connected-component analysis; rejects green felt and elongated regions.
    private fun detectBalls(image: Image): List<Ball> {
        val plane = image.planes[0]
        val buf = plane.buffer
        val step = max(3, min(image.width, image.height) / 360)
        val gw = image.width / step; val gh = image.height / step
        if (gw < 2 || gh < 2) return emptyList()
        val mask = BooleanArray(gw * gh)
        val whites = BooleanArray(gw * gh)
        for (y in 0 until gh) for (x in 0 until gw) {
            val off = y * step * plane.rowStride + x * step * plane.pixelStride
            if (off + 2 >= buf.limit()) continue
            val r = buf.get(off).toInt() and 255
            val g = buf.get(off + 1).toInt() and 255
            val b = buf.get(off + 2).toInt() and 255
            val hi = max(r, max(g, b)); val lo = min(r, min(g, b))
            val white = r > 190 && g > 190 && b > 180 && hi - lo < 75
            val color = hi > 115 && hi - lo > 65 && !(g > r * 1.12f && g > b * 1.10f)
            val i = y * gw + x
            mask[i] = white || color
            whites[i] = white
        }
        val seen = BooleanArray(mask.size)
        val q = ArrayDeque<Int>()
        val out = ArrayList<Ball>()
        for (start in mask.indices) {
            if (!mask[start] || seen[start]) continue
            q.clear(); q.add(start); seen[start] = true
            var n = 0; var sx = 0f; var sy = 0f; var whiteN = 0
            var minX = gw; var maxX = 0; var minY = gh; var maxY = 0
            while (q.isNotEmpty()) {
                val i = q.removeFirst(); val x = i % gw; val y = i / gw
                n++; sx += x; sy += y
                minX = min(minX, x); maxX = max(maxX, x)
                minY = min(minY, y); maxY = max(maxY, y)
                if (whites[i]) whiteN++
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx !in 0 until gw || ny !in 0 until gh) continue
                    val ni = ny * gw + nx
                    if (mask[ni] && !seen[ni]) { seen[ni] = true; q.add(ni) }
                }
            }
            val bw = maxX - minX + 1; val bh = maxY - minY + 1
            val ratio = bw.toFloat() / max(1, bh)
            val diameter = (bw + bh) * .5f * step
            if (n in 5..260 && ratio in .55f..1.8f && diameter in 12f..105f) {
                out.add(Ball(sx / n * step, sy / n * step, diameter * .52f, whiteN > n * .55f))
            }
        }
        return out.sortedByDescending { it.radius }.take(20)
    }

    private inner class LiveGuideView : View(this@LiveTrackingService) {
        private val ring = Paint(3).apply { style = Paint.Style.STROKE; strokeWidth = 4f; color = Color.rgb(255,195,55) }
        private val cue = Paint(3).apply { style = Paint.Style.STROKE; strokeWidth = 4f; color = Color.WHITE }
        private val label = Paint(3).apply { color = Color.WHITE; textSize = 24f; setShadowLayer(5f,1f,1f,Color.BLACK) }
        private var balls: List<Ball> = emptyList()
        private var sourceW = 1; private var sourceH = 1
        fun update(items: List<Ball>, w: Int, h: Int) { balls = items; sourceW = w; sourceH = h; postInvalidate() }
        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            val sx = width.toFloat() / sourceW; val sy = height.toFloat() / sourceH
            balls.forEachIndexed { index, b ->
                val x = b.x * sx; val y = b.y * sy
                val p = if (b.white) cue else ring
                c.drawCircle(x, y, b.radius * (sx + sy) * .5f, p)
                c.drawCircle(x, y, 3f, p)
                c.drawText(if (b.white) "FEHÉR" else "#" + (index + 1), x + 12f, y - 10f, label)
            }

            // Live geometric shot suggestion from the detected screen positions.
            val mapped = balls.mapIndexed { index, b ->
                ShotPhysics.Ball(index, ShotPhysics.Point(b.x * sx, b.y * sy),
                    b.radius * (sx + sy) * .5f, b.white)
            }
            val insetX = width * .045f
            val insetY = height * .12f
            val bounds = ShotPhysics.Bounds(insetX, insetY, width - insetX, height - insetY)
            val guide = ShotPhysics.bestGuide(mapped, bounds)
            if (guide != null) {
                val aim = Paint(3).apply { color = Color.rgb(255, 195, 55); strokeWidth = 5f; style = Paint.Style.STROKE }
                val path = Paint(3).apply { color = Color.rgb(40, 220, 170); strokeWidth = 5f; style = Paint.Style.STROKE }
                val ghost = Paint(3).apply { color = Color.rgb(255, 195, 55); strokeWidth = 3f; style = Paint.Style.STROKE }
                c.drawLine(guide.cue.x, guide.cue.y, guide.ghost.x, guide.ghost.y, aim)
                c.drawCircle(guide.ghost.x, guide.ghost.y, (balls.firstOrNull { it.white }?.radius ?: 16f) * sx, ghost)
                c.drawLine(guide.objectBall.x, guide.objectBall.y, guide.objectEnd.x, guide.objectEnd.y, path)
                c.drawLine(guide.ghost.x, guide.ghost.y, guide.cueEnd.x, guide.cueEnd.y, cue)
                c.drawCircle(guide.pocket.x, guide.pocket.y, 13f, path)
                c.drawText("CÉLZÁSI JAVASLAT  " + (guide.confidence * 100).toInt() + "%", insetX + 8f, insetY + 28f, label)
            }
        }
    }

    private fun createChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "DR.POOL élő követés", NotificationManager.IMPORTANCE_LOW))
    }
    private fun notification(message: String): Notification =
        NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_8_ball)
            .setContentTitle("DR.POOL • LIVE VISION").setContentText(message).setOngoing(true)
            .addAction(0, "Leállítás", android.app.PendingIntent.getService(
                this, 88, Intent(this, LiveTrackingService::class.java).setAction(ACTION_STOP),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)).build()
    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message))
    }
    private fun stopCapture() {
        if (stopping && projection == null && display == null) return
        stopping = true
        display?.release(); display = null
        reader?.setOnImageAvailableListener(null, null); reader?.close(); reader = null
        val old = projection; projection = null; old?.stop()
        guideView?.let { try { wm.removeView(it) } catch (_: Exception) {} }; guideView = null
        thread?.quitSafely(); thread = null; handler = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }
    override fun onDestroy() { stopCapture(); super.onDestroy() }
}
