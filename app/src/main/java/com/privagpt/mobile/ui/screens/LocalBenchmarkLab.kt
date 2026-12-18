package com.privagpt.mobile.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.features.engine.BenchmarkDepth
import com.privagpt.mobile.features.engine.BenchmarkPercentiles
import com.privagpt.mobile.features.engine.LocalBenchmarkRunner
import com.privagpt.mobile.features.engine.SEARCH_BENCHMARK_PROTOCOL
import com.privagpt.mobile.features.engine.benchmarkCsv
import com.privagpt.mobile.features.engine.benchmarkJson
import com.privagpt.mobile.ui.theme.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalBenchmarkLab(runner: LocalBenchmarkRunner, ready: Boolean, coldReady: Boolean) {
    val state by runner.state.collectAsState()
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var depth by remember { mutableStateOf(BenchmarkDepth.QUICK) }
    var exportResult by remember { mutableStateOf<Boolean?>(null) }
    val write: (Uri?, String) -> Unit = { uri, payload ->
        if (uri != null) {
            scope.launch {
                exportResult = try {
                    withContext(Dispatchers.IO) {
                        val stream = resolver.openOutputStream(uri, "wt") ?: error("No destination stream")
                        stream.writer(Charsets.UTF_8).use { it.write(payload) }
                    }
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            }
        }
    }
    val jsonExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        write(it, benchmarkJson(state.reports))
    }
    val csvExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        write(it, benchmarkCsv(state.reports))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr("مختبر الأداء المحلي", "On-device benchmark lab"), style = MaterialTheme.typography.titleSmall)
        Text(
            tr("يبدأ اختبار التوليد بسياق جديد من دون تحميل تلقائي. يبدأ اختبار التحميل بعد إخلاء ذاكرة المحرك ويترك النموذج محمّلًا. يستخدم اختبار البحث أمثلة تجريبية بدلًا من ملفاتك.",
                "Generation resets runtime context without loading. Load timing starts with an unloaded runtime and leaves the model loaded. Search uses a test corpus, not your files."),
            style = MaterialTheme.typography.bodySmall
        )
        if (!ready && !state.running) {
            Text(tr("استخدم زر التحميل أعلاه لتحضير النموذج الذي تريد قياس أدائه.", "Use Load above to prepare the model to measure."), style = MaterialTheme.typography.bodySmall)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = depth == BenchmarkDepth.QUICK, enabled = !state.running,
                onClick = { depth = BenchmarkDepth.QUICK }, label = { Text(tr("سريع", "Quick")) }
            )
            FilterChip(
                selected = depth == BenchmarkDepth.REPEATED, enabled = !state.running,
                onClick = { depth = BenchmarkDepth.REPEATED }, label = { Text(tr("٢٠ محاولة لكل قياس", "20 each")) }
            )
        }
        Text(
            if (depth == BenchmarkDepth.QUICK) tr(
                "٣ محاولات توليد، تحميل واحد أو محاولة واحدة لكل سؤال. لا يُعرض p95.",
                "Three generation trials, one load, or one trial per search query. No p95."
            ) else tr(
                "تُجرى ٢٠ محاولة للنشاط المختار، ولكل سؤال في اختبار البحث. قد يستغرق الاختبار وقتًا ويرفع حرارة الجهاز. لا يفرّغ التحميل المتكرر إلا النموذج الذي حمّله الاختبار.",
                "20 trials of the selected activity (per query for search). May take time and warm the phone. Repeated load unloads only the model that this run loaded."
            ),
            style = MaterialTheme.typography.bodySmall
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = state.running || ready, onClick = {
                if (state.running) runner.cancel() else runner.start(depth)
            }) {
                Text(if (state.running) tr("إلغاء القياس", "Cancel benchmark") else tr("ابدأ القياس", "Run benchmark"))
            }
            if (!state.running) {
                OutlinedButton(enabled = coldReady, onClick = { runner.startColdLoad(depth) }) {
                    Text(tr("قِس التحميل", "Measure load"))
                }
                OutlinedButton(onClick = { runner.startSearch(context, depth) }) {
                    Text(tr("قِس البحث", "Measure search"))
                }
            }
            if (!state.running && state.reports.isNotEmpty()) {
                OutlinedButton(onClick = { jsonExport.launch("privagpt-benchmark.json") }) { Text(tr("حفظ JSON", "Save JSON")) }
                OutlinedButton(onClick = { csvExport.launch("privagpt-benchmark.csv") }) { Text(tr("حفظ CSV", "Save CSV")) }
            }
        }
        if (state.running) Text("${state.completeSamples}/${state.targetSamples}")
        state.status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        for (report in state.reports.asReversed()) {
            val label = if (report.depth == BenchmarkDepth.QUICK) tr("سريع", "Quick") else tr("متكرر", "Repeated")
            if (report.protocol == SEARCH_BENCHMARK_PROTOCOL) {
                Text(tr("بحث · بيانات تجريبية بدون توليد", "Search · fixture data, no generation") + " · " + label,
                    style = MaterialTheme.typography.labelLarge)
                for ((query, stats) in report.fixtureQueries) {
                    Text(
                        tr("سؤال", "Query") + " $query · " + tr("نص", "Text") + " " + latency(stats.search, "µs") +
                            " · " + tr("استرجاع", "Retrieval") + " " + latency(stats.retrieval, "µs"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else {
                Text("${report.model} • ${report.format} · $label", style = MaterialTheme.typography.labelLarge)
                if (report.cold != null) {
                    Text(tr("تحميل المحرك بعد تفريغه", "Load from unloaded runtime") + ": " + latency(report.cold, "ms"),
                        style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        "TTFT: ${latency(report.ttft, "ms")} · " +
                            "${tr("الزمن الكلي", "Total")}: ${latency(report.total, "ms")}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    tr("أعلى قراءة للذاكرة", "Highest sampled process memory") +
                        ": PSS ${report.sampledMaxPssKiB ?: "—"} / RSS ${report.sampledMaxRssKiB ?: "—"} KiB",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        if (state.reports.isNotEmpty()) {
            Text(
                tr("التقرير فيه اسم الجهاز والنموذج. قياس التحميل لا يمسح كاش النظام. عيّنات الذاكرة كل نصف ثانية تقريبًا وقد تفوّت الذروة.",
                    "Exports include device and model names. Load does not clear the OS cache. Memory is sampled about every 500 ms and may miss peaks."),
                style = MaterialTheme.typography.bodySmall
            )
        }
        exportResult?.let { ok ->
            Text(
                if (ok) tr("اتحفظ تقرير القياس.", "Benchmark report saved.")
                else tr("تعذّر حفظ التقرير في هذا الموقع.", "Could not save the report to that location."),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

private fun latency(stats: BenchmarkPercentiles?, unit: String): String = when {
    stats == null -> "—"
    stats.count == 1 -> "${stats.p50} $unit (n=1)"
    stats.p95 == null -> "p50 ${stats.p50} $unit (n=${stats.count})"
    else -> "p50/p95 ${stats.p50}/${stats.p95} $unit (n=${stats.count})"
}
