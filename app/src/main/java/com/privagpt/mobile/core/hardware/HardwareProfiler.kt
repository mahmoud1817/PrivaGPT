package com.privagpt.mobile.core.hardware

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import java.io.File
import java.util.Locale

enum class DeviceTier(val displayName: String) {
    ENTRY("Entry Tier (<= 4GB RAM)"),
    MID("Mid Tier (6-8GB RAM)"),
    FLAGSHIP("Flagship Tier (12GB+ RAM)")
}

enum class PreferredAiMode(val title: String) {
    LOCAL_GGUF("Mode 1: Local model (Offline)"),
    CLOUD_OPENAI("Mode 2: Cloud API (SSE)"),
    HYBRID_LOCAL_CLOUD("Hybrid (Local + Cloud)");

    companion object {
        /** Never turn a removed handoff selection into cloud consent. */
        internal fun fromStoredPreference(value: String?): PreferredAiMode = when (value) {
            null -> CLOUD_OPENAI // Preserve the existing fresh-install selection.
            else -> entries.firstOrNull { it.name == value } ?: LOCAL_GGUF
        }
    }
}

data class HardwareProfile(
    val deviceModel: String,
    val androidVersion: String,
    val sdkInt: Int,
    val totalRamMb: Long,
    val availRamMb: Long,
    val lowMemoryFlag: Boolean,
    val cpuCores: Int,
    val primaryAbi: String,
    val supportedAbis: List<String>,
    val socModel: String,
    val cpuFeatures: String,
    val hasDotProd: Boolean,
    val hasI8mm: Boolean,
    val tier: DeviceTier,
    val recommendedAiMode: PreferredAiMode,
    val maxLocalModelSizeMb: Int,
    val recommendedContextSize: Int,
    val recommendedThreads: Int,
    val recommendedGpuLayers: Int,
    val idleUnloadTimeoutSec: Int,
    val maxActiveTools: Int,
    val supportsMultiStepLocalAgents: Boolean,
    val guidanceSummary: String,
    val thermalStatus: String = "Nominal",
    val thermalWarning: Boolean = false,
    val batteryPercent: Int = -1,
    val batteryTempC: Float? = null,
    val isCharging: Boolean = false,
    val accelerators: List<String> = emptyList()
) {
    val ramUsagePercent: Int
        get() = if (totalRamMb <= 0) 0 else (((totalRamMb - availRamMb).toDouble() / totalRamMb) * 100.0).toInt().coerceIn(0, 100)
}

object HardwareProfiler {

    private const val ENTRY_RAM_MAX_MB = 4400L
    private const val MID_RAM_MAX_MB = 8900L

