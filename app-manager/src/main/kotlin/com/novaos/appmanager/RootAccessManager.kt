package com.novaos.appmanager

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class RootStatus(
    val suBinaryFound: Boolean,
    val suBinaryPath: String?,
    val rootManagerPackage: String?,
    val verifiedUidZero: Boolean,
    val verificationOutput: String,
    val policyEnabled: Boolean,
    val statusLabel: String
) {
    val isDeviceRooted: Boolean get() = suBinaryFound || rootManagerPackage != null || verifiedUidZero
}

/**
 * Honest device root detector and policy manager.
 *
 * IMPORTANT: An ordinary Android launcher APK cannot create or grant root privileges
 * on a non-rooted device. When no real `su` / Magisk / KernelSU environment exists,
 * this class reports NOT ROOTED and refuses to simulate root access.
 */
class RootAccessManager(context: Context) {
    private val appContext = context.applicationContext
    private val pm: PackageManager = appContext.packageManager

    fun inspectStatus(policyEnabled: Boolean, lastVerified: Boolean = false, lastOutput: String = ""): RootStatus {
        val suPath = findSuBinary()
        val mgrPkg = findRootManagerPackage()
        val label = when {
            lastVerified && policyEnabled -> "Root Verified (uid=0) · Enabled"
            lastVerified && !policyEnabled -> "Device Rooted · Disabled by Policy"
            (suPath != null || mgrPkg != null) && policyEnabled -> "Root Binary Detected · Verify Required"
            (suPath != null || mgrPkg != null) && !policyEnabled -> "Device Rooted · Disabled by Policy"
            else -> "Not Rooted (No su / Magisk / KernelSU)"
        }
        return RootStatus(
            suBinaryFound = suPath != null,
            suBinaryPath = suPath,
            rootManagerPackage = mgrPkg,
            verifiedUidZero = lastVerified,
            verificationOutput = lastOutput,
            policyEnabled = policyEnabled,
            statusLabel = label
        )
    }

    /**
     * Attempts real `su -c id` verification with a 5-second timeout.
     * Triggers the device's real Magisk/KernelSU permission prompt if rooted.
     * Never simulates `uid=0` on non-rooted devices.
     */
    suspend fun verifyRootAccess(policyEnabled: Boolean): RootStatus = withContext(Dispatchers.IO) {
        if (!policyEnabled) {
            return@withContext inspectStatus(
                policyEnabled = false,
                lastVerified = false,
                lastOutput = "Root policy is turned OFF in NOVA OS."
            )
        }

        val suPath = findSuBinary()
        val result = runCatching {
            val cmd = if (suPath != null) arrayOf(suPath, "-c", "id") else arrayOf("su", "-c", "id")
            val process = ProcessBuilder(*cmd)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(5, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return@runCatching false to "Timed out waiting for su/Magisk/KernelSU prompt"
            }
            val output = process.inputStream.bufferedReader().readText().trim().take(200)
            val exitCode = process.exitValue()
            val isRoot = exitCode == 0 && output.contains("uid=0")
            isRoot to output.ifBlank { "Exit code $exitCode (no output)" }
        }.getOrElse { err ->
            false to "No real su executable available (${err.message ?: "exec failed"})"
        }

        inspectStatus(
            policyEnabled = true,
            lastVerified = result.first,
            lastOutput = result.second
        )
    }

    private fun findSuBinary(): String? {
        for (path in SU_PATHS) {
            val f = File(path)
            if (runCatching { f.exists() && f.canExecute() }.getOrDefault(false)) return path
        }
        return runCatching {
            val proc = ProcessBuilder("which", "su").redirectErrorStream(true).start()
            if (!proc.waitFor(2, TimeUnit.SECONDS)) {
                proc.destroyForcibly()
                return@runCatching null
            }
            val out = proc.inputStream.bufferedReader().readText().trim()
            out.takeIf { proc.exitValue() == 0 && it.isNotBlank() && File(it).exists() }
        }.getOrNull()
    }

    private fun findRootManagerPackage(): String? {
        for (pkg in ROOT_MANAGER_PACKAGES) {
            val installed = runCatching {
                pm.getPackageInfo(pkg, 0)
                true
            }.getOrDefault(false)
            if (installed) return pkg
        }
        return null
    }

    companion object {
        private val SU_PATHS = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/system/sd/xbin/su",
            "/system/bin/failsafe/su",
            "/data/local/su",
            "/data/local/bin/su",
            "/data/local/xbin/su",
            "/debug_ramdisk/su",
            "/vendor/bin/su"
        )

        private val ROOT_MANAGER_PACKAGES = listOf(
            "com.topjohnwu.magisk",
            "io.github.huskydg.magisk",
            "me.weishu.kernelsu",
            "me.bmax.apatch",
            "eu.chainfire.supersu"
        )
    }
}
