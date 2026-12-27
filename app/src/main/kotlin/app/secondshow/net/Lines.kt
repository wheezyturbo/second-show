package app.secondshow.net

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.rapid7.client.dcerpc.mssrvs.ServerService
import com.rapid7.client.dcerpc.transport.SMBTransportFactories
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.EnumSet
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import org.xmlpull.v1.XmlPullParser

private fun join(root: String, path: String) = (root.trim('/') + "/" + path.trim('/')).trim('/')

/** Windows shares, Samba and nearly every NAS. The first folder of a path is the share. */
class SmbLine(private val spot: Spot) : Line {
    private val client = SMBClient(
        SmbConfig.builder().withTimeout(20, TimeUnit.SECONDS).withSoTimeout(30, TimeUnit.SECONDS).withDfsEnabled(false).withMultiProtocolNegotiate(true)
            .withReadBufferSize(1 shl 20).build(),
    )
    private val session: Session = try {
        val name = spot.user.replace('/', '\\')
        val who = when {
            spot.user.isBlank() -> AuthenticationContext.guest()
            '\\' in name -> AuthenticationContext(name.substringAfter('\\'), spot.password.toCharArray(), name.substringBefore('\\'))
            else -> AuthenticationContext(spot.user, spot.password.toCharArray(), "")
        }
        val c = client.connect(spot.host, spot.realPort)
        try { c.authenticate(who) } catch (e: Exception) { if (spot.user.isBlank()) c.authenticate(AuthenticationContext.anonymous()) else throw e }
    } catch (e: Exception) {
        runCatching { client.close() }
        throw plain(e)
    }
    private val shares = HashMap<String, DiskShare>()

    override val alive: Boolean get() = session.connection.isConnected

    private fun <T> at(path: String, work: (DiskShare, String) -> T): T {
        val full = join(spot.path, path)
        val name = full.substringBefore('/')
        try {
            val share = shares.getOrPut(name) { session.connectShare(name) as DiskShare }
            return work(share, full.substringAfter('/', "").replace('/', '\\'))
        } catch (e: Exception) { throw plain(e) }
    }

    override fun list(path: String): List<NetFile> {
        if (join(spot.path, path).isEmpty()) {
            return try {
                ServerService(SMBTransportFactories.SRVSVC.getTransport(session)).shares1.filter { it.type and 0xF == 0 }.map { NetFile(it.netName, "/" + it.netName, true) }
            } catch (e: Exception) { throw IOException("This computer doesn't say which folders it shares. Type the share's name after the address.", e) }
        }
        return at(path) { share, inside ->
            share.list(inside).filter { it.fileName != "." && it.fileName != ".." }.map {
                NetFile(it.fileName, path.trimEnd('/') + "/" + it.fileName, it.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L, it.endOfFile, it.lastWriteTime.toEpochMillis())
            }
        }
    }

    private fun open(share: DiskShare, inside: String) =
        share.openFile(inside, EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null)

    override fun size(path: String): Long = at(path) { share, inside -> open(share, inside).use { it.fileInformation.standardInformation.endOfFile } }

    override fun read(path: String, at: Long): InputStream = at(path) { share, inside ->
        val file = open(share, inside)
        object : InputStream() {
            private var here = at
            override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255 }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                val n = file.read(b, here, off, len)
                if (n > 0) here += n
                return if (n <= 0) -1 else n
            }
            override fun close() = runCatching { file.closeSilently() }.let { }
        }
    }

    override fun close() {
        runCatching { session.close() }
        runCatching { client.close() }
    }

    private fun plain(e: Exception): IOException {
        val status = generateSequence<Throwable>(e) { it.cause }.filterIsInstance<SMBApiException>().firstOrNull()?.status
        return when (status) {
            NtStatus.STATUS_LOGON_FAILURE, NtStatus.STATUS_ACCOUNT_DISABLED, NtStatus.STATUS_PASSWORD_EXPIRED, NtStatus.STATUS_LOGON_TYPE_NOT_GRANTED -> NotAllowed("The name or password isn't right.")
            NtStatus.STATUS_ACCESS_DENIED -> NotAllowed("That computer doesn't let you in here.")
            NtStatus.STATUS_OBJECT_NAME_NOT_FOUND, NtStatus.STATUS_OBJECT_PATH_NOT_FOUND, NtStatus.STATUS_BAD_NETWORK_NAME -> FileNotFoundException("There is no such folder there.")
            else -> e as? IOException ?: IOException(e.message ?: "The connection dropped", e)
        }
    }
}

