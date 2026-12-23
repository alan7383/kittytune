package com.alananasss.kittytune.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.alananasss.kittytune.data.network.GithubAsset
import com.alananasss.kittytune.data.network.GithubClient
import com.alananasss.kittytune.data.network.GithubRelease
import com.alananasss.kittytune.utils.AppUtils
import kotlin.math.max
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class UpdateStatus {
    IDLE, CHECKING, AVAILABLE, DOWNLOADING, READY_TO_INSTALL, ERROR, NO_UPDATE
}

/** The same check as on Android. iOS lets no app install another version of itself: the download opens in the
 *  browser, and AltStore or SideStore takes it from there. From [isNewerVersion] on, this is the Android file. */
object UpdateManager {
    private val _status = MutableStateFlow(UpdateStatus.IDLE)
    val status = _status.asStateFlow()
    val downloadProgress = MutableStateFlow(0f).asStateFlow()
    val downloadSize = MutableStateFlow(0L).asStateFlow()
    val isDownloaded = MutableStateFlow(false).asStateFlow()
    var releaseInfo: GithubRelease? = null

    /** A release made before iOS was supported has none. */
    fun findBestApkAsset(release: GithubRelease?): GithubAsset? = release?.assets?.firstOrNull { it.name.endsWith(".ipa", ignoreCase = true) }

    suspend fun checkForUpdate(context: Context, isManual: Boolean = false) {
        val prefs = context.getSharedPreferences("update_cache", Context.MODE_PRIVATE)
        if (!isManual) {
            val now = System.currentTimeMillis()
            if (now - prefs.getLong("last_check_time", 0L) < 15 * 60 * 1000L) return
            prefs.edit().putLong("last_check_time", now).apply()
        }
        _status.value = UpdateStatus.CHECKING
        _status.value = try {
            releaseInfo = resolveTargetRelease(context, AppUtils.getAppVersion(context).replace("v", ""))?.takeIf { findBestApkAsset(it) != null }
            if (releaseInfo != null) UpdateStatus.AVAILABLE else if (isManual) UpdateStatus.NO_UPDATE else UpdateStatus.IDLE
        } catch (e: kotlinx.coroutines.CancellationException) {
            _status.value = UpdateStatus.IDLE
            throw e
        } catch (e: Exception) {
            android.util.Log.w("UpdateManager", "Update check failed", e)
            if (isManual) UpdateStatus.ERROR else UpdateStatus.IDLE
        }
    }

    suspend fun downloadUpdate(context: Context, forceRedownload: Boolean = false) = installUpdate(context)

