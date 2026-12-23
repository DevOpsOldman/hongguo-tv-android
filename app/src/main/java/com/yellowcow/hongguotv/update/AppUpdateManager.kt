package com.yellowcow.hongguotv.update

import android.app.Activity
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.ContextThemeWrapper
import android.widget.Toast
import androidx.core.content.FileProvider
import com.yellowcow.hongguotv.BuildConfig
import com.yellowcow.hongguotv.R
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Checks GitHub Releases for a newer APK and installs it.
 * Auto-check on launch is gated by [UpdatePreferences.isAutoUpdateEnabled].
 * Manual check always runs (so the TV settings page can verify updates after enabling).
 */
object AppUpdateManager {
    private const val TAG = "GitHubUpdate"
    private const val PREF = "github_app_update"
    private const val KEY_SKIPPED = "skipped_version"

    private var checkJob: Job? = null
    private var dialogShowing = false
    private var pending: Pair<File, GitHubRelease>? = null
    private var downloading = false

    /** Whether automatic update checks are on (TV settings switch). */
    fun isAutoUpdateEnabled(context: Context): Boolean =
        UpdatePreferences.isAutoUpdateEnabled(context)

    @Deprecated("Use isAutoUpdateEnabled", ReplaceWith("isAutoUpdateEnabled(context)"))
    fun isEnabled(context: Context): Boolean = isAutoUpdateEnabled(context)

    fun checkOnLaunch(activity: Activity) {
        if (!UpdatePreferences.isAutoUpdateEnabled(activity)) {
            Log.i(TAG, "auto update off — skip launch check")
            return
        }
        check(activity, silentIfLatest = true)
    }

    fun checkManual(activity: Activity) {
        check(activity, silentIfLatest = false)
    }

    private fun check(activity: Activity, silentIfLatest: Boolean) {
        if (downloading) return
        if (checkJob?.isActive == true) return

        val owner = activity.getString(R.string.github_releases_owner).trim()
        val repo = activity.getString(R.string.github_releases_repo).trim()
        if (owner.isEmpty() || repo.isEmpty()) {
            if (!silentIfLatest) toast(activity, activity.getString(R.string.app_update_check_failed))
            return
        }

        checkJob = (activity as LifecycleOwner).lifecycleScope.launch {
            try {
                val release = withContext(Dispatchers.IO) {
                    GitHubUpdateClient(owner, repo).fetchLatestRelease()
                }
                if (release == null || release.versionName.isBlank()) {
                    if (!silentIfLatest) {
                        toast(activity, activity.getString(R.string.app_update_already_latest))
                    }
                    return@launch
                }
                val local = BuildConfig.VERSION_NAME
                val newer = VersionComparator.isNewer(local, release.versionName)
                Log.i(TAG, "local=$local remote=${release.versionName} newer=$newer apk=${release.apkUrl}")
                if (!newer) {
                    if (!silentIfLatest) {
                        toast(activity, activity.getString(R.string.app_update_already_latest))
                    }
                    return@launch
                }
                val skipped = skippedVersion(activity)
                // Launch check respects "稍后"; manual check always re-prompts.
                if (silentIfLatest && skipped != null && skipped == release.versionName) {
                    return@launch
                }
                showUpdateDialog(activity, release)
            } catch (e: Exception) {
                Log.e(TAG, "check failed", e)
                if (!silentIfLatest) {
                    toast(activity, activity.getString(R.string.app_update_check_failed))
                }
            }
        }
    }

    private fun showUpdateDialog(activity: Activity, release: GitHubRelease) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (dialogShowing) return
        dialogShowing = true
        val log = release.body.trim().take(480).ifBlank {
            activity.getString(R.string.app_update_no_changelog)
        }
        val message = activity.getString(R.string.app_update_message, release.versionName, log)
        // Leanback activities are not AppCompat-themed; use platform AlertDialog.
        val themed = ContextThemeWrapper(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        AlertDialog.Builder(themed)
            .setTitle(R.string.app_update_title)
            .setMessage(message)
            .setCancelable(true)
            .setPositiveButton(R.string.app_update_now) { _, _ ->
                dialogShowing = false
                startDownload(activity, release)
            }
            .setNegativeButton(R.string.app_update_later) { _, _ ->
                dialogShowing = false
                saveSkipped(activity, release.versionName)
            }
            .setOnDismissListener { dialogShowing = false }
            .show().getButton(AlertDialog.BUTTON_POSITIVE)?.requestFocus()
    }

