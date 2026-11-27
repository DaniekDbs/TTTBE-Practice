package ph.tttbe.app

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

internal const val releaseRepo = "DaniekDbs/TTTBE-Practice"
internal const val publisher = "c48878d3badf865e2bff3670a30938b04ea0eb79435b383552445e4f6939258b"
private const val maxApk = 128L * 1024 * 1024
private const val dayMillis = 86_400_000L
private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

data class EditionRelease(val tag: String, val code: Long, val digest: String, val bytes: Long) {
    val name get() = tag.removePrefix("v")
    val url get() = "https://github.com/$releaseRepo/releases/download/$tag/TTTBE-Practice-$code.apk"
    companion object {
        fun read(raw: String): EditionRelease {
            val json = JSONObject(raw)
            require(!json.getBoolean("draft") && !json.getBoolean("prerelease"))
            val tag = json.getString("tag_name"); require(Regex("v[0-9]+\\.[0-9]+\\.[0-9]+").matches(tag))
            val assets = json.getJSONArray("assets")
            val pattern = Regex("TTTBE-Practice-([1-9][0-9]*)\\.apk")
            val asset = (0 until assets.length()).map(assets::getJSONObject).single { pattern.matches(it.getString("name")) }
            val code = pattern.matchEntire(asset.getString("name"))!!.groupValues[1].toLong()
            val hash = asset.getString("digest"); require(Regex("sha256:[a-f0-9]{64}").matches(hash))
            val result = EditionRelease(tag, code, hash.substringAfter(':'), asset.getLong("size"))
            require(code <= Int.MAX_VALUE && result.bytes in 1..maxApk && asset.getString("browser_download_url") == result.url)
            return result
        }
    }
}

private class HttpFailure(val status: Int, val retry: Long): IOException()
private fun <Result> readRemote(address: String, asset: Boolean, reader: (InputStream) -> Result): Result {
    var url = URL(address)
    repeat(5) {
        val allowed = if (asset) setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com") else setOf("api.github.com")
        require(url.protocol == "https" && url.host in allowed && url.userInfo == null && url.port in setOf(-1,443))
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false; connection.connectTimeout = 8000; connection.readTimeout = 15000
            connection.setRequestProperty("User-Agent", "TTTBE-Practice-Updates")
            if (!asset) connection.setRequestProperty("Accept", "application/vnd.github+json")
            val status = connection.responseCode
            if (status in setOf(301,302,303,307,308)) url = URL(url, requireNotNull(connection.getHeaderField("Location")))
            else if (status != 200) {
                val retry = connection.getHeaderField("Retry-After")?.toLongOrNull()?.coerceIn(1,86400)?.let { System.currentTimeMillis() + it*1000 }
                    ?: connection.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()?.times(1000) ?: 0
                throw HttpFailure(status,retry)
            } else return connection.inputStream.use(reader)
        } finally { connection.disconnect() }
    }
    throw IOException("Too many redirects")
}

private fun copyBounded(input: InputStream, output: OutputStream, limit: Long, digest: MessageDigest? = null): Long {
    var written = 0L; val buffer = ByteArray(32 * 1024)
    while (true) {
        val count = input.read(buffer); if (count < 0) return written
        written += count; require(written <= limit); output.write(buffer,0,count); digest?.update(buffer,0,count)
    }
}

internal interface ReleaseSource {
    fun latest(): String
    fun download(release: EditionRelease, destination: File)
}
private object GitHubEditions: ReleaseSource {
    override fun latest() = readRemote("https://api.github.com/repos/$releaseRepo/releases/latest",false) { input -> java.io.ByteArrayOutputStream().use { copyBounded(input,it,512*1024); it.toString("UTF-8") } }
    override fun download(release: EditionRelease, destination: File) = readRemote(release.url,true) { input -> destination.outputStream().use { require(copyBounded(input,it,release.bytes)==release.bytes) } }
}
data class EditionStatus(val release: EditionRelease?, val checked: Long, val automatic: Boolean, val message: String = "", val busy: Boolean = false, val ready: Boolean = false)

