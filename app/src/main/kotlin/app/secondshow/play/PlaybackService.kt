package app.secondshow.play

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.secondshow.App
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.launch

/** Keeps the sound going when the app is out of sight, and gives Android the playback controls to show. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as App
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        session = MediaSession.Builder(this, app.playback.player).setSessionActivity(open).setBitmapLoader(StillLoader(app)).build()
        app.playback.onSwitch = { session?.player = it }
    }

    override fun onGetSession(info: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        (application as App).playback.close()
        stopSelf()
    }

    override fun onDestroy() {
        (application as App).playback.onSwitch = {}
        session?.release()
        session = null
        super.onDestroy()
    }

    /** The notification shows the same still as the library. */
    private class StillLoader(private val app: App) : BitmapLoader {
        override fun supportsMimeType(mimeType: String) = mimeType.startsWith("image/")

        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
            BitmapFactory.decodeByteArray(data, 0, data.size)?.let { Futures.immediateFuture(it) } ?: Futures.immediateFailedFuture(IllegalArgumentException("not a picture"))

        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
            val film = app.playback.now.value.film?.takeIf { it.uri == uri.toString() } ?: return Futures.immediateFailedFuture(IllegalStateException("no still"))
            val out = SettableFuture.create<Bitmap>()
            app.scope.launch { app.stills.load(film)?.let { out.set(it) } ?: out.setException(IllegalStateException("no still")) }
            return out
        }
    }
}