    private fun startDownload(activity: Activity, release: GitHubRelease) {
        val url = release.apkUrl
        if (url.isNullOrBlank()) {
            toast(activity, activity.getString(R.string.app_update_no_apk))
            // Fallback: open release page in browser if no APK asset.
            if (release.htmlUrl.isNotBlank()) {
                runCatching {
                    activity.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)),
                    )
                }
            }
            return
        }
        val themed = ContextThemeWrapper(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        val dialog = ProgressDialog(themed).apply {
            setTitle(activity.getString(R.string.app_update_downloading))
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            isIndeterminate = false
            max = 100
            setCancelable(true)
            setCanceledOnTouchOutside(false)
        }
        val cancelled = AtomicBoolean(false)
        dialog.setButton(ProgressDialog.BUTTON_NEGATIVE, activity.getString(R.string.app_update_cancel)) { d, _ ->
            cancelled.set(true)
            d.dismiss()
        }
        dialog.setOnCancelListener { cancelled.set(true) }
        dialog.show()
        downloading = true
        (activity as LifecycleOwner).lifecycleScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val apk = downloadApk(activity, url, release.versionName, cancelled) { read, total ->
                        activity.runOnUiThread {
                            if (!dialog.isShowing) return@runOnUiThread
                            if (total > 0) {
                                dialog.progress = ((read * 100) / total).toInt().coerceIn(0, 100)
                            } else {
                                dialog.isIndeterminate = true
                            }
                        }
                    }
                    verify(activity, apk, release)
                    apk
                }
                if (cancelled.get()) return@launch
                if (dialog.isShowing) dialog.dismiss()
                if (activity.isFinishing || activity.isDestroyed) return@launch
                if (!canInstallPackages(activity)) {
                    pending = file to release
                    requestInstallPermission(activity)
                    toast(activity, activity.getString(R.string.app_update_need_install_perm))
                    return@launch
                }
                installApk(activity, file)
            } catch (e: java.util.concurrent.CancellationException) {
                if (dialog.isShowing) dialog.dismiss()
            } catch (e: Exception) {
                Log.e(TAG, "download failed", e)
                if (dialog.isShowing) dialog.dismiss()
                if (!cancelled.get()) toast(activity, "下载或安装校验失败，请重试")
            } finally {
                downloading = false
                if (dialog.isShowing) dialog.dismiss()
            }
        }
    }

    private fun downloadApk(
        context: Context,
        url: String,
        versionName: String,
        cancelled: AtomicBoolean,
        onProgress: (Long, Long) -> Unit,
    ): File {
        val dir = File(context.cacheDir, "apk").also { it.mkdirs() }
        val safe = versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val dest = File(dir, "hongguo-tv-v$safe.apk")
        if (dest.exists()) dest.delete()
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name.startsWith("hongguo-tv-v") && f.name.endsWith(".apk") && f != dest) {
                f.delete()
            }
        }
        val client = GitHubUpdateClient.defaultClient().newBuilder()
            .readTimeout(45, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/octet-stream")
            .header("User-Agent", "hongguo-tv-android")
            .get()
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("http ${resp.code}")
            val body = resp.body ?: error("empty body")
            val total = body.contentLength()
            dest.outputStream().use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(16 * 1024)
                    var readTotal = 0L
                    while (true) {
                        if (cancelled.get()) break
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        readTotal += n
                        check(readTotal <= 150L * 1024 * 1024)
                        onProgress(readTotal, total)
                    }
                }
            }
        }
        if (cancelled.get()) {
            dest.delete()
            throw java.util.concurrent.CancellationException("cancelled")
        }
        if (dest.length() <= 0L) {
            dest.delete()
            error("empty apk")
        }
        return dest
    }

    private fun canInstallPackages(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    private fun requestInstallPermission(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                activity.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:${activity.packageName}")
                    },
                )
            }
        }
    }

    private fun installApk(activity: Activity, file: File) {
        val uri = FileProvider.getUriForFile(
            activity,
            "${activity.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
    }

    private fun skippedVersion(context: Context): String? =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_SKIPPED, null)
            ?.takeIf { it.isNotBlank() }

    private fun saveSkipped(context: Context, version: String) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SKIPPED, version)
            .apply()
    }

    private fun toast(activity: Activity, text: String) {
        Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
    }


    @Suppress("DEPRECATION")
    private fun verify(context: Context, apk: File, release: GitHubRelease) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
                    else PackageManager.GET_SIGNATURES
        val installed = pm.getPackageInfo(context.packageName, flags)
        val candidate = checkNotNull(pm.getPackageArchiveInfo(apk.absolutePath, flags))
        check(candidate.packageName == installed.packageName)
        check(candidate.versionName == release.versionName)
        check(VersionComparator.isNewer(checkNotNull(installed.versionName), release.versionName))
        check(androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(candidate) >
              androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(installed))
        fun signers(info: android.content.pm.PackageInfo) =
            if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners?.toSet()
            else info.signatures?.toSet()
        val trusted = signers(installed)
        check(!trusted.isNullOrEmpty() && trusted == signers(candidate))
        release.apkSize?.let { check(apk.length() == it) }
        release.sha256?.let { expected ->
            val digest = MessageDigest.getInstance("SHA-256")
            apk.inputStream().use { input ->
                val buf = ByteArray(32768)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            check(digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, true))
        }
        Log.i(TAG, "Verified package, signer and version ${release.versionName}")
    }

    fun resumeInstall(activity: Activity) {
        val (file, release) = pending ?: return
        pending = null
        if (!canInstallPackages(activity)) {
            toast(activity, "未允许安装，请在设置中重新检查更新")
            return
        }
        (activity as LifecycleOwner).lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { verify(activity, file, release) }
                installApk(activity, file)
            } catch (e: Exception) {
                toast(activity, "无法打开系统安装界面，请重新检查更新")
            }
        }
    }
}
