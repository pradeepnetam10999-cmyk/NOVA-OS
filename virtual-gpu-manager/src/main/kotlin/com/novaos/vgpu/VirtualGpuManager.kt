package com.novaos.vgpu

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.opengl.GLES20
import android.os.Build
import android.view.Choreographer
import android.view.Display
import android.view.WindowManager
import com.novaos.launcher.core.model.CapabilityDescriptor
import com.novaos.launcher.core.model.CapabilityTier
import com.novaos.launcher.core.model.RenderProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import kotlin.math.roundToInt

data class GpuCapabilities(
    val glEsVersion: String,
    val glVendor: String,
    val glRenderer: String,
    val glVersionDetail: String,
    val vulkanSupported: Boolean,
    val vulkanVersionLabel: String,
    val vulkanHardwareLevel: Int,
    val hardwareAccelerationEnabled: Boolean,
    val activeRefreshRateHz: Float,
    val supportedRefreshRatesHz: List<Float>,
    val hdrSupported: Boolean,
    val displayResolution: String
)

data class FramePacingSnapshot(
    val effectiveFps: Float = 0f,
    val targetRefreshHz: Float = 60f,
    val avgFrameMs: Double = 0.0,
    val p50FrameMs: Double = 0.0,
    val p95FrameMs: Double = 0.0,
    val p99FrameMs: Double = 0.0,
    val jankFrames: Long = 0L,
    val totalFrames: Long = 0L,
    val recentFrameMs: List<Float> = emptyList(),
    val isSampling: Boolean = false
)

/**
 * Queries real OpenGL ES / Vulkan capabilities and monitors live Choreographer frame pacing.
 * Never claims that software can multiply physical GPU compute power.
 */
class VirtualGpuManager(context: Context) {
    private val appContext = context.applicationContext
    private val activityManager =
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val packageManager: PackageManager = appContext.packageManager

    @Volatile
    private var cachedCapabilities: GpuCapabilities? = null

    private val _framePacing = MutableStateFlow(FramePacingSnapshot())
    val framePacing: StateFlow<FramePacingSnapshot> = _framePacing.asStateFlow()

