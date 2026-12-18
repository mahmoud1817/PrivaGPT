package com.privagpt.mobile.features.netdiag

import com.privagpt.mobile.core.privacy.PrivacyFirewall
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.privagpt.mobile.PrivaGptApplication
import com.privagpt.mobile.ui.components.ToolBackButton
import com.privagpt.mobile.ui.theme.PrivaAmber
import com.privagpt.mobile.ui.theme.PrivaCrimson
import com.privagpt.mobile.ui.theme.PrivaCyan
import com.privagpt.mobile.ui.theme.PrivaEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

@Composable
fun NetworkDiagScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val container = remember { (ctx.applicationContext as PrivaGptApplication).container }
    val scope = rememberCoroutineScope()

    var transportSummary by remember { mutableStateOf("Checking network...") }
    var dnsServersText by remember { mutableStateOf("DNS: unknown") }
    var testing by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<TargetProbeResult>>(emptyList()) }

    suspend fun runDiagnostics() {
        testing = true
        withContext(Dispatchers.IO) {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val net = cm?.activeNetwork
            val caps = cm?.getNetworkCapabilities(net)
            val lp = cm?.getLinkProperties(net)

            val types = buildList {
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) add("Wi-Fi")
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) add("Cellular 4G/5G")
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) add("VPN")
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true) add("Ethernet")
            }
            val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            val dnsList = lp?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()

            withContext(Dispatchers.Main) {
                transportSummary = if (types.isEmpty()) "غير متصل ❌" else "${types.joinToString(" + ")} • ${if (validated) "Internet Validated ✅" else "No Internet ⚠️"}"
                dnsServersText = if (dnsList.isEmpty()) "DNS: Auto / Unavailable" else "DNS Servers: ${dnsList.joinToString(", ")}"
            }

            val targets = NetworkDiagEngine.DEFAULT_TARGETS.toMutableList()
            NetworkDiagEngine.extractHostAndPort(container.keyStore.apiBaseUrl)?.let { (customHost, customPort) ->
                if (targets.none { it.host.equals(customHost, ignoreCase = true) }) {
                    targets.add(0, DiagTarget("active_api", "🎯 Active Endpoint ($customHost)", customHost, customPort))
                }
            }

            val probed = coroutineScope {
                targets.map { tgt ->
                    async {
                        val dnsStart = System.nanoTime()
                        val resolved = if (PrivacyFirewall.deny("network_diagnostics")) null
                            else runCatching { InetAddress.getByName(tgt.host) }.getOrNull()
                        val dnsMs = if (resolved != null) ((System.nanoTime() - dnsStart) / 1_000_000L).coerceAtLeast(1L) else null
                        val samples = if (resolved == null) {
                            listOf(null, null, null)
                        } else {
                            (1..3).map {
                                runCatching {
                                    check(!PrivacyFirewall.deny("network_diagnostics"))
                                    val t0 = System.nanoTime()
                                    Socket().use { sock ->
                                        sock.connect(InetSocketAddress(resolved, tgt.port), 2800)
                                    }
                                    ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                                }.getOrNull()
                            }
                        }
                        TargetProbeResult(
                            target = tgt,
                            dnsMs = dnsMs,
                            stats = NetworkDiagEngine.computeStats(samples),
                            resolvedIp = resolved?.hostAddress.orEmpty()
                        )
                    }
                }.awaitAll()
            }
            withContext(Dispatchers.Main) {
                results = probed
                testing = false
            }
        }
    }

    LaunchedEffect(Unit) {
        runDiagnostics()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolBackButton(onBack = onBack)
            Button(enabled = !testing, onClick = { scope.launch { runDiagnostics() } }) {
                Text(if (testing) "جاري الفحص..." else "🔄 إعادة القياس")
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = PrivaCyan.copy(alpha = 0.12f))
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("🌐 تشخيص الشبكة وملقمات الذكاء الاصطناعي", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(transportSummary, style = MaterialTheme.typography.bodySmall, color = PrivaEmerald)
                Text(dnsServersText, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
            }
        }

        if (testing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        results.forEach { res ->
            val color = when {
                res.stats.avgMs == 0L -> PrivaCrimson
                res.stats.avgMs <= 120L -> PrivaEmerald
                res.stats.avgMs <= 260L -> PrivaCyan
                else -> PrivaAmber
            }
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(res.target.labelAr, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${res.target.host}:${res.target.port}" + if (res.resolvedIp.isNotBlank()) " → ${res.resolvedIp}" else "",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Surface(shape = RoundedCornerShape(999.dp), color = color.copy(alpha = 0.16f)) {
                            Text(
                                if (res.stats.avgMs > 0L) "${res.stats.avgMs} ms • ${res.stats.gradeAr}" else res.stats.gradeAr,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = color,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (res.stats.avgMs > 0L) {
                        val barProgress = (res.stats.avgMs / 450f).coerceIn(0.05f, 1f)
                        LinearProgressIndicator(progress = { barProgress }, color = color, modifier = Modifier.fillMaxWidth())
                        Text(
                            "DNS: ${res.dnsMs ?: "-"}ms • Min: ${res.stats.minMs}ms • Max: ${res.stats.maxMs}ms • Jitter: ${res.stats.jitterMs}ms",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}