/** FTP, and FTP over TLS. */
class FtpLine(private val spot: Spot) : Line {
    private val ftp: FTPClient = if (spot.secure) FTPSClient(spot.realPort == 990) else FTPClient()

    init {
        try {
            ftp.connectTimeout = 12_000
            ftp.defaultTimeout = 20_000
            ftp.controlEncoding = "UTF-8"
            ftp.autodetectUTF8 = true
            ftp.connect(spot.host, spot.realPort)
            ftp.soTimeout = 25_000
            ftp.setDataTimeout(java.time.Duration.ofSeconds(25))
            if (!FTPReply.isPositiveCompletion(ftp.replyCode)) throw IOException("That computer turned the connection down.")
            if (!ftp.login(spot.user.ifBlank { "anonymous" }, spot.password.ifEmpty { if (spot.user.isBlank()) "guest" else "" })) throw NotAllowed("The name or password isn't right.")
            (ftp as? FTPSClient)?.let { it.execPBSZ(0); it.execPROT("P") }
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)
            ftp.bufferSize = 256 * 1024
        } catch (e: Exception) {
            runCatching { ftp.disconnect() }
            throw e as? IOException ?: IOException(e.message, e)
        }
    }

    override val alive: Boolean get() = ftp.isConnected && runCatching { ftp.sendNoOp() }.getOrDefault(false)

    private fun full(path: String) = "/" + join(spot.path, path)

    override fun list(path: String): List<NetFile> {
        val files = runCatching { ftp.mlistDir(full(path)) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: ftp.listFiles(full(path))
        if (files.isEmpty() && !FTPReply.isPositiveCompletion(ftp.replyCode)) throw FileNotFoundException("There is no such folder there.")
        return files.filterNotNull().filter { it.name != null && it.name != "." && it.name != ".." && it.rawListing?.contains("type=cdir") != true && it.rawListing?.contains("type=pdir") != true }.map {
            val name = it.name.trimEnd('/').substringAfterLast('/')
            NetFile(name, path.trimEnd('/') + "/" + name, it.isDirectory || it.isSymbolicLink && '.' !in name, it.size, it.timestamp?.timeInMillis ?: 0)
        }
    }

    override fun size(path: String): Long {
        ftp.getSize(full(path))?.trim()?.toLongOrNull()?.let { return it }
        return list(path.substringBeforeLast('/')).firstOrNull { it.name == path.substringAfterLast('/') }?.size ?: throw FileNotFoundException("This file isn't there any more.")
    }

    override fun read(path: String, at: Long): InputStream {
        ftp.setFileType(FTP.BINARY_FILE_TYPE)
        ftp.restartOffset = at
        val s = ftp.retrieveFileStream(full(path)) ?: throw if (ftp.replyCode == 550) FileNotFoundException("This file isn't there any more.") else IOException("FTP ${ftp.replyString}")
        return object : java.io.FilterInputStream(s) {
            override fun read(b: ByteArray, off: Int, len: Int) = s.read(b, off, len)
            // Stopping halfway leaves the talk with the other side in an odd place. A new line is cleaner.
            override fun close() { runCatching { s.close() }; runCatching { ftp.disconnect() } }
        }
    }

    override fun close() { runCatching { ftp.disconnect() } }
}

