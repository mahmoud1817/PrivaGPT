package com.privagpt.mobile.features.engine

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.annotation.MainThread
import com.privagpt.mobile.AppContainer
import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.local.LocalRuntimeState
import com.privagpt.mobile.ui.theme.AppLocale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class LocalBenchmarkState(
    val running: Boolean = false,
    val completeSamples: Int = 0,
    val targetSamples: Int = 0,
    val reports: List<BenchmarkReport> = emptyList(),
    val status: String? = null,
)

/** User-initiated local measurements. No network, tools, or user documents. */
internal class LocalBenchmarkRunner(
    private val scope: CoroutineScope,
    private val container: AppContainer,
    private val interactiveInferenceBusy: () -> Boolean,
) {
    private val mutable = MutableStateFlow(LocalBenchmarkState())
    val state = mutable.asStateFlow()
    private var job: Job? = null

    @MainThread
    fun start(depth: BenchmarkDepth = BenchmarkDepth.QUICK) {
        if (mutable.value.running) return
        val path = container.keyStore.selectedLocalModelPath
        val runtime = container.modelManager.state.value
        val loadedGeneration = runtime.loadGeneration
        if (path.isBlank() || runtime.loadedModelPath != path || runtime.loadedFormat == null ||
            loadedGeneration == null || runtime.isLoading
        ) {
            mutable.value = mutable.value.copy(status = AppLocale.pick(
                "حمّل النموذج المحلي أولًا من الزر أعلاه.",
                "Use Load above before benchmarking the selected local model."
            ))
            return
        }
        val profile = container.hardwareProfile.value
        launchWork(depth.warmTrials) {
            val (samples, memory) = sampleProcessMemory {
                val samples = ArrayList<BenchmarkSample>(depth.warmTrials)
                repeat(depth.warmTrials) {
                    check(!interactiveInferenceBusy()) { "Interactive inference is busy." }
                    check(container.keyStore.selectedLocalModelPath == path) { "The selected model changed." }
                    samples += withTimeoutOrNull(75_000) {
                        measure { sink ->
                            container.localLlmEngine.streamGenerate(
                                modelPathOrUri = path,
                                profile = profile,
                                systemPrompt = "Answer concisely.",
                                contextBlock = "",
                                userPrompt = "Write three short sentences explaining on-device AI privacy.",
                                history = emptyList(),
                                useStructuredToolSchema = false,
                                resetContextBeforeRun = true,
                                requireAlreadyLoaded = true,
                                expectedLoadGeneration = loadedGeneration,
                            ).collect(sink)
                        }
                    } ?: error("Benchmark sample timed out.")
                    mutable.update { it.copy(completeSamples = samples.size) }
                }
                samples
            }
            modelReport(runtime, BENCHMARK_PROTOCOL, depth, samples, memory)
        }
    }

    @MainThread
    fun startColdLoad(depth: BenchmarkDepth = BenchmarkDepth.QUICK) {
        if (mutable.value.running) return
        val path = container.keyStore.selectedLocalModelPath
        val manager = container.modelManager
        val snapshot = manager.state.value
        if (path.isBlank() || snapshot.loadedModelPath != null || snapshot.isLoading) {
            mutable.value = mutable.value.copy(status = AppLocale.pick(
                "اختر نموذجًا من دون تحميله، وفرّغ أي نموذج محمّل من الذاكرة أولًا.",
                "Select a model without loading it and unload any currently loaded model first."
            ))
            return
        }
        val profile = container.hardwareProfile.value
        launchWork(depth.coldTrials) {
            val (result, memory) = sampleProcessMemory {
                val samples = ArrayList<BenchmarkSample>(depth.coldTrials)
                var first: LocalRuntimeState? = null
                var previous: LocalRuntimeState? = null
                repeat(depth.coldTrials) {
                    check(!interactiveInferenceBusy()) { "Interactive inference is busy." }
                    val trial = manager.benchmarkLoadUnloadedModel(path, profile, previous?.loadGeneration)
                    val loaded = trial.runtime
                    val reference = first ?: loaded.also { first = it }
                    check(loaded.loadedModelPath == path && loaded.loadGeneration != null &&
                        loaded.loadedModelName == reference.loadedModelName && loaded.loadedFormat == reference.loadedFormat &&
                        loaded.loadedArchitecture == reference.loadedArchitecture && loaded.loadedModelBytes == reference.loadedModelBytes
                    ) { "Benchmark model metadata changed." }
                    samples += BenchmarkSample(null, null, null, null, coldLoadMs = trial.millis)
                    previous = loaded
                    mutable.update { it.copy(completeSamples = samples.size) }
                }
                checkNotNull(first) to samples
            }
            modelReport(result.first, COLD_BENCHMARK_PROTOCOL, depth, result.second, memory)
        }
    }

    @MainThread
    fun startSearch(context: Context, depth: BenchmarkDepth = BenchmarkDepth.QUICK) {
        val appContext = context.applicationContext
        launchWork(FIXTURE_QUERY_COUNT * depth.perQueryTrials) {
            val samples = measureFixtureRetrieval(appContext, depth.perQueryTrials) { completed ->
                mutable.update { it.copy(completeSamples = completed) }
            }
            BenchmarkReport(
                capturedAtMs = System.currentTimeMillis(), device = deviceLabel(), androidApi = Build.VERSION.SDK_INT,
                model = null, format = null, architecture = null, quantizationFromName = null,
                modelBytes = null, lastLoadReportedMs = null, processPssAfterKiB = null,
                samples = samples, protocol = SEARCH_BENCHMARK_PROTOCOL, depth = depth
            )
        }
    }

    private fun modelReport(
        runtime: LocalRuntimeState,
        protocol: String,
        depth: BenchmarkDepth,
        samples: List<BenchmarkSample>,
        memory: BenchmarkMemory,
    ) = BenchmarkReport(
        capturedAtMs = System.currentTimeMillis(), device = deviceLabel(), androidApi = Build.VERSION.SDK_INT,
        model = runtime.loadedModelName,
        format = checkNotNull(runtime.loadedFormat).name,
        architecture = runtime.loadedArchitecture.takeUnless { it.isBlank() || it == "unknown" },
        quantizationFromName = benchmarkQuantizationHint(runtime.loadedModelName),
        modelBytes = runtime.loadedModelBytes,
        lastLoadReportedMs = runtime.lastLoadMs?.takeIf { it >= 0 && protocol == BENCHMARK_PROTOCOL },
        processPssAfterKiB = memory.lastPssKiB,
        samples = samples, protocol = protocol, depth = depth, memorySamples = memory.samples,
        sampledMaxPssKiB = memory.maxPssKiB, sampledMaxRssKiB = memory.maxRssKiB,
        memorySamplingIntervalMs = BENCHMARK_MEMORY_INTERVAL_MS
    )

    private fun deviceLabel() = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

    @MainThread
    private fun launchWork(trials: Int, block: suspend () -> BenchmarkReport) {
        if (mutable.value.running) return
        if (interactiveInferenceBusy()) {
            mutable.value = mutable.value.copy(status = AppLocale.pick(
                "انتظر حتى تكتمل المحادثة أو ينتهي المساعد من الرد.", "Wait for chat or the assistant to finish."
            ))
            return
        }
        mutable.value = mutable.value.copy(running = true, completeSamples = 0, targetSamples = trials, status = null)
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val report = withContext(Dispatchers.IO) { block() }
                mutable.update { it.copy(reports = (it.reports + report).takeLast(8)) }
            } catch (cancelled: CancellationException) {
                mutable.value = mutable.value.copy(status = AppLocale.pick("اتلغى القياس.", "Benchmark cancelled."))
                throw cancelled
            } catch (_: Exception) {
                // Do not export filenames, URIs or raw runtime exception text.
                mutable.value = mutable.value.copy(status = AppLocale.pick(
                    "لم يكتمل القياس. تحقق من حالة تحميل النموذج ومن عدم وجود طلب آخر قيد المعالجة.",
                    "Measurement did not finish. Check the model load state and wait for other requests to finish."
                ))
            } finally {
                mutable.update { it.copy(running = false) }
            }
        }
    }

    @MainThread
    fun cancel() {
        job?.cancel()
    }

    private suspend fun measure(consume: suspend (suspend (AiStreamEvent) -> Unit) -> Unit): BenchmarkSample {
        val start = SystemClock.elapsedRealtime()
        var ttft: Long? = null
        var completed: AiStreamEvent.Completed? = null
        consume { event ->
            when (event) {
                is AiStreamEvent.Token -> if (ttft == null && event.delta.isNotEmpty()) {
                    ttft = SystemClock.elapsedRealtime() - start
                }
                is AiStreamEvent.Completed -> completed = event
                is AiStreamEvent.Error -> error("Local inference failed.")
                is AiStreamEvent.ToolCallsDetected -> Unit
            }
        }
        val reply = checkNotNull(completed)
        check(reply.fullText.isNotBlank())
        return BenchmarkSample(ttft, SystemClock.elapsedRealtime() - start,
            reply.tokensPerSec?.takeIf { it.isFinite() && it > 0 }, reply.fullText.length)
    }

}
