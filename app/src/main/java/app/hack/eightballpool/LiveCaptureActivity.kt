package app.hack.eightballpool

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class LiveCaptureActivity : AppCompatActivity() {
    private val requestCapture = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val service = Intent(this, LiveTrackingService::class.java).apply {
                action = LiveTrackingService.ACTION_START
                putExtra(LiveTrackingService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(LiveTrackingService.EXTRA_DATA, result.data)
            }
            androidx.core.content.ContextCompat.startForegroundService(this, service)
            Toast.makeText(this, "Élő képernyőkövetés elindult", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(this, "A képernyőmegosztási engedély szükséges a követéshez.", Toast.LENGTH_LONG).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        requestCapture.launch(manager.createScreenCaptureIntent())
    }
}
