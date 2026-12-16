package sg.eventradar.app.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import sg.eventradar.app.BuildConfig
import sg.eventradar.core.OkHttpFetcher
import sg.eventradar.core.Updates
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Checks GitHub for a newer version of Eventually, downloads it and hands it to Android's installer,
 * so the app can update itself without the website. Android always shows its own "Update this app?"
 * screen, and only installs the update when it is signed with the same key as the installed app.
 */
object Updater {
    sealed interface Step {
        data object Idle : Step
        data class Downloading(val progress: Float) : Step
        data object Installing : Step
        data class Failed(val message: String) : Step
    }

    private const val PREFS = "updates"
    private const val CHECK_EVERY_MS = 6 * 3_600_000L

    private val _available = MutableStateFlow<Updates.Release?>(null)
    /** The newer release, or null when this is the latest version. */
    val available: StateFlow<Updates.Release?> = _available

    private val _step = MutableStateFlow<Step>(Step.Idle)
    val step: StateFlow<Step> = _step

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking

    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).followRedirects(true).build()
    }

    val current: String get() = BuildConfig.VERSION_NAME

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Version the user chose "Later" for: the banner stays hidden for it, but Settings still offers it. */
    fun skipped(c: Context): String? = prefs(c).getString("skipped", null)
    fun skip(c: Context, version: String) = prefs(c).edit().putString("skipped", version).apply()

    fun lastCheckMs(c: Context): Long = prefs(c).getLong("checked", 0)

    /**
     * Asks GitHub for the latest release (at most every 6 hours unless [force]). Returns the newer
     * release, or null. Never throws: a failed check just means "try again later".
     */
    suspend fun check(c: Context, force: Boolean = false): Updates.Release? = withContext(Dispatchers.IO) {
        val p = prefs(c)
        if (!force && System.currentTimeMillis() - p.getLong("checked", 0) < CHECK_EVERY_MS) {
            // Checked recently: use what that check found, so the banner survives the app being closed.
            if (_available.value == null) _available.value = cached(c)?.takeIf { Updates.isNewer(it.version, current) }
            return@withContext _available.value
        }
        _checking.value = true
        try {
            val r = runCatching { Updates.parse(OkHttpFetcher().get(Updates.LATEST_URL)) }.getOrNull()
            val newer = r?.takeIf { Updates.isNewer(it.version, current) }
            if (r != null) {
                p.edit().putLong("checked", System.currentTimeMillis())
                    .putString("version", newer?.version).putString("url", newer?.apkUrl)
                    .putLong("size", newer?.sizeBytes ?: -1).putString("changes", newer?.changes?.joinToString("\n"))
                    .apply()
            } else {
                // GitHub could not be reached: keep what we knew, and try again on the next check.
                return@withContext _available.value ?: cached(c)?.takeIf { Updates.isNewer(it.version, current) }.also { _available.value = it }
            }
            _available.value = newer
            newer
        } finally {
            _checking.value = false
        }
    }

    private fun cached(c: Context): Updates.Release? {
        val p = prefs(c)
        val v = p.getString("version", null) ?: return null
        val url = p.getString("url", null) ?: return null
        return Updates.Release(v, url, p.getLong("size", -1).takeIf { it > 0 }, p.getString("changes", null)?.lines()?.filter { it.isNotBlank() }.orEmpty(), null)
    }

    /** True once per new version, so the background check sends only one notification for it. */
    fun shouldNotify(c: Context, version: String): Boolean {
        val p = prefs(c)
        if (p.getString("notified", null) == version) return false
        p.edit().putString("notified", version).apply()
        return true
    }

    /** Android asks once whether Eventually may install apps. */
    fun canInstall(c: Context): Boolean = Build.VERSION.SDK_INT < 26 || c.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(c: Context) {
        c.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Downloads the new version and starts Android's installer. Progress shows in [step]. */
    suspend fun downloadAndInstall(c: Context, release: Updates.Release) {
        if (_step.value is Step.Downloading || _step.value is Step.Installing) return
        _step.value = Step.Downloading(0f)
        try {
            val file = download(c, release)
            _step.value = Step.Installing
            withContext(Dispatchers.IO) { install(c, file) }
        } catch (t: Throwable) {
            _step.value = Step.Failed("The download stopped (${t.message ?: "no connection"}). Check your connection and try again.")
        }
    }

    private suspend fun download(c: Context, release: Updates.Release): File = withContext(Dispatchers.IO) {
        val dir = File(c.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // only ever keep the file being downloaded
        val out = File(dir, "Eventually-${release.version}.apk")
        client.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val body = r.body ?: throw IOException("empty download")
            val total = body.contentLength().takeIf { it > 0 } ?: release.sizeBytes ?: -1L
            body.byteStream().use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var last = 0f
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val p = (done.toFloat() / total).coerceIn(0f, 1f)
                            if (p - last >= 0.01f) { last = p; _step.value = Step.Downloading(p) }
                        }
                    }
                }
            }
        }
        out
    }

    private fun install(c: Context, file: File) {
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(c.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("Eventually.apk", 0, file.length()).use { o -> file.inputStream().use { it.copyTo(o) }; session.fsync(o) }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(c, id, Intent(c, InstallResultReceiver::class.java).setPackage(c.packageName), flags)
            session.commit(pi.intentSender)
        }
    }

    internal fun onResult(c: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { c.startActivity(it) }
            }
            PackageInstaller.STATUS_SUCCESS -> _step.value = Step.Idle // the app restarts as the new version
            PackageInstaller.STATUS_FAILURE_ABORTED -> _step.value = Step.Idle // the user pressed Cancel
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                _step.value = Step.Failed("Android refused the update because the installed copy was signed differently. Uninstall Eventually, then install it again from the website.")
            PackageInstaller.STATUS_FAILURE_STORAGE -> _step.value = Step.Failed("There is not enough free space on your phone for the update.")
            else -> _step.value = Step.Failed("The update could not be installed. You can also download it from the website.")
        }
    }

    fun clearError() { if (_step.value is Step.Failed) _step.value = Step.Idle }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.onResult(context, intent)
}
