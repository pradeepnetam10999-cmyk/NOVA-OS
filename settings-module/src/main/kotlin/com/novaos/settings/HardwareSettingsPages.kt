package com.novaos.settings

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novaos.appmanager.NovaAppManager
import com.novaos.launcher.core.model.LauncherConfig
import com.novaos.launcher.core.model.RenderProfile
import com.novaos.launcher.core.prefs.LauncherPreferences
import com.novaos.launcher.core.util.NovaFormat
import com.novaos.perfmon.PerformanceMonitor
import com.novaos.settings.ui.CapabilityMatrixCard
import com.novaos.settings.ui.ChipSelectorRow
import com.novaos.settings.ui.DisclaimerBanner
import com.novaos.settings.ui.GlassCard
import com.novaos.settings.ui.MetricTile
import com.novaos.settings.ui.NovaIcons
import com.novaos.settings.ui.NovaPalette
import com.novaos.settings.ui.PillButton
import com.novaos.settings.ui.ProgressMeter
import com.novaos.settings.ui.SettingSliderRow
import com.novaos.settings.ui.SettingToggleRow
import com.novaos.settings.ui.SparklineChart
import com.novaos.vgpu.GpuCapabilities
import com.novaos.vmem.SwapBenchmarkResult
import com.novaos.vstorage.StorageBenchmarkResult
import com.novaos.vstorage.VirtualDiskMeta
import kotlinx.coroutines.launch