    fun profile(context: Context): HardwareProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val cpuFeatures = readCpuFeatures()
        val socModel = readSocModel()
        val abis = Build.SUPPORTED_ABIS.toList()
        val primaryAbi = abis.firstOrNull() ?: "arm64-v8a"
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        val (thermalLabel, thermalWarn) = readThermalState(context)
        val (batteryPct, batteryTemp, charging) = readBatteryState(context)
        val base = classifyHardware(
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidVersion = Build.VERSION.RELEASE ?: "Android",
            sdkInt = Build.VERSION.SDK_INT,
            totalRamBytes = memInfo.totalMem,
            availRamBytes = memInfo.availMem,
            lowMemoryFlag = memInfo.lowMemory,
            cpuCores = cores,
            primaryAbi = primaryAbi,
            supportedAbis = abis,
            socModel = socModel,
            cpuFeatures = cpuFeatures
        )
        val accelerators = detectAccelerators(context, base.hasDotProd, base.hasI8mm, socModel)
        return base.copy(
            thermalStatus = thermalLabel,
            thermalWarning = thermalWarn || (batteryTemp != null && batteryTemp >= 41.0f),
            batteryPercent = batteryPct,
            batteryTempC = batteryTemp,
            isCharging = charging,
            accelerators = accelerators
        )
    }

    /**
     * Pure classification routine so all tier heuristics can be rigorously tested on the JVM.
     */
    fun classifyHardware(
        deviceModel: String,
        androidVersion: String,
        sdkInt: Int,
        totalRamBytes: Long,
        availRamBytes: Long,
        lowMemoryFlag: Boolean,
        cpuCores: Int,
        primaryAbi: String,
        supportedAbis: List<String>,
        socModel: String,
        cpuFeatures: String
    ): HardwareProfile {
        val totalRamMb = (totalRamBytes / (1024L * 1024L)).coerceAtLeast(512L)
        val availRamMb = (availRamBytes / (1024L * 1024L)).coerceAtLeast(0L)
        val featuresLower = cpuFeatures.lowercase(Locale.US)
        val hasDotProd = featuresLower.contains("dotprod") || featuresLower.contains("asimddp")
        val hasI8mm = featuresLower.contains("i8mm")

        val tier = when {
            totalRamMb <= ENTRY_RAM_MAX_MB -> DeviceTier.ENTRY
            totalRamMb <= MID_RAM_MAX_MB -> DeviceTier.MID
            else -> DeviceTier.FLAGSHIP
        }

        val recommendedThreads = when (tier) {
            DeviceTier.ENTRY -> (cpuCores / 2).coerceIn(2, 4)
            DeviceTier.MID -> (cpuCores - 2).coerceIn(4, 6)
            DeviceTier.FLAGSHIP -> (cpuCores - 2).coerceIn(4, 8)
        }

        val is64Bit = primaryAbi.contains("64")
        val (recommendedMode, maxLocalMb, ctxSize, gpuLayers, unloadSec, maxTools, multiStep, guidance) = when (tier) {
            DeviceTier.ENTRY -> {
                val entryMaxMb = if (totalRamMb <= 3584L) 500 else 950
                ProfileTuning(
                    mode = PreferredAiMode.CLOUD_OPENAI,
                    maxLocalMb = entryMaxMb,
                    ctxSize = 1024,
                    gpuLayers = 0,
                    unloadSec = 90,
                    maxTools = 2,
                    multiStep = false,
                    guidance = buildString {
                        append("Entry device (${totalRamMb}MB RAM, $availRamMb MB free). ")
                        append("Recommended: Cloud AI (Fast API) for zero RAM overhead. ")
                        if (is64Bit) {
                            append("For offline Local AI, stick to <=${entryMaxMb}MB Q4 models (SmolLM2-360M / Qwen2.5-0.5B) with mmap + 90s auto-unload.")
                        } else {
                            append("32-bit ABI detected ($primaryAbi): keep local models <=380MB and prefer Cloud AI for complex tasks.")
                        }
                    }
                )
            }
            DeviceTier.MID -> {
                val midMaxMb = if (totalRamMb <= 6500L) 2200 else 3400
                ProfileTuning(
                    mode = PreferredAiMode.LOCAL_GGUF,
                    maxLocalMb = midMaxMb,
                    ctxSize = 2048,
                    gpuLayers = 0,
                    unloadSec = 180,
                    maxTools = 5,
                    multiStep = true,
                    guidance = "Mid-tier device (${totalRamMb}MB RAM, $availRamMb MB free). Comfortably runs 1.5B-3B Q4 GGUF models up to ${midMaxMb}MB with mmap + 2048 context and Hybrid Offline RAG."
                )
            }
            DeviceTier.FLAGSHIP -> {
                val flagshipMaxMb = when {
                    totalRamMb >= 14500L -> 10500
                    totalRamMb >= 10500L -> 6800
                    else -> 5000
                }
                val modelClassLabel = when {
                    totalRamMb >= 14500L -> "7B-14B Q4 GGUF (up to ${flagshipMaxMb}MB)"
                    totalRamMb >= 10500L -> "7B-8B Q4 GGUF (up to ${flagshipMaxMb}MB)"
                    else -> "3B-7B Q4 GGUF (up to ${flagshipMaxMb}MB)"
                }
                ProfileTuning(
                    mode = PreferredAiMode.LOCAL_GGUF,
                    maxLocalMb = flagshipMaxMb,
                    ctxSize = 4096,
                    gpuLayers = 16,
                    unloadSec = 600,
                    maxTools = 16,
                    multiStep = true,
                    guidance = buildString {
                        append("Flagship device (${totalRamMb}MB RAM, $availRamMb MB free, SoC: ${socModel.ifBlank { primaryAbi }}). ")
                        if (hasDotProd || hasI8mm) {
                            append("ARM dotprod/i8mm acceleration available. ")
                        }
                        append("Unlocked $modelClassLabel, 4096 context, Hybrid Offline RAG, and multi-step Shizuku automation.")
                    }
                )
            }
        }

        return HardwareProfile(
            deviceModel = deviceModel,
            androidVersion = androidVersion,
            sdkInt = sdkInt,
            totalRamMb = totalRamMb,
            availRamMb = availRamMb,
            lowMemoryFlag = lowMemoryFlag,
            cpuCores = cpuCores,
            primaryAbi = primaryAbi,
            supportedAbis = supportedAbis,
            socModel = socModel,
            cpuFeatures = cpuFeatures,
            hasDotProd = hasDotProd,
            hasI8mm = hasI8mm,
            tier = tier,
            recommendedAiMode = recommendedMode,
            maxLocalModelSizeMb = maxLocalMb,
            recommendedContextSize = ctxSize,
            recommendedThreads = recommendedThreads,
            recommendedGpuLayers = gpuLayers,
            idleUnloadTimeoutSec = unloadSec,
            maxActiveTools = maxTools,
            supportsMultiStepLocalAgents = multiStep,
            guidanceSummary = guidance
        )
    }

    private fun readCpuFeatures(): String = runCatching {
        File("/proc/cpuinfo").useLines { lines ->
            lines.firstOrNull { it.startsWith("Features", ignoreCase = true) }
                ?.substringAfter(':', "")
                ?.trim()
                .orEmpty()
        }
    }.getOrDefault("")

    private fun readSocModel(): String {
        val sdkSoc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.takeUnless { it == Build.UNKNOWN }.orEmpty()
        } else {
            ""
        }
        if (sdkSoc.isNotBlank()) return sdkSoc
        return Build.HARDWARE.orEmpty()
    }

    private fun readThermalState(context: Context): Pair<String, Boolean> = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Cool" to false
            PowerManager.THERMAL_STATUS_LIGHT -> "Warm" to false
            PowerManager.THERMAL_STATUS_MODERATE -> "Throttling (Moderate)" to true
            PowerManager.THERMAL_STATUS_SEVERE -> "Hot (Severe)" to true
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Critical Heat" to true
            else -> "Nominal" to false
        }
    }.getOrDefault("Nominal" to false)

    private fun readBatteryState(context: Context): Triple<Int, Float?, Boolean> = runCatching {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else -1
        val rawTemp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val tempC = if (rawTemp > 0) rawTemp / 10f else null
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        Triple(pct, tempC, charging)
    }.getOrDefault(Triple(-1, null, false))

    private fun detectAccelerators(
        context: Context,
        hasDotProd: Boolean,
        hasI8mm: Boolean,
        socModel: String
    ): List<String> = buildList {
        add(
            when {
                hasDotProd && hasI8mm -> "CPU (ARM dotprod+i8mm)"
                hasDotProd -> "CPU (ARM dotprod)"
                else -> "CPU"
            }
        )
        val hasVulkan = runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
        }.getOrDefault(false)
        if (hasVulkan) add("GPU (Vulkan)")
        val socUpper = socModel.uppercase(Locale.US)
        when {
            socUpper.startsWith("SM8") || socUpper.startsWith("SM7") || socUpper.contains("QCOM") ->
                add("NPU (Hexagon)")
            socUpper.startsWith("MT69") || socUpper.startsWith("MT68") ->
                add("NPU (APU)")
            socUpper.contains("TENSOR") || socUpper.contains("GS") ->
                add("NPU (TPU)")
            socUpper.contains("EXYNOS") ->
                add("NPU")
        }
    }

    private data class ProfileTuning(
        val mode: PreferredAiMode,
        val maxLocalMb: Int,
        val ctxSize: Int,
        val gpuLayers: Int,
        val unloadSec: Int,
        val maxTools: Int,
        val multiStep: Boolean,
        val guidance: String
    )
}