class EditionUpdates internal constructor(private val app: Context, private val source: ReleaseSource, preferences: String) {
    constructor(app: Context): this(app, GitHubEditions, "edition-updates")
    private val prefs = app.getSharedPreferences(preferences,Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor()
    private val installed = app.packageManager.getPackageInfo(app.packageName,0)
    val installedName: String = installed.versionName.orEmpty()
    val installedCode = installed.longVersionCode
    private val directory get() = File(app.cacheDir,"verified-edition")
    val file get() = File(directory,"practice.apk")
    private fun cached() = prefs.getString("latest",null)?.let { runCatching { EditionRelease.read(it) }.getOrNull() }
    val state = MutableStateFlow(EditionStatus(cached(),prefs.getLong("checked",0),prefs.getBoolean("auto",true),prefs.getString("status",null).orEmpty()))
    @Synchronized private fun update(change: (EditionStatus)->EditionStatus) { state.value = change(state.value) }
    fun automatic(value: Boolean) { prefs.edit().putBoolean("auto",value).apply(); update { it.copy(automatic=value) } }
    fun announced(code: Long) = prefs.getLong("announced",0) >= code
    fun markAnnounced(code: Long) { prefs.edit().putLong("announced",code).apply() }

    @Synchronized fun check(manual: Boolean) {
        val now = System.currentTimeMillis(); val last = prefs.getLong("attempt",0)
        if (state.value.busy || (!manual && (!state.value.automatic || now-last in 0 until dayMillis))) return
        if (now < prefs.getLong("retry",0)) { update { it.copy(message="GitHub is busy. Check again later.") }; return }
        prefs.edit().putLong("attempt",now).apply(); update { it.copy(busy=true,message="Checking GitHub…") }
        worker.execute {
            try {
                val raw = source.latest()
                val release = EditionRelease.read(raw); val checked = System.currentTimeMillis()
                val message = if(release.code>installedCode) "A new edition is available." else "You’re up to date."
                prefs.edit().putString("latest",raw).putLong("checked",checked).putString("status",message).remove("retry").apply()
                update { it.copy(release=release,checked=checked,busy=false,message=message,ready=it.ready && it.release==release) }
            } catch (failure: Exception) {
                val message = when(failure) {
                    is HttpFailure -> when(failure.status) { 404 -> "No public stable release was found."; 403,429 -> { prefs.edit().putLong("retry",maxOf(now+60_000,failure.retry.coerceAtMost(now+dayMillis))).apply(); "GitHub is busy. Check again later." }; else -> "GitHub is unavailable. Check again later." }
                    is IOException -> "Offline or GitHub is unreachable. Your review still works."
                    else -> "Couldn’t verify this release. Check again later."
                }; prefs.edit().putString("status",message).apply(); update { it.copy(busy=false,message=message,ready=false) }
            }
        }
    }

    internal fun verify(archive: File, release: EditionRelease) {
        require(archive.length()==release.bytes)
        val sha = MessageDigest.getInstance("SHA-256"); archive.inputStream().use { source -> val buffer=ByteArray(32768); while(true){val count=source.read(buffer);if(count<0)break;sha.update(buffer,0,count)} }
        require(sha.digest().hex()==release.digest)
        val info = requireNotNull(app.packageManager.getPackageArchiveInfo(archive.path,PackageManager.GET_SIGNING_CERTIFICATES))
        require(info.packageName==app.packageName && info.longVersionCode==release.code && release.code>installedCode)
        val signer = requireNotNull(info.signingInfo).apkContentsSigners.single()
        require(MessageDigest.getInstance("SHA-256").digest(signer.toByteArray()).hex()==publisher)
    }
    @Synchronized fun fetch(onReady: ()->Unit) {
        val current = state.value; val release = current.release ?: return
        if(current.busy || release.code<=installedCode) return
        update { it.copy(busy=true,message=if(current.ready) "Checking installer…" else "Downloading and verifying ${release.name}…") }
        worker.execute {
            val temp = File(app.cacheDir,"edition-download.part")
            try {
                if (!current.ready || !file.exists()) {
                    source.download(release,temp)
                    verify(temp,release); directory.mkdirs(); Files.move(temp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING)
                } else verify(file,release)
                update { it.copy(busy=false,ready=true,message="Verified. Android will ask before installing.") }; onReady()
            } catch (failure: Exception) { update { it.copy(busy=false,ready=false,message=if(failure is IOException) "Download interrupted. Try again when connected." else "Couldn’t verify this download. Nothing was installed.") } }
            finally { temp.delete() }
        }
    }
}
