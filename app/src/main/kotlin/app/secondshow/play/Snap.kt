package app.secondshow.play

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import app.secondshow.model.clock
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Saves the frame on screen to Pictures/Second Show. Needs no permission from Android 10 on. */
suspend fun snap(context: Context, screen: FilmScreen, width: Int, height: Int, title: String, at: Long, withWords: Boolean): Boolean {
    val surface = screen.surface
    if (Build.VERSION.SDK_INT < 29 || !surface.holder.surface.isValid) return false
    val shot = Bitmap.createBitmap(width.coerceIn(16, 4096), height.coerceIn(16, 4096), Bitmap.Config.ARGB_8888)
    val ok = suspendCancellableCoroutine { go ->
        runCatching { PixelCopy.request(surface, shot, { go.resume(it == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper())) }.onFailure { go.resume(false) }
    }
    if (!ok) return false
    if (withWords) screen.paintWords(android.graphics.Canvas(shot))
    return withContext(Dispatchers.IO) {
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$title ${clock(at).replace(':', '.')}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Second Show")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            context.contentResolver.openOutputStream(uri)!!.use { shot.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        }.isSuccess
    }
}