/** WebDAV: Nextcloud, many NAS boxes, rclone, and plain web servers that offer it. */
class DavLine(private val spot: Spot) : Line {
    private val client: OkHttpClient = base.newBuilder().authenticator(Digest(spot)).apply {
        if (spot.secure && spot.pinned.isNotEmpty()) {
            val pin = Pin(spot.pinned)
            val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(pin), SecureRandom()) }
            sslSocketFactory(tls.socketFactory, pin)
            hostnameVerifier { _, session -> runCatching { print(session.peerCertificates[0] as X509Certificate) == spot.pinned }.getOrDefault(false) }
        }
    }.build()

    override val alive = true

    private fun url(path: String, folder: Boolean = false): HttpUrl = HttpUrl.Builder().scheme(if (spot.secure) "https" else "http").host(spot.host).port(spot.realPort).apply {
        join(spot.path, path).split('/').filter { it.isNotEmpty() }.forEach { addPathSegment(it) }
        if (folder) addPathSegment("")
    }.build()

    private fun ask(url: HttpUrl, change: Request.Builder.() -> Unit): Response {
        val b = Request.Builder().url(url)
        if (spot.user.isNotEmpty() && spot.secure) b.header("Authorization", Credentials.basic(spot.user, spot.password, Charsets.UTF_8))
        val r = client.newCall(b.apply(change).build()).execute()
        if (r.isSuccessful) return r
        r.close()
        throw when (r.code) {
            401 -> NotAllowed("The name or password isn't right.")
            403 -> NotAllowed("That computer doesn't let you in here.")
            404, 410 -> FileNotFoundException("There is no such folder there.")
            405, 501 -> IOException("That address isn't a WebDAV folder.")
            else -> IOException("The other side answered ${r.code}.")
        }
    }

    private fun find(path: String, depth: Int): List<NetFile> {
        val body = """<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>"""
        val at = url(path, depth == 1)
        val xml = ask(at) { method("PROPFIND", body.toRequestBody("application/xml; charset=utf-8".toMediaType())); header("Depth", "$depth") }.use { it.body.string() }
        return parse(xml, at, path)
    }

    override fun list(path: String): List<NetFile> = find(path, 1).filter { it.path != "." }

    override fun size(path: String): Long = runCatching { find(path, 0).firstOrNull { !it.dir }?.size?.takeIf { it > 0 } }.getOrNull()
        ?: ask(url(path)) { head() }.use { it.header("Content-Length")?.toLongOrNull() ?: -1 }

    override fun read(path: String, at: Long): InputStream {
        val r = ask(url(path)) { if (at > 0) header("Range", "bytes=$at-") }
        val s = r.body.byteStream()
        if (at > 0 && r.code == 200) {
            // This server doesn't know how to start halfway. Read up to there, if it isn't far.
            if (at > 64L * 1024 * 1024) { r.close(); throw IOException("This server can't start a film halfway.") }
            var left = at
            while (left > 0) { val n = s.skip(left); if (n <= 0) { if (s.read() < 0) break; left-- } else left -= n }
        }
        return s
    }

    override fun close() = Unit

    private class Pin(private val print: String) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = throw java.security.cert.CertificateException("not used")
        override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) {
            if (print(chain[0]) != print) throw java.security.cert.CertificateException("This isn't the certificate you chose to trust.")
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    /** Answers both ways a web server can ask for a password. The older one never sends the password itself. */
    private class Digest(private val spot: Spot) : Authenticator {
        private var count = 0
        override fun authenticate(route: Route?, response: Response): Request? {
            if (spot.user.isEmpty()) return null
            val asked = response.headers("WWW-Authenticate")
            val digest = asked.firstOrNull { it.startsWith("Digest", true) }
            val before = response.request.header("Authorization")
            if (digest == null) {
                if (before != null || asked.none { it.startsWith("Basic", true) }) return null
                return response.request.newBuilder().header("Authorization", Credentials.basic(spot.user, spot.password, Charsets.UTF_8)).build()
            }
            if (before?.startsWith("Digest") == true && "stale=true" !in digest.lowercase()) return null
            fun part(k: String) = Regex("$k=\"?([^\",]+)\"?", RegexOption.IGNORE_CASE).find(digest)?.groupValues?.get(1)
            val realm = part("realm") ?: ""
            val nonce = part("nonce") ?: return null
            val name = part("algorithm")?.uppercase() ?: "MD5"
            fun h(t: String) = MessageDigest.getInstance(if (name.startsWith("SHA-256")) "SHA-256" else "MD5").digest(t.toByteArray()).joinToString("") { "%02x".format(it) }
            val uri = response.request.url.encodedPath + (response.request.url.encodedQuery?.let { "?$it" } ?: "")
            val nc = "%08x".format(++count)
            val mine = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
            var a1 = h("${spot.user}:$realm:${spot.password}")
            if (name.endsWith("-SESS")) a1 = h("$a1:$nonce:$mine")
            val a2 = h("${response.request.method}:$uri")
            val qop = part("qop")?.let { if ("auth" in digest) "auth" else null }
            val answer = if (qop != null) h("$a1:$nonce:$nc:$mine:$qop:$a2") else h("$a1:$nonce:$a2")
            val out = buildString {
                append("Digest username=\"${spot.user}\", realm=\"$realm\", nonce=\"$nonce\", uri=\"$uri\", response=\"$answer\", algorithm=$name")
                if (qop != null) append(", qop=$qop, nc=$nc, cnonce=\"$mine\"")
                part("opaque")?.let { append(", opaque=\"$it\"") }
            }
            return response.request.newBuilder().header("Authorization", out).build()
        }
    }

    companion object {
        private val base = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build()

        private fun print(c: X509Certificate) = MessageDigest.getInstance("SHA-256").digest(c.encoded).joinToString("") { "%02x".format(it) }

        /** The fingerprint of the certificate a server shows, for its owner to accept. Nothing else is sent to it. */
        fun fingerprint(host: String, port: Int): String {
            var seen: X509Certificate? = null
            val look = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = throw java.security.cert.CertificateException("not used")
                override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) { seen = chain[0]; throw java.security.cert.CertificateException("only looking") }
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(look), SecureRandom()) }
            runCatching { (tls.socketFactory.createSocket() as javax.net.ssl.SSLSocket).use { it.connect(java.net.InetSocketAddress(host, port), 10_000); it.soTimeout = 10_000; it.startHandshake() } }
            return seen?.let(::print) ?: throw IOException("That computer didn't show a certificate.")
        }

        fun parse(xml: String, at: HttpUrl, path: String): List<NetFile> {
            val p = android.util.Xml.newPullParser()
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            p.setInput(xml.reader())
            val out = ArrayList<NetFile>()
            var href = ""
            var size = 0L
            var dir = false
            var time = 0L
            while (true) {
                when (p.next()) {
                    XmlPullParser.END_DOCUMENT -> return out
                    XmlPullParser.START_TAG -> when (p.name) {
                        "response" -> { href = ""; size = 0; dir = false; time = 0 }
                        "href" -> href = p.nextText().trim()
                        "getcontentlength" -> size = p.nextText().trim().toLongOrNull() ?: 0
                        "collection" -> dir = true
                        "getlastmodified" -> time = runCatching {
                            java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US).parse(p.nextText().trim())!!.time
                        }.getOrDefault(0)
                    }
                    XmlPullParser.END_TAG -> if (p.name == "response" && href.isNotEmpty()) {
                        val url = at.resolve(href) ?: continue
                        val parts = url.pathSegments.filter { it.isNotEmpty() }
                        val own = at.pathSegments.filter { it.isNotEmpty() }
                        if (parts == own) out += NetFile(parts.lastOrNull() ?: "", ".", dir, size, time)
                        else if (parts.size == own.size + 1) out += NetFile(parts.last(), path.trimEnd('/') + "/" + parts.last(), dir, size, time)
                    }
                }
            }
        }
    }
}
