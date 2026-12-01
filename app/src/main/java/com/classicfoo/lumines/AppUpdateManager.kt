package com.classicfoo.lumines

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal data class AppUpdateRelease(
    val tagName: String,
    val versionName: String,
    val versionCode: Long,
    val downloadUrl: String,
    val assetSize: Long,
)

internal class AppUpdateManager(
    private val activity: Activity,
    private val onState: (State) -> Unit,
) {
    sealed class State {
        object Idle : State()
        object Checking : State()
        object Downloading : State()
        object UpToDate : State()
        object InstallPermissionRequired : State()
        object InstallStarted : State()
        data class UpdateAvailable(val release: AppUpdateRelease) : State()
        data class Failed(val message: String) : State()
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)
    @Volatile private var closed = false
    @Volatile private var pendingApk: File? = null

    fun checkForUpdates() {
        if (closed || !busy.compareAndSet(false, true)) return
        if (pendingApk != null) {
            busy.set(false)
            post(State.Failed("Finish or cancel the pending update before checking again."))
            return
        }
        post(State.Checking)
        executor.execute {
            try {
                val release = fetchLatestRelease()
                if (release.versionCode > installedVersionCode()) {
                    post(State.UpdateAvailable(release))
                } else {
                    post(State.UpToDate)
                }
            } catch (_: Exception) {
                post(State.Failed("Couldn't check for updates. Check your connection and try again."))
            } finally {
                busy.set(false)
            }
        }
    }

    fun downloadAndInstall(release: AppUpdateRelease) {
        if (closed || pendingApk != null || !busy.compareAndSet(false, true)) return
        post(State.Downloading)
        executor.execute {
            try {
                val apk = downloadAndVerify(release)
                if (closed) {
                    apk.delete()
                    return@execute
                }
                pendingApk = apk
                busy.set(false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    !activity.packageManager.canRequestPackageInstalls()
                ) {
                    post(State.InstallPermissionRequired)
                } else {
                    installPendingApk()
                }
            } catch (_: Exception) {
                busy.set(false)
                post(State.Failed("The update couldn't be downloaded or verified."))
            }
        }
    }

    fun onInstallPermissionFlowReturned() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            activity.packageManager.canRequestPackageInstalls()
        ) {
            installPendingApk()
        } else {
            cancelPendingInstall("Install permission wasn't enabled.")
        }
    }

    fun cancelPendingInstall(message: String? = null) {
        executor.execute {
            pendingApk?.delete()
            pendingApk = null
            if (message == null) post(State.Idle) else post(State.Failed(message))
        }
    }

    fun close() {
        closed = true
        executor.shutdownNow()
        pendingApk?.delete()
        pendingApk = null
    }

    private fun installPendingApk() {
        if (closed || pendingApk == null || !busy.compareAndSet(false, true)) return
        executor.execute {
            val apk = pendingApk
            try {
                if (apk == null || !apk.isFile) throw IOException("The downloaded APK is missing")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    !activity.packageManager.canRequestPackageInstalls()
                ) {
                    busy.set(false)
                    post(State.InstallPermissionRequired)
                    return@execute
                }
                commitInstall(apk)
                pendingApk = null
                apk.delete()
                post(State.InstallStarted)
            } catch (_: Exception) {
                apk?.delete()
                pendingApk = null
                post(State.Failed("Android couldn't start the installer. Try checking for the update again."))
            } finally {
                busy.set(false)
            }
        }
    }

    private fun fetchLatestRelease(): AppUpdateRelease {
        val connection = openConnection("https://api.github.com/repos/classicfoo/lumines/releases/latest")
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "Lumines-Android-Updater")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("GitHub release lookup failed")
            }
            val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(response)
            val tagName = json.getString("tag_name")
            val releaseBody = json.optString("body", "")
            val packageName = PACKAGE_PATTERN.find(releaseBody)?.groupValues?.get(1)
                ?: throw IOException("Release package metadata is missing")
            if (packageName != activity.packageName) throw IOException("Release package did not match")
            val version = VERSION_PATTERN.find(releaseBody)
                ?: throw IOException("Release version metadata is missing")
            val versionName = version.groupValues[1]
            val versionCode = version.groupValues[2].toLongOrNull()
                ?: throw IOException("Release version code is invalid")
            val assets = json.getJSONArray("assets")
            var apkUrl: String? = null
            var apkSize = 0L
            for (index in 0 until assets.length()) {
                val asset = assets.getJSONObject(index)
                if (asset.optString("name") == APK_ASSET_NAME) {
                    apkUrl = asset.optString("browser_download_url")
                    apkSize = asset.optLong("size", 0L)
                    break
                }
            }
            val downloadUrl = apkUrl ?: throw IOException("Release APK is missing")
            val parsedUrl = URL(downloadUrl)
            if (parsedUrl.protocol != "https" || parsedUrl.host != "github.com") {
                throw IOException("Release APK URL was not trusted")
            }
            if (apkSize <= 0L || apkSize > MAX_APK_BYTES) throw IOException("Release APK size is invalid")
            return AppUpdateRelease(tagName, versionName, versionCode, downloadUrl, apkSize)
        } finally {
            connection.disconnect()
        }
    }

    private fun downloadAndVerify(release: AppUpdateRelease): File {
        val connection = openConnection(release.downloadUrl)
        val apk = File.createTempFile("lumines-update-", ".apk", activity.cacheDir)
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK || connection.url.protocol != "https") {
                throw IOException("APK download failed")
            }
            val advertisedLength = connection.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
            if (advertisedLength > MAX_APK_BYTES ||
                (advertisedLength > 0 && advertisedLength != release.assetSize)
            ) {
                throw IOException("APK size did not match release metadata")
            }
            var downloaded = 0L
            connection.inputStream.use { input ->
                FileOutputStream(apk).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        downloaded += count
                        if (downloaded > MAX_APK_BYTES) throw IOException("APK exceeded size limit")
                        output.write(buffer, 0, count)
                    }
                }
            }
            if (downloaded != release.assetSize) throw IOException("APK was incomplete")
            verifyApk(apk, release)
            return apk
        } catch (error: Exception) {
            apk.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun verifyApk(apk: File, release: AppUpdateRelease) {
        val packageManager = activity.packageManager
        val flags = signingFlags()
        val archiveInfo = packageManager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw IOException("Downloaded APK could not be read")
        if (archiveInfo.packageName != activity.packageName) throw IOException("APK package did not match")
        val archiveVersionCode = versionCode(archiveInfo)
        if (archiveVersionCode != release.versionCode || archiveVersionCode <= installedVersionCode()) {
            throw IOException("APK version did not match the release")
        }
        val installedInfo = packageManager.getPackageInfo(activity.packageName, flags)
        val installedSigners = signerDigests(installedInfo)
        val archiveSigners = signerDigests(archiveInfo)
        if (installedSigners.isEmpty() || installedSigners != archiveSigners) {
            throw IOException("APK signer did not match the installed app")
        }
    }

    private fun installedVersionCode(): Long = versionCode(
        activity.packageManager.getPackageInfo(activity.packageName, signingFlags()),
    )

    @Suppress("DEPRECATION")
    private fun versionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signingFlags(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_SIGNING_CERTIFICATES
    } else {
        PackageManager.GET_SIGNATURES
    }

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): Set<String> {
        val signatures: Array<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners ?: emptyArray()
        } else {
            info.signatures ?: emptyArray()
        }
        return signatures.map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") {
                "%02x".format(it.toInt() and 0xff)
            }
        }.toSet()
    }

    private fun commitInstall(apk: File) {
        val installer = activity.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(activity.packageName)
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apk.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val statusIntent = Intent(activity, UpdateInstallStatusReceiver::class.java)
                val statusPendingIntent = PendingIntent.getBroadcast(activity, sessionId, statusIntent, pendingFlags)
                session.commit(statusPendingIntent.intentSender)
            }
        } catch (error: Exception) {
            installer.abandonSession(sessionId)
            throw error
        }
    }

    private fun openConnection(address: String): HttpURLConnection =
        (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECTION_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            useCaches = false
        }

    private fun post(state: State) {
        if (!closed) mainHandler.post { if (!closed) onState(state) }
    }

    companion object {
        private const val APK_ASSET_NAME = "app-debug.apk"
        private const val MAX_APK_BYTES = 100L * 1024L * 1024L
        private const val CONNECTION_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000
        private val PACKAGE_PATTERN = Regex("""Package:\s*`([^`]+)`""", RegexOption.IGNORE_CASE)
        private val VERSION_PATTERN = Regex("""Version:\s*`([^`]+)`\s*\((\d+)\)""", RegexOption.IGNORE_CASE)
    }
}

class UpdateInstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = confirmationIntent(intent)
                confirmation?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (confirmation != null) context.startActivity(confirmation)
            }
            PackageInstaller.STATUS_FAILURE, PackageInstaller.STATUS_FAILURE_ABORTED,
            PackageInstaller.STATUS_FAILURE_BLOCKED, PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, PackageInstaller.STATUS_FAILURE_INVALID,
            PackageInstaller.STATUS_FAILURE_STORAGE ->
                Toast.makeText(context, "Android couldn't install the Lumines update.", Toast.LENGTH_LONG).show()
        }
    }

    @Suppress("DEPRECATION")
    private fun confirmationIntent(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }
}