    private var choreographer: Choreographer? = null
    private var samplingActive = false
    private var lastFrameNanos = 0L
    private var targetRefreshHz = 60f
    private val windowMs = ArrayDeque<Double>(120)
    private var totalFrames = 0L
    private var jankFrames = 0L
    private var lastEmitNanos = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!samplingActive) return
            if (lastFrameNanos != 0L) {
                val deltaMs = (frameTimeNanos - lastFrameNanos) / 1_000_000.0
                if (deltaMs in 0.5..500.0) {
                    windowMs.addLast(deltaMs)
                    if (windowMs.size > 120) windowMs.removeFirst()
                    totalFrames++
                    val jankBudgetMs = (1000.0 / targetRefreshHz.coerceAtLeast(30f)) * 1.25
                    if (deltaMs > jankBudgetMs) jankFrames++
                }
            }
            lastFrameNanos = frameTimeNanos

            // Emit at ~4 Hz to avoid causing Compose recomposition jank itself.
            if (frameTimeNanos - lastEmitNanos >= 250_000_000L && windowMs.isNotEmpty()) {
                lastEmitNanos = frameTimeNanos
                val sorted = windowMs.sorted()
                val avg = windowMs.average()
                val fps = if (avg > 0.0) (1000.0 / avg).toFloat().coerceAtMost(targetRefreshHz * 1.05f) else 0f
                _framePacing.value = FramePacingSnapshot(
                    effectiveFps = fps,
                    targetRefreshHz = targetRefreshHz,
                    avgFrameMs = avg,
                    p50FrameMs = percentile(sorted, 0.50),
                    p95FrameMs = percentile(sorted, 0.95),
                    p99FrameMs = percentile(sorted, 0.99),
                    jankFrames = jankFrames,
                    totalFrames = totalFrames,
                    recentFrameMs = windowMs.takeLast(36).map { it.toFloat() },
                    isSampling = true
                )
            }
            choreographer?.postFrameCallback(this)
        }
    }

    fun startFrameMonitoring(refreshRateHz: Float = readActiveRefreshRate()) {
        if (samplingActive) return
        targetRefreshHz = refreshRateHz.coerceAtLeast(30f)
        samplingActive = true
        lastFrameNanos = 0L
        lastEmitNanos = 0L
        choreographer = Choreographer.getInstance()
        choreographer?.postFrameCallback(frameCallback)
        _framePacing.value = _framePacing.value.copy(
            targetRefreshHz = targetRefreshHz,
            isSampling = true
        )
    }

    fun stopFrameMonitoring() {
        samplingActive = false
        choreographer?.removeFrameCallback(frameCallback)
        _framePacing.value = _framePacing.value.copy(isSampling = false)
    }

    fun resetFrameStats() {
        windowMs.clear()
        totalFrames = 0L
        jankFrames = 0L
        lastFrameNanos = 0L
        _framePacing.value = FramePacingSnapshot(
            targetRefreshHz = targetRefreshHz,
            isSampling = samplingActive
        )
    }

    suspend fun probeCapabilities(forceRefresh: Boolean = false): GpuCapabilities =
        withContext(Dispatchers.Default) {
            if (!forceRefresh) cachedCapabilities?.let { return@withContext it }

            val reqGlEs = activityManager.deviceConfigurationInfo.reqGlEsVersion
            val glEsMajor = (reqGlEs and 0xFFFF0000.toInt()) shr 16
            val glEsMinor = reqGlEs and 0x0000FFFF
            val glEsStr = "OpenGL ES $glEsMajor.$glEsMinor"

            val eglInfo = queryOffscreenEglInfo()
            val vulkanInfo = queryVulkanInfo()
            val displayInfo = queryDisplayInfo()

            val caps = GpuCapabilities(
                glEsVersion = glEsStr,
                glVendor = eglInfo.first,
                glRenderer = eglInfo.second,
                glVersionDetail = eglInfo.third,
                vulkanSupported = vulkanInfo.supported,
                vulkanVersionLabel = vulkanInfo.versionLabel,
                vulkanHardwareLevel = vulkanInfo.level,
                hardwareAccelerationEnabled = true,
                activeRefreshRateHz = displayInfo.activeHz,
                supportedRefreshRatesHz = displayInfo.supportedRates,
                hdrSupported = displayInfo.hdrSupported,
                displayResolution = displayInfo.resolution
            )
            cachedCapabilities = caps
            caps
        }

    fun preferredRefreshRateFor(profile: RenderProfile, supportedRates: List<Float>): Float {
        if (supportedRates.isEmpty()) return 60f
        return when (profile) {
            RenderProfile.POWER_SAVER -> supportedRates.minByOrNull { kotlin.math.abs(it - 60f) } ?: 60f
            RenderProfile.BALANCED -> supportedRates.firstOrNull { it in 59f..95f } ?: supportedRates.maxOrNull() ?: 60f
            RenderProfile.HIGH_REFRESH -> supportedRates.maxOrNull() ?: 60f
        }
    }

    fun capabilities(): List<CapabilityDescriptor> = listOf(
        CapabilityDescriptor(
            name = "OpenGL ES & Vulkan Hardware Detection",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "Queries PackageManager Vulkan features and offscreen EGL10/GLES20 renderer strings."
        ),
        CapabilityDescriptor(
            name = "Live Choreographer Frame Pacing & Jank Telemetry",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "Real frame delta tracking (p50/p95/p99, effective FPS, jank budget)."
        ),
        CapabilityDescriptor(
            name = "Preferred Display Mode / Refresh Rate Hint",
            tier = CapabilityTier.TIER_A_APP_SPACE,
            implemented = true,
            detail = "Sets WindowManager.LayoutParams.preferredDisplayModeId where supported by OEM."
        ),
        CapabilityDescriptor(
            name = "System SurfaceFlinger & Cross-App GPU Governors",
            tier = CapabilityTier.TIER_B_PRIVILEGED,
            implemented = false,
            detail = "Requires privileged SurfaceFlinger / dumpsys gfxinfo permissions."
        ),
        CapabilityDescriptor(
            name = "Custom GPU Driver / Scheduler / Vulkan WSI",
            tier = CapabilityTier.TIER_C_AOSP_KERNEL,
            implemented = false,
            detail = "Requires vendor HAL, Mesa/ANGLE integration, or Linux DRM/KGSL kernel changes."
        )
    )

    private fun readActiveRefreshRate(): Float {
        return queryDisplayInfo().activeHz
    }

    private data class VulkanInfo(val supported: Boolean, val versionLabel: String, val level: Int)
    private data class DisplayInfo(
        val activeHz: Float,
        val supportedRates: List<Float>,
        val hdrSupported: Boolean,
        val resolution: String
    )

    private fun queryVulkanInfo(): VulkanInfo {
        val sysFeatures = packageManager.systemAvailableFeatures
        val verFeature = sysFeatures.firstOrNull {
            it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
        }
        val levelFeature = sysFeatures.firstOrNull {
            it.name == PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL
        }
        if (verFeature == null) {
            return VulkanInfo(false, "Not reported", -1)
        }
        val raw = verFeature.version
        val major = (raw ushr 22) and 0x3FF
        val minor = (raw ushr 12) and 0x3FF
        val patch = raw and 0xFFF
        return VulkanInfo(
            supported = true,
            versionLabel = "Vulkan $major.$minor.$patch",
            level = levelFeature?.version ?: 0
        )
    }

    @Suppress("DEPRECATION")
    private fun queryDisplayInfo(): DisplayInfo {
        return runCatching {
            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val display: Display = wm.defaultDisplay
            val mode = display.mode
            val rates = display.supportedModes
                .map { (it.refreshRate * 10f).roundToInt() / 10f }
                .distinct()
                .sorted()
            val hdr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                display.isHdr
            } else {
                false
            }
            DisplayInfo(
                activeHz = mode.refreshRate,
                supportedRates = rates,
                hdrSupported = hdr,
                resolution = "${mode.physicalWidth} × ${mode.physicalHeight}"
            )
        }.getOrElse {
            DisplayInfo(60f, listOf(60f), false, "Unknown")
        }
    }

    /**
     * Queries vendor/renderer/version via a tiny 1x1 EGL pbuffer and tears it down immediately.
     */
    private fun queryOffscreenEglInfo(): Triple<String, String, String> {
        return runCatching {
            val egl = EGLContext.getEGL() as EGL10
            val display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
            if (display == EGL10.EGL_NO_DISPLAY) return Triple("Unavailable", "Unavailable", "Unavailable")
            val version = IntArray(2)
            if (!egl.eglInitialize(display, version)) return Triple("Unavailable", "Unavailable", "Unavailable")

            val attribList = intArrayOf(
                EGL10.EGL_RENDERABLE_TYPE, 4, // EGL_OPENGL_ES2_BIT
                EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT,
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            egl.eglChooseConfig(display, attribList, configs, 1, numConfigs)
            val config = configs[0] ?: run {
                egl.eglTerminate(display)
                return Triple("Unavailable", "Unavailable", "Unavailable")
            }

            val ctxAttribs = intArrayOf(0x3098 /* EGL_CONTEXT_CLIENT_VERSION */, 2, EGL10.EGL_NONE)
            val context = egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT, ctxAttribs)
            val surfAttribs = intArrayOf(EGL10.EGL_WIDTH, 1, EGL10.EGL_HEIGHT, 1, EGL10.EGL_NONE)
            val surface = egl.eglCreatePbufferSurface(display, config, surfAttribs)

            val prevDisplay = egl.eglGetCurrentDisplay()
            val prevDraw = egl.eglGetCurrentSurface(EGL10.EGL_DRAW)
            val prevRead = egl.eglGetCurrentSurface(EGL10.EGL_READ)
            val prevCtx = egl.eglGetCurrentContext()

            val result = try {
                if (egl.eglMakeCurrent(display, surface, surface, context)) {
                    Triple(
                        GLES20.glGetString(GLES20.GL_VENDOR) ?: "Unknown",
                        GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown",
                        GLES20.glGetString(GLES20.GL_VERSION) ?: "Unknown"
                    )
                } else {
                    Triple("EGL Unavailable", "EGL Unavailable", "EGL Unavailable")
                }
            } finally {
                egl.eglMakeCurrent(prevDisplay, prevDraw, prevRead, prevCtx)
                egl.eglDestroySurface(display, surface)
                egl.eglDestroyContext(display, context)
                egl.eglTerminate(display)
            }
            result
        }.getOrElse {
            Triple("Probe Fallback", "Hardware Renderer", "GLES 2.0+")
        }
    }

    private fun percentile(sorted: List<Double>, p: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val idx = ((sorted.size - 1) * p).toInt().coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }
}
