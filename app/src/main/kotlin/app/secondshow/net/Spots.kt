package app.secondshow.net

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class Kind(val label: String, val port: Int, val securePort: Int) {
    Smb("Windows share or NAS", 445, 445), Ftp("FTP", 21, 21), Dav("WebDAV", 80, 443)
}

/** A folder on another computer. The password never leaves this class unlocked except to sign in there. */
data class Spot(
    val id: String = UUID.randomUUID().toString().take(8),
    val kind: Kind = Kind.Smb,
    val name: String = "",
    val host: String = "",
    val port: Int = 0,
    val user: String = "",
    val password: String = "",
    val path: String = "",
    val secure: Boolean = false,
    /** The fingerprint of a certificate the owner chose to trust, for a computer that made its own. */
    val pinned: String = "",
) {
    val title: String get() = name.ifBlank { host }
    val realPort: Int get() = if (port > 0) port else if (secure) kind.securePort else kind.port
    val under: String get() = listOf(kind.name.let { if (it == "Dav") "WebDAV" else it.uppercase() }, host + path.trimEnd('/').let { if (it.isEmpty() || it.startsWith("/")) it else "/$it" }).joinToString("  ·  ")
}

class Spots(context: Context) {
    private val sp = context.getSharedPreferences("spots", Context.MODE_PRIVATE)
    private val flow = MutableStateFlow(read())
    val all: StateFlow<List<Spot>> get() = flow

    fun find(id: String): Spot? = flow.value.firstOrNull { it.id == id }

    fun save(spot: Spot) {
        val list = flow.value
        flow.value = if (list.any { it.id == spot.id }) list.map { if (it.id == spot.id) spot else it } else list + spot
        write()
    }

    fun remove(id: String) { flow.value = flow.value.filter { it.id != id }; write() }

    private fun read(): List<Spot> = runCatching {
        val a = JSONArray(sp.getString("list", "[]"))
        (0 until a.length()).mapNotNull { i ->
            runCatching {
                val o = a.getJSONObject(i)
                Spot(
                    o.getString("id"), Kind.valueOf(o.getString("kind")), o.optString("name"), o.getString("host"), o.optInt("port"), o.optString("user"),
                    unlock(o.optString("secret")), o.optString("path"), o.optBoolean("secure"), o.optString("pinned"),
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    private fun write() {
        val a = JSONArray()
        flow.value.forEach { s ->
            a.put(
                JSONObject().put("id", s.id).put("kind", s.kind.name).put("name", s.name).put("host", s.host).put("port", s.port).put("user", s.user)
                    .put("secret", lock(s.password)).put("path", s.path).put("secure", s.secure).put("pinned", s.pinned),
            )
        }
        sp.edit().putString("list", a.toString()).apply()
    }

    /** The key lives in the phone's own key store and can't be copied off it. */
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("spots", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder("spots", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build(),
            )
        }.generateKey()
    }

    private fun lock(text: String): String {
        if (text.isEmpty()) return ""
        return runCatching {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
            Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(c.doFinal(text.toByteArray()), Base64.NO_WRAP)
        }.getOrDefault("")
    }

    private fun unlock(text: String): String {
        if (':' !in text) return ""
        return runCatching {
            val (iv, body) = text.split(':').map { Base64.decode(it, Base64.NO_WRAP) }
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
            String(c.doFinal(body))
        }.getOrDefault("")
    }
}