    fun installUpdate(context: Context) {
        val asset = findBestApkAsset(releaseInfo)
        if (asset == null) { _status.value = UpdateStatus.ERROR; return }
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(asset.browserDownloadUrl)))
        _status.value = UpdateStatus.IDLE
    }

    fun cancelDownload() = dismiss()
    fun dismiss() { _status.value = UpdateStatus.IDLE }

    fun isNewerVersion(current: String, remote: String): Boolean {
        return try {
            val (v1Nums, v1Pre) = splitVersion(current)
            val (v2Nums, v2Pre) = splitVersion(remote)
            for (i in 0 until max(v1Nums.size, v2Nums.size)) {
                val v1Part = v1Nums.getOrElse(i) { 0 }
                val v2Part = v2Nums.getOrElse(i) { 0 }
                if (v2Part > v1Part) return true
                if (v2Part < v1Part) return false
            }
            // Same numeric core: a prerelease is older than its release, and two
            // prereleases compare by suffix (beta.3 < beta.4). A stable is never
            // "older" than a prerelease of the same core.
            if (v1Pre == null && v2Pre == null) return false
            if (v1Pre != null && v2Pre == null) return true
            if (v1Pre == null && v2Pre != null) return false
            comparePreRelease(v1Pre!!, v2Pre!!) < 0
        } catch (e: Exception) {
            false
        }
    }

    private fun splitVersion(version: String): Pair<List<Int>, String?> {
        val clean = version.trim().removePrefix("v")
        val dash = clean.indexOf('-')
        val core = if (dash < 0) clean else clean.substring(0, dash)
        val pre = if (dash < 0) null else clean.substring(dash + 1).takeIf { it.isNotBlank() }
        return core.split(".").map { it.toIntOrNull() ?: 0 } to pre
    }

    private fun sameNumericCore(a: List<Int>, b: List<Int>): Boolean {
        for (i in 0 until max(a.size, b.size)) {
            if (a.getOrElse(i) { 0 } != b.getOrElse(i) { 0 }) return false
        }
        return true
    }

    private fun comparePreRelease(a: String, b: String): Int {
        val aParts = a.split(".")
        val bParts = b.split(".")
        for (i in 0 until max(aParts.size, bParts.size)) {
            val ap = aParts.getOrElse(i) { "" }
            val bp = bParts.getOrElse(i) { "" }
            if (ap == bp) continue
            val an = ap.toIntOrNull()
            val bn = bp.toIntOrNull()
            if (an != null && bn != null) return an.compareTo(bn)
            return ap.compareTo(bp)
        }
        return 0
    }

    fun compareVersions(v1: String, v2: String): Int {
        val (v1Nums, v1Pre) = splitVersion(v1)
        val (v2Nums, v2Pre) = splitVersion(v2)
        for (i in 0 until max(v1Nums.size, v2Nums.size)) {
            val v1Part = v1Nums.getOrElse(i) { 0 }
            val v2Part = v2Nums.getOrElse(i) { 0 }
            if (v1Part != v2Part) return v1Part.compareTo(v2Part)
        }
        if (v1Pre == null && v2Pre == null) return 0
        if (v1Pre != null && v2Pre == null) return -1
        if (v1Pre == null && v2Pre != null) return 1
        return comparePreRelease(v1Pre!!, v2Pre!!)
    }

    /**
     * Which release the update check targets.
     *
     * Stable channel (default): GitHub's `latest`, which excludes prereleases.
     * Beta channel (opt-in toggle, or automatic if current build is a beta):
     * the newest release — stable or prerelease — newer than the installed version.
     * GitHub's list order is not guaranteed to be SemVer-ordered (e.g. beta.10 sorting
     * lexicographically below beta.5), so candidates are SemVer-compared to pick the maximum.
     */
    private suspend fun resolveTargetRelease(context: Context, currentVersion: String): GithubRelease? {
        val (_, currPre) = splitVersion(currentVersion)
        val isCurrentBeta = currPre != null
        val betaPref = try {
            com.alananasss.kittytune.data.local.PlayerPreferences(context).getBetaUpdatesEnabled()
        } catch (_: Exception) { false }
        val betaEnabled = isCurrentBeta || betaPref

        if (!betaEnabled) {
            val latest = GithubClient.api.getLatestRelease()
            val remote = latest.tagName.replace("v", "")
            // Never nag a beta install with the same-core stable: build-wise it
            // is older (downgrade), even though semver ranks it higher.
            if (isNewerVersion(currentVersion, remote) && !isSameCoreStableOverBeta(currentVersion, remote)) {
                return latest
            }
            return null
        }
        val releases = GithubClient.api.listReleases()
        val candidates = releases.filter { rel ->
            val remote = rel.tagName.replace("v", "")
            if (isNewerVersion(currentVersion, remote)) {
                !isSameCoreStableOverBeta(currentVersion, remote)
            } else {
                // Same-core beta over same-core stable: the beta program itself
                // (betas are tagged v<base>-beta.N from the current versionName).
                betaEnabled && isSameCoreBetaOverStable(currentVersion, remote)
            }
        }
        return candidates.maxWithOrNull { a, b ->
            val vA = a.tagName.replace("v", "")
            val vB = b.tagName.replace("v", "")
            compareVersions(vA, vB)
        }
    }

    /**
     * Current is a prerelease (2.68.0-beta.1) and remote is the stable of the
     * same core (2.68.0): offering it would be a build downgrade.
     */
    internal fun isSameCoreStableOverBeta(current: String, remote: String): Boolean {
        val (cNums, cPre) = splitVersion(current)
        val (rNums, rPre) = splitVersion(remote)
        return cPre != null && rPre == null && sameNumericCore(cNums, rNums)
    }

    /**
     * Current is stable (2.68.0) and remote is a beta of the same core
     * (2.68.0-beta.2): the beta program for this version line.
     */
    internal fun isSameCoreBetaOverStable(current: String, remote: String): Boolean {
        val (cNums, cPre) = splitVersion(current)
        val (rNums, rPre) = splitVersion(remote)
        return cPre == null && rPre != null && sameNumericCore(cNums, rNums)
    }
}
