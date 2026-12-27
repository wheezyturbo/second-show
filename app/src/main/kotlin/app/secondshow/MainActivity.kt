package app.secondshow

import android.Manifest
import android.graphics.Color
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf

class MainActivity : ComponentActivity() {
    /** A page another part of the app asked for. */
    val wanted = mutableStateOf<String?>(null)

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        val app = application as App
        enableEdgeToEdge()
        if (saved == null) wanted.value = intent.getStringExtra("page")
        setContent {
            val dark = app.prefs.dark()
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            House(dark) { Foyer(app, this) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        wanted.value = intent.getStringExtra("page")
    }

    override fun onStart() {
        super.onStart()
        (application as App).library.refresh()
    }
}

fun permissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}
