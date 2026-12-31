package com.novaos.launcher.core.aosp

import com.novaos.launcher.core.model.CapabilityTier

/**
 * Future AOSP / privileged system service contracts.
 * Ordinary APK builds use unprivileged Tier A fallbacks; custom ROM builds can bind
 * real implementations inside system_server or a privileged vendor service.
 */
interface NovaOsPrivilegedBridge {
    val tier: CapabilityTier
    val isBound: Boolean

    fun queryProcessPssKb(packageName: String): Long?
    fun clearPackageCache(packageName: String): Boolean
    fun mountVirtualDisk(imagePath: String, mountPoint: String): Boolean
    fun configureZramBytes(sizeBytes: Long): Boolean
}

class UnprivilegedNovaBridge : NovaOsPrivilegedBridge {
    override val tier: CapabilityTier = CapabilityTier.TIER_C_AOSP_KERNEL
    override val isBound: Boolean = false

    override fun queryProcessPssKb(packageName: String): Long? = null
    override fun clearPackageCache(packageName: String): Boolean = false
    override fun mountVirtualDisk(imagePath: String, mountPoint: String): Boolean = false
    override fun configureZramBytes(sizeBytes: Long): Boolean = false
}

/**
 * Contract allowing NovaAppManager to spill/restore launcher-owned icon/cache bytes
 * to device storage-backed VirtualSwapStore without coupling modules directly.
 */
interface StorageSwapSink {
    fun write(key: String, bytes: ByteArray)
    fun read(key: String): ByteArray?
    fun remove(key: String)
}