@Composable
internal fun VirtualRamPage(
    config: LauncherConfig,
    accent: Color,
    preferences: LauncherPreferences,
    perfMonitor: PerformanceMonitor
) {
    val scope = rememberCoroutineScope()
    val perf by perfMonitor.snapshot.collectAsState()
    val mem = perf.memory ?: remember(config.vramTargetGb, config.vramCompressionEnabled) {
        perfMonitor.memoryManager.readSnapshot(config.vramTargetGb, config.vramCompressionEnabled)
    }
    var bench by remember { mutableStateOf<SwapBenchmarkResult?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val usedRam = (mem.physicalTotalBytes - mem.physicalAvailableBytes).coerceAtLeast(0L)
    val ramFrac = if (mem.physicalTotalBytes > 0L) usedRam.toFloat() / mem.physicalTotalBytes else 0f
    val heapFrac = mem.jvmHeapUsedBytes.toFloat() / mem.jvmHeapMaxBytes.coerceAtLeast(1L)
    val swapFrac = if (mem.effectiveSwapCapBytes > 0L) mem.swapUsedOnDiskBytes.toFloat() / mem.effectiveSwapCapBytes else 0f

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DisclaimerBanner(
            "Storage-backed virtual memory is NOT equivalent to physical RAM. Android apps always require physical RAM to execute. Up to 20 GB below configures the maximum disk-backed swap pool for NOVA OS launcher caches, capped safely by available free storage."
        )

        GlassCard {
            Text("Real Physical Memory (Device)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(10.dp))
            ProgressMeter(
                label = "Physical RAM Used",
                valueLabel = "${NovaFormat.formatBytes(usedRam)} / ${NovaFormat.formatBytes(mem.physicalTotalBytes)}",
                progress = ramFrac,
                accent = accent
            )
            Spacer(Modifier.height(10.dp))
            ProgressMeter(
                label = "Launcher JVM Heap",
                valueLabel = "${NovaFormat.formatBytes(mem.jvmHeapUsedBytes)} / ${NovaFormat.formatBytes(mem.jvmHeapMaxBytes)}",
                progress = heapFrac,
                accent = NovaPalette.TierA
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Pressure", mem.pressureLevelLabel, if (mem.physicalLowMemory) "Low RAM" else "Healthy", accent, Modifier.weight(1f))
                MetricTile("Own PSS", "${mem.processTotalPssKb / 1024} MB", "Native ${mem.processNativeHeapKb / 1024} MB", NovaPalette.TierA, Modifier.weight(1f))
            }
            if (mem.procMeminfoReadable && mem.swapKernelTotalKb > 0L) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "OS/Kernel Swap (zram): ${mem.swapKernelFreeKb / 1024} MB free / ${mem.swapKernelTotalKb / 1024} MB total",
                    fontSize = 11.sp,
                    color = NovaPalette.TextSecondary
                )
            }
        }

        GlassCard {
            Text("Storage-Backed Swap Pool", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(6.dp))
            ProgressMeter(
                label = "Swap Pool Disk Usage",
                valueLabel = "${NovaFormat.formatBytes(mem.swapUsedOnDiskBytes)} / ${NovaFormat.formatBytes(mem.effectiveSwapCapBytes)}",
                progress = swapFrac,
                accent = NovaPalette.TierB
            )
            Spacer(Modifier.height(8.dp))
            val swapStats = perfMonitor.memoryManager.swapStore.stats()
            Text(
                "${mem.swapSegmentCount} active segments · Compression: ${"%.2f".format(mem.lastCompressionRatio)}x · Hits ${swapStats.hits} / Miss ${swapStats.misses} / Evict ${swapStats.evictions}",
                fontSize = 11.5.sp,
                color = NovaPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            SettingSliderRow(
                title = "Target Virtual Swap Cap",
                valueLabel = "${config.vramTargetGb} GB",
                value = config.vramTargetGb.toFloat(),
                range = 1f..20f,
                steps = 18,
                accent = accent
            ) { v -> preferences.update { it.copy(vramTargetGb = v.toInt()) } }
            SettingToggleRow(
                title = "DEFLATE Memory Compression",
                subtitle = "Compresses cached swap segments before writing to disk",
                checked = config.vramCompressionEnabled,
                accent = accent
            ) { v -> preferences.update { it.copy(vramCompressionEnabled = v) } }

            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(if (busy) "Running…" else "Benchmark 1 MB", accent = accent, enabled = !busy, modifier = Modifier.weight(1f)) {
                    busy = true
                    scope.launch {
                        val res = perfMonitor.memoryManager.runSwapBenchmark(config.vramTargetGb, config.vramCompressionEnabled)
                        bench = res
                        statusMsg = "Benchmark verified=${res.integrityVerified}"
                        perfMonitor.refreshNow()
                        busy = false
                    }
                }
                PillButton("Clear Pool", accent = NovaPalette.Danger, filled = false, modifier = Modifier.weight(1f)) {
                    val freed = perfMonitor.memoryManager.clearSwapPool()
                    statusMsg = "Reclaimed ${NovaFormat.formatBytes(freed)} from swap pool"
                    perfMonitor.refreshNow()
                }
            }
            Spacer(Modifier.height(8.dp))
            PillButton("Allocate 4 MB Test Segment", accent = accent, filled = false, modifier = Modifier.fillMaxWidth()) {
                val ok = perfMonitor.memoryManager.allocateTestPoolSegment(4, config.vramTargetGb, config.vramCompressionEnabled)
                statusMsg = if (ok) "Allocated real 4 MB segment into swap store" else "Insufficient free storage cap"
                perfMonitor.refreshNow()
            }

            bench?.let { b ->
                Spacer(Modifier.height(10.dp))
                Text(
                    "Last 1 MB Swap Test: ${NovaFormat.formatBytes(b.inputBytes.toLong())} → ${NovaFormat.formatBytes(b.compressedBytes.toLong())} (${"%.2f".format(b.compressionRatio)}x) · Write ${"%.2f".format(b.writeCompressMs)} ms · Read ${"%.2f".format(b.readDecompressMs)} ms · SHA/Bytes OK=${b.integrityVerified}",
                    fontSize = 11.sp,
                    color = NovaPalette.TierA
                )
            }
            statusMsg?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, fontSize = 11.sp, color = NovaPalette.TextSecondary)
            }
        }

        CapabilityMatrixCard(capabilities = perfMonitor.memoryManager.capabilities())
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun GpuManagerPage(
    config: LauncherConfig,
    accent: Color,
    preferences: LauncherPreferences,
    perfMonitor: PerformanceMonitor
) {
    val perf by perfMonitor.snapshot.collectAsState()
    val pacing by perfMonitor.gpuManager.framePacing.collectAsState()
    var gpuCaps by remember { mutableStateOf<GpuCapabilities?>(perf.gpuCaps) }

    LaunchedEffect(Unit) {
        gpuCaps = perfMonitor.gpuManager.probeCapabilities()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DisclaimerBanner(
            "Hardware acceleration uses your device's real GPU via Android OpenGL ES / Vulkan. Software cannot multiply physical GPU compute power; NOVA OS optimizes rendering overhead and frame pacing."
        )

        GlassCard {
            Text("GPU & Display Capabilities", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(8.dp))
            gpuCaps?.let { g ->
                Text("${g.glRenderer}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = accent)
                Text("Vendor: ${g.glVendor} · ${g.glEsVersion}", fontSize = 12.sp, color = NovaPalette.TextSecondary)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("Vulkan", if (g.vulkanSupported) g.vulkanVersionLabel.removePrefix("Vulkan ") else "None", "Level ${g.vulkanHardwareLevel}", accent, Modifier.weight(1f))
                    MetricTile("Display", "${g.activeRefreshRateHz.toInt()} Hz", if (g.hdrSupported) "HDR Ready" else "SDR", NovaPalette.TierA, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Resolution: ${g.displayResolution} · Supported rates: ${g.supportedRefreshRatesHz.joinToString { "${it.toInt()} Hz" }}",
                    fontSize = 11.5.sp,
                    color = NovaPalette.TextSecondary
                )
            } ?: Text("Probing EGL/Vulkan capabilities…", fontSize = 12.sp, color = NovaPalette.TextSecondary)
        }

        GlassCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Live Frame Pacing (Choreographer)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
                PillButton("Reset", accent = accent, filled = false) { perfMonitor.gpuManager.resetFrameStats() }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("FPS", "${"%.1f".format(pacing.effectiveFps)}", "Target ${pacing.targetRefreshHz.toInt()} Hz", accent, Modifier.weight(1f))
                MetricTile("Avg Frame", NovaFormat.formatMs(pacing.avgFrameMs), "p95 ${NovaFormat.formatMs(pacing.p95FrameMs)}", NovaPalette.TierA, Modifier.weight(1f))
                MetricTile("Jank", "${pacing.jankFrames}", "/ ${pacing.totalFrames} frames", if (pacing.jankFrames > 0) NovaPalette.TierB else NovaPalette.TierA, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            SparklineChart(
                values = pacing.recentFrameMs,
                maxValue = (1000f / pacing.targetRefreshHz.coerceAtLeast(30f)) * 2.2f,
                accent = accent
            )
            Text("Frame duration trace (ms) · lower & flatter is smoother", fontSize = 10.5.sp, color = NovaPalette.TextSecondary, modifier = Modifier.padding(top = 4.dp))
        }

        GlassCard {
            Text("Rendering Profile", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(8.dp))
            ChipSelectorRow(
                items = RenderProfile.entries.map { it.displayName },
                selectedIndex = RenderProfile.entries.indexOf(config.renderProfile),
                accent = accent
            ) { idx -> preferences.update { it.copy(renderProfile = RenderProfile.entries[idx]) } }
            Spacer(Modifier.height(6.dp))
            Text(config.renderProfile.description, fontSize = 12.sp, color = NovaPalette.TextSecondary)
        }

        CapabilityMatrixCard(capabilities = perfMonitor.gpuManager.capabilities())
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun StorageManagerPage(
    accent: Color,
    perfMonitor: PerformanceMonitor
) {
    val scope = rememberCoroutineScope()
    val perf by perfMonitor.snapshot.collectAsState()
    val st = perf.storage ?: remember { perfMonitor.storageManager.readSnapshot() }
    var disks by remember { mutableStateOf(perfMonitor.storageManager.listVirtualDisks()) }
    var ioBench by remember { mutableStateOf<StorageBenchmarkResult?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val usedFrac = if (st.totalInternalBytes > 0L) st.usedInternalBytes.toFloat() / st.totalInternalBytes else 0f

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard {
            Text("Internal Storage Telemetry", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(10.dp))
            ProgressMeter(
                label = "Device Storage Used",
                valueLabel = "${NovaFormat.formatBytes(st.usedInternalBytes)} / ${NovaFormat.formatBytes(st.totalInternalBytes)}",
                progress = usedFrac,
                accent = accent
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Available", NovaFormat.formatBytes(st.availableInternalBytes), "Free space", NovaPalette.TierA, Modifier.weight(1f))
                MetricTile("APK Size", NovaFormat.formatBytes(st.appApkBytes), "Lightweight", accent, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Cache", NovaFormat.formatBytes(st.appCacheBytes), "App-owned", NovaPalette.TierB, Modifier.weight(1f))
                MetricTile("Swap Pool", NovaFormat.formatBytes(st.swapPoolBytes), "Disk-backed", accent, Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Clear Cache", accent = accent, modifier = Modifier.weight(1f)) {
                    val freed = perfMonitor.storageManager.clearAppCache()
                    statusMsg = "Cleared ${NovaFormat.formatBytes(freed)} cache"
                    perfMonitor.refreshNow()
                }
                PillButton(if (busy) "Testing…" else "Run I/O Bench", accent = accent, filled = false, enabled = !busy, modifier = Modifier.weight(1f)) {
                    busy = true
                    scope.launch {
                        ioBench = perfMonitor.storageManager.runIoBenchmark()
                        busy = false
                    }
                }
            }
            ioBench?.let { b ->
                Spacer(Modifier.height(8.dp))
                Text(
                    "4 MB Sequential I/O: Write ${"%.1f".format(b.writeMbPerSec)} MB/s · Read ${"%.1f".format(b.readMbPerSec)} MB/s · Verified=${b.verified}",
                    fontSize = 11.sp,
                    color = NovaPalette.TierA
                )
            }
            statusMsg?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, fontSize = 11.sp, color = NovaPalette.TextSecondary)
            }
        }

        GlassCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Virtual Disk Containers (.nvd)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
                    Text("CRC32-verified sparse headers ready for AOSP mount integration", fontSize = 11.sp, color = NovaPalette.TextSecondary)
                }
                PillButton("+ 256 MB", accent = accent) {
                    val res = perfMonitor.storageManager.createVirtualDisk("nova_${System.currentTimeMillis() % 1000}", 256)
                    res.onSuccess {
                        disks = perfMonitor.storageManager.listVirtualDisks()
                        statusMsg = "Created sparse container ${it.fileName}"
                        perfMonitor.refreshNow()
                    }.onFailure {
                        statusMsg = it.message
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (disks.isEmpty()) {
                Text("No virtual disk containers created yet.", fontSize = 12.sp, color = NovaPalette.TextSecondary)
            } else {
                disks.forEach { disk ->
                    VirtualDiskRow(
                        disk = disk,
                        accent = accent,
                        onVerify = {
                            val testPayload = "NOVA_OS_BLOCK_TEST_${System.currentTimeMillis()}".toByteArray()
                            val res = perfMonitor.storageManager.writeDiskPayload(disk.fileName, testPayload)
                            res.onSuccess { rep ->
                                statusMsg = "Verified ${rep.fileName}: Header=${rep.headerValid}, Block=${rep.payloadBytes}B, CRC=${rep.payloadCrcHex} (${if (rep.payloadCrcValid) "OK" else "ERR"})"
                            }.onFailure { err ->
                                statusMsg = "Verify failed: ${err.message}"
                            }
                            disks = perfMonitor.storageManager.listVirtualDisks()
                            perfMonitor.refreshNow()
                        },
                        onDelete = {
                            perfMonitor.storageManager.deleteVirtualDisk(disk.fileName)
                            disks = perfMonitor.storageManager.listVirtualDisks()
                            perfMonitor.refreshNow()
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        }

        CapabilityMatrixCard(capabilities = perfMonitor.storageManager.capabilities())
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun VirtualDiskRow(
    disk: VirtualDiskMeta,
    accent: Color,
    onVerify: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(1.dp, NovaPalette.Border, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(disk.fileName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Text(
                "Logical ${disk.logicalCapacityMb} MB · Sparse disk ${NovaFormat.formatBytes(disk.actualDiskBytes)} · CRC ${disk.checksumHex} ${if (disk.headerMagicValid) "OK" else "ERR"}",
                fontSize = 10.5.sp,
                color = if (disk.headerMagicValid) NovaPalette.TierA else NovaPalette.Danger
            )
        }
        Spacer(Modifier.width(6.dp))
        PillButton("Test R/W", accent = accent, filled = false, onClick = onVerify)
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(NovaPalette.Danger.copy(alpha = 0.14f))
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Icon(NovaIcons.Trash, contentDescription = "Delete", tint = NovaPalette.Danger, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun PerformanceMonitorPage(
    accent: Color,
    perfMonitor: PerformanceMonitor
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val perf by perfMonitor.snapshot.collectAsState()
    val suite by perfMonitor.lastSuite.collectAsState()
    var runningBench by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard {
            Text("Real-Time Launcher Telemetry", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Text("Sampling pauses automatically when NOVA OS is backgrounded.", fontSize = 11.sp, color = NovaPalette.TextSecondary)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Cold Start", if (perf.coldStartupMs > 0) "${perf.coldStartupMs} ms" else "—", "To first frame", accent, Modifier.weight(1f))
                MetricTile("CPU", "${"%.1f".format(perf.cpu?.processCpuPercent ?: 0f)}%", perf.cpu?.thermalStatusLabel ?: "—", NovaPalette.TierA, Modifier.weight(1f))
                MetricTile("FPS", "${"%.0f".format(perf.framePacing.effectiveFps)}", "${perf.framePacing.jankFrames} jank", accent, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Text("Process CPU Utilization Trace", fontSize = 11.sp, color = NovaPalette.TextSecondary)
            Spacer(Modifier.height(4.dp))
            SparklineChart(perf.cpuHistory, maxValue = 1f, accent = NovaPalette.TierA)
            Spacer(Modifier.height(8.dp))
            Text("Physical RAM Pressure Trace", fontSize = 11.sp, color = NovaPalette.TextSecondary)
            Spacer(Modifier.height(4.dp))
            SparklineChart(perf.ramHistory, maxValue = 1f, accent = accent)
        }

        perf.cpu?.let { cpu ->
            GlassCard {
                Text("CPU & Power Subsystem", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
                Spacer(Modifier.height(6.dp))
                Text("${cpu.socModel} · ${cpu.coreCount} cores · ${cpu.supportedAbis.joinToString(", ")}", fontSize = 12.sp, color = accent)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Thermal: ${cpu.thermalStatusLabel} · Power Saver: ${if (cpu.powerSaveMode) "ON" else "OFF"} · Pending JobScheduler jobs: ${cpu.scheduledJobsCount}",
                    fontSize = 11.5.sp,
                    color = NovaPalette.TextSecondary
                )
                if (cpu.freqReadable) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Core clocks: ${cpu.coreFrequenciesKhz.filter { it > 0 }.joinToString(" · ") { NovaFormat.formatGhz(it) }}",
                        fontSize = 11.sp,
                        color = NovaPalette.TextSecondary
                    )
                } else {
                    Spacer(Modifier.height(4.dp))
                    Text("Per-core sysfs frequencies restricted by SELinux on this device.", fontSize = 11.sp, color = NovaPalette.TextSecondary)
                }
            }
        }

        GlassCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(if (runningBench) "Benchmarking…" else "Run Full Benchmark", accent = accent, enabled = !runningBench, modifier = Modifier.weight(1f)) {
                    runningBench = true
                    scope.launch {
                        perfMonitor.runFullBenchmark()
                        runningBench = false
                    }
                }
                PillButton("Export Report", accent = accent, filled = false, modifier = Modifier.weight(1f)) {
                    val text = perfMonitor.buildDiagnosticsReport()
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "NOVA OS Telemetry Report")
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(intent, "Export NOVA OS Report"))
                }
            }
            suite?.let { b ->
                Spacer(Modifier.height(10.dp))
                Text("Swap 1 MB: ${"%.2f".format(b.swapBenchmark.writeCompressMs)} ms write / ${"%.2f".format(b.swapBenchmark.readDecompressMs)} ms read (${"%.2f".format(b.swapBenchmark.compressionRatio)}x)", fontSize = 11.5.sp, color = NovaPalette.TierA)
                Text("Storage 4 MB: ${"%.1f".format(b.storageBenchmark.writeMbPerSec)} MB/s write / ${"%.1f".format(b.storageBenchmark.readMbPerSec)} MB/s read", fontSize = 11.5.sp, color = NovaPalette.TierA)
                Text("CPU Prime Sieve (150k): ${"%.2f".format(b.cpuPrimeScoreMs)} ms", fontSize = 11.5.sp, color = accent)
            }
        }

        CapabilityMatrixCard(title = "CPU Manager Capability Boundaries", capabilities = perfMonitor.cpuManager.capabilities())
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun ApplicationManagerPage(
    config: LauncherConfig,
    accent: Color,
    preferences: LauncherPreferences,
    appManager: NovaAppManager,
    onPickApkFile: () -> Unit,
    onRequestDefaultHome: () -> Unit
) {
    val apps by appManager.apps.collectAsState()
    val imported by appManager.importedApks.collectAsState()
    val scope = rememberCoroutineScope()
    var rootStatus by remember(config.rootAccessEnabled) {
        mutableStateOf(appManager.rootManager.inspectStatus(config.rootAccessEnabled))
    }
    var verifyingRoot by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        appManager.refreshImportedApks()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DisclaimerBanner(
            "Imported APKs are validated (SHA-256 + metadata) and handed off to Android's official Package Installer. A normal launcher cannot run APKs outside Android's ART runtime, isolate their physical RAM, or grant root without Magisk/KernelSU."
        )

        GlassCard {
            Text("Launcher Role & Visibility", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Imported", "${config.importedPackages.size}", if (config.showOnlyImportedApps) "Only visible" else "All shown", accent, Modifier.weight(1f))
                MetricTile("Default Home", if (appManager.isDefaultLauncher()) "Active" else "Not Set", "ROLE_HOME", if (appManager.isDefaultLauncher()) NovaPalette.TierA else NovaPalette.TierB, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            SettingToggleRow(
                "Show Only Imported Apps",
                "Hide non-imported device apps from Home & App Drawer",
                config.showOnlyImportedApps,
                accent
            ) { v ->
                preferences.update { it.copy(showOnlyImportedApps = v) }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Set Default Home", accent = accent, modifier = Modifier.weight(1f), onClick = onRequestDefaultHome)
                PillButton(
                    if (appManager.hasUsageStatsPermission()) "Usage Access ✓" else "Usage Access",
                    accent = accent,
                    filled = false,
                    modifier = Modifier.weight(1f)
                ) { appManager.openUsageAccessSettings() }
            }
        }

        GlassCard {
            Text("Root Access Control (Real Check)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                rootStatus.statusLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    rootStatus.verifiedUidZero && config.rootAccessEnabled -> NovaPalette.TierA
                    rootStatus.isDeviceRooted -> NovaPalette.TierB
                    else -> NovaPalette.Danger
                }
            )
            Spacer(Modifier.height(6.dp))
            SettingToggleRow(
                "Root Access Policy (ON / OFF)",
                if (rootStatus.isDeviceRooted) {
                    "Allows NOVA OS to request real su/Magisk/KernelSU privileges."
                } else {
                    "No su binary found on this device. Turning ON will NOT fake root."
                },
                config.rootAccessEnabled,
                accent
            ) { enabled ->
                preferences.update { it.copy(rootAccessEnabled = enabled) }
                if (enabled) {
                    verifyingRoot = true
                    scope.launch {
                        rootStatus = appManager.rootManager.verifyRootAccess(policyEnabled = true)
                        verifyingRoot = false
                    }
                } else {
                    rootStatus = appManager.rootManager.inspectStatus(policyEnabled = false)
                }
            }
            Text(
                "Note: Root permission for other Android apps is controlled by Magisk, KernelSU, or APatch — not by a launcher APK.",
                fontSize = 11.sp,
                color = NovaPalette.TextSecondary,
                lineHeight = 15.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(
                    if (verifyingRoot) "Checking su…" else "Verify Root (su -c id)",
                    accent = accent,
                    filled = false,
                    enabled = !verifyingRoot && config.rootAccessEnabled,
                    modifier = Modifier.weight(1f)
                ) {
                    verifyingRoot = true
                    scope.launch {
                        rootStatus = appManager.rootManager.verifyRootAccess(policyEnabled = true)
                        verifyingRoot = false
                    }
                }
            }
            if (rootStatus.verificationOutput.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Last check: ${rootStatus.verificationOutput}",
                    fontSize = 10.5.sp,
                    color = if (rootStatus.verifiedUidZero) NovaPalette.TierA else NovaPalette.TextSecondary
                )
            }
            if (rootStatus.suBinaryPath != null || rootStatus.rootManagerPackage != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "Detected: su=${rootStatus.suBinaryPath ?: "none"} · mgr=${rootStatus.rootManagerPackage ?: "none"}",
                    fontSize = 10.5.sp,
                    color = NovaPalette.TextSecondary
                )
            }
        }

        GlassCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("APK Import & Installer", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
                    Text(
                        if (appManager.canRequestPackageInstalls()) "Package Installer permission ready"
                        else "Tap Install to grant 'Install Unknown Apps'",
                        fontSize = 11.sp,
                        color = NovaPalette.TextSecondary
                    )
                }
                PillButton("Import APK", accent = accent, onClick = onPickApkFile)
            }
            Spacer(Modifier.height(10.dp))
            if (imported.isEmpty()) {
                Text("No imported APK packages yet. Pick an .apk file via Android Storage Access Framework.", fontSize = 12.sp, color = NovaPalette.TextSecondary)
            } else {
                imported.forEach { apk ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .border(1.dp, NovaPalette.Border, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Text(apk.appLabel, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = NovaPalette.TextPrimary)
                        Text("${apk.packageName} · v${apk.versionName} (${NovaFormat.formatBytes(apk.sizeBytes)})", fontSize = 11.sp, color = NovaPalette.TextSecondary)
                        Text(
                            if (apk.isValid) "SHA-256: ${apk.sha256Short}… · ${apk.requestedPermissionsCount} perms"
                            else apk.errorMessage ?: "Invalid APK",
                            fontSize = 10.5.sp,
                            color = if (apk.isValid) NovaPalette.TierA else NovaPalette.Danger
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton("Install via Android", accent = accent, enabled = apk.isValid, modifier = Modifier.weight(1f)) {
                                appManager.installImportedApk(apk)
                            }
                            PillButton("Remove", accent = NovaPalette.Danger, filled = false) {
                                scope.launch { appManager.deleteImportedApk(apk) }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }

        GlassCard {
            Text("Hidden Applications (${config.hiddenPackages.size})", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaPalette.TextPrimary)
            Spacer(Modifier.height(8.dp))
            if (config.hiddenPackages.isEmpty()) {
                Text("Long-press any app in the App Drawer to hide it.", fontSize = 12.sp, color = NovaPalette.TextSecondary)
            } else {
                config.hiddenPackages.forEach { pkg ->
                    val label = apps.firstOrNull { it.packageName == pkg }?.label ?: pkg
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(label, fontSize = 13.sp, color = NovaPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        PillButton("Unhide", accent = accent, filled = false) {
                            preferences.toggleHiddenApp(pkg)
                        }
                    }
                }
            }
        }

        CapabilityMatrixCard(capabilities = appManager.capabilities())
        Spacer(Modifier.height(24.dp))
    }
}
