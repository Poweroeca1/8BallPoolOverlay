package app.hack.eightballpool

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private val gamePackage = "com.miniclip.eightballpool"
    private var startAfterPermission = false
    private var startLiveAfterPermission = false
    private val gold = Color.rgb(244, 185, 66)
    private val ink = Color.rgb(6, 19, 27)
    private val panel = Color.rgb(12, 39, 49)
    private val white = Color.rgb(242, 247, 248)

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        getNotificationPermission()
        buildDashboard()
    }

    override fun onResume() {
        super.onResume()
        if (startAfterPermission && Settings.canDrawOverlays(this)) {
            startAfterPermission = false
            startHelper()
        }
        if (startLiveAfterPermission && Settings.canDrawOverlays(this)) {
            startLiveAfterPermission = false
            startActivity(Intent(this, LiveCaptureActivity::class.java))
        }
    }

    private fun buildDashboard() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(28), dp(24), dp(24))
            setBackgroundColor(ink)
        }
        val scroll = android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        }
        setContentView(scroll)

        val logo = TextView(this).apply {
            text = "8"
            textSize = 42f
            gravity = Gravity.CENTER
            setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundColor(gold)
            val p = LinearLayout.LayoutParams(dp(82), dp(82))
            p.bottomMargin = dp(18)
            layoutParams = p
        }
        root.addView(logo)

        val title = TextView(this).apply {
            text = "DR.POOL"
            textSize = 30f
            letterSpacing = .16f
            gravity = Gravity.CENTER
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(title)
        root.addView(label("POOL AIMING STUDIO", gold, 12f).apply {
            letterSpacing = .22f
            setPadding(0, dp(4), 0, dp(26))
        })

        val status = TextView(this).apply {
            text = "SHOT PLANNER  •  15 BALLS  •  POWER PREVIEW"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            setPadding(dp(12), dp(16), dp(12), dp(16))
            setBackgroundColor(panel)
        }
        root.addView(status, matchWidth())

        root.addView(label("YOUR TABLE. YOUR ANGLE.", white, 21f).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(28), 0, dp(8))
        })
        root.addView(label(
            "Indíts élő képelemzést: a DR.POOL golyójelölteket keres a képernyőn, és körberajzolja őket az átfedő segédnézetben. A találatok pontossága játékfüggő béta.",
            Color.LTGRAY, 15f
        ).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(24)) })

        val start = actionButton("SEGÉD BEKAPCSOLÁSA")
        root.addView(start, matchWidth())
        start.setOnClickListener { requestOverlayAndStart() }

        val live = actionButton("ÉLŐ AI-KÖVETÉS INDÍTÁSA")
        root.addView(live, matchWidth())
        live.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startLiveAfterPermission = true
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                startActivity(Intent(this, LiveCaptureActivity::class.java))
            }
        }

        val info = actionButton("FUNKCIÓK")
        root.addView(info, matchWidth())
        info.setOnClickListener {
            Toast.makeText(this,
                "Élő képernyőfelvétel • összefüggő képrégiók felismerése • golyójelöltek körberajzolása a játék fölött. A felismerés képfeldolgozás-alapú béta, nem garantáltan pontos AI.",
                Toast.LENGTH_LONG).show()
        }

        root.addView(label(
            "LICENC KÖZPONT\nA licenckezelő panel előkészítés alatt. A szerveres aktiválás még nincs bekötve; ezen a verzión ne vásárolj és ne adj meg fizetős licenckódot.",
            Color.rgb(255, 213, 130), 13f
        ).apply {
            setPadding(dp(16), dp(18), dp(16), dp(18))
            setBackgroundColor(panel)
            gravity = Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1f)
        })
        root.addView(label("DR.POOL • Beta build", Color.GRAY, 11f).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, 0)
        })
    }

    private fun requestOverlayAndStart() {
        if (!Settings.canDrawOverlays(this)) {
            startAfterPermission = true
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(permissionIntent)
        } else {
            startHelper()
        }
    }

    private fun startHelper() {
        val serviceIntent = Intent(this, OverlayService::class.java).apply {
            action = OverlayService.ACTION_START_SERVICE
        }
        ContextCompat.startForegroundService(this, serviceIntent)
        val gameIntent = packageManager.getLaunchIntentForPackage(gamePackage)
        if (gameIntent != null) {
            startActivity(gameIntent)
        } else {
            Toast.makeText(this, "A 8 Ball Pool nincs telepítve.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=$gamePackage")))
        }
    }

    private fun getNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun label(value: String, color: Int, size: Float) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    private fun actionButton(value: String) = Button(this).apply {
        text = value
        textSize = 14f
        isAllCaps = false
        setTextColor(ink)
        setBackgroundColor(gold)
        typeface = Typeface.DEFAULT_BOLD
        minimumHeight = dp(54)
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(14) }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
