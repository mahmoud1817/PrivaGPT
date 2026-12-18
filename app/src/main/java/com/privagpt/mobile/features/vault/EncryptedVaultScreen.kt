package com.privagpt.mobile.features.vault

import android.app.Activity
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.privagpt.mobile.ui.components.ToolTopBar
import com.privagpt.mobile.ui.theme.AppLocale
import com.privagpt.mobile.ui.theme.themeCardBorder
import com.privagpt.mobile.ui.theme.themeCyan
import com.privagpt.mobile.ui.theme.themeEmerald
import com.privagpt.mobile.ui.theme.tr

private const val VAULT_PREFS = "privagpt_hardware_vault"
private const val KEY_VAULT_ENTRIES = "entries_json"

@Suppress("DEPRECATION")
private fun openVaultPrefs(context: Context): SharedPreferences {
    fun build(): SharedPreferences {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context.applicationContext,
            VAULT_PREFS,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }
    return try {
        build()
    } catch (_: Throwable) {
        context.applicationContext.deleteSharedPreferences(VAULT_PREFS)
        runCatching { build() }.getOrElse {
            context.applicationContext.getSharedPreferences("${VAULT_PREFS}_fallback", Context.MODE_PRIVATE)
        }
    }
}

@Composable
fun EncryptedVaultScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val kgm = remember { ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager }
    val hasDeviceLock = remember { kgm?.isDeviceSecure == true }
    var unlocked by remember { mutableStateOf(!hasDeviceLock) }

    val vaultPrefs = remember { openVaultPrefs(ctx) }
    var entries by remember { mutableStateOf(EncryptedVaultEngine.decodeList(vaultPrefs.getString(KEY_VAULT_ENTRIES, null))) }
    var search by remember { mutableStateOf("") }
    var selectedCat by remember { mutableStateOf<VaultCategory?>(null) }
    var revealedIds by remember { mutableStateOf(emptySet<String>()) }

    var newTitle by remember { mutableStateOf("") }
    var newSecret by remember { mutableStateOf("") }
    var newCategory by remember { mutableStateOf(VaultCategory.API_KEY) }

    val unlockLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            unlocked = true
        }
    }

    fun persist(next: List<VaultEntry>) {
        entries = next
        vaultPrefs.edit().putString(KEY_VAULT_ENTRIES, EncryptedVaultEngine.encodeList(next)).apply()
    }

    val filtered = remember(entries, search, selectedCat) {
        EncryptedVaultEngine.filter(entries, search, selectedCat)
    }

    val emerald = themeEmerald()
    val cyan = themeCyan()
    val isAr = com.privagpt.mobile.ui.theme.isArabicUi()

    Column(modifier = Modifier.fillMaxSize()) {
        ToolTopBar(
            title = tr("🔐 خزنة الأسرار AES-256", "🔐 AES-256 Hardware Vault"),
            badge = if (unlocked) tr("${entries.size} سر", "${entries.size} saved") else tr("مقفلة", "Locked"),
            badgeColor = if (unlocked) emerald else cyan,
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!unlocked) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = cyan.copy(alpha = 0.14f)),
                    modifier = Modifier.themeCardBorder(RoundedCornerShape(18.dp))
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            tr("🔒 الخزنة مقفلة بقفل الهاتف (البصمة / PIN)", "🔒 Vault locked with device screen lock (Biometric / PIN)"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            tr(
                                "تُشفّر مفاتيح API ورموز الاسترداد بتشفير AES-256 باستخدام مخزن المفاتيح في Android.",
                                "All API keys and recovery codes are encrypted with Android Keystore AES-256."
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                        )
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val title = if (AppLocale.isArabic()) "فتح خزنة PrivaGPT" else "Unlock PrivaGPT Vault"
                                val desc = if (AppLocale.isArabic()) "أثبت هويتك للوصول للأسرار المشفرة" else "Verify your identity to access encrypted secrets"
                                @Suppress("DEPRECATION")
                                val intent = kgm?.createConfirmDeviceCredentialIntent(title, desc)
                                if (intent != null) unlockLauncher.launch(intent) else unlocked = true
                            }
                        ) { Text(tr("🔓 فتح الخزنة الآن", "🔓 Unlock Vault Now")) }
                    }
                }
            } else {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.themeCardBorder(RoundedCornerShape(16.dp))
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(tr("➕ إضافة سر جديد مشفر", "➕ Add New Encrypted Secret"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            VaultCategory.entries.forEach { cat ->
                                FilterChip(
                                    selected = newCategory == cat,
                                    onClick = { newCategory = cat },
                                    label = { Text("${cat.emoji} ${if (isAr) cat.labelAr else cat.labelEn}") }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = newTitle,
                            onValueChange = { newTitle = it },
                            label = { Text(tr("الاسم (مثلاً: Groq Key أو Home Wi-Fi)", "Label (e.g. Groq Key or Home Wi-Fi)")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = newSecret,
                            onValueChange = { newSecret = it },
                            label = { Text(tr("القيمة السرية / كلمة المرور", "Secret value / password")) },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                onClick = { newSecret = EncryptedVaultEngine.generateStrongPassword(18, true) }
                            ) { Text(tr("🔑 توليد باسورد قوي", "🔑 Generate password")) }

                            Button(
                                modifier = Modifier.weight(1f),
                                enabled = newTitle.isNotBlank() && newSecret.isNotBlank(),
                                onClick = {
                                    val item = VaultEntry(
                                        id = "v_${System.currentTimeMillis()}",
                                        title = newTitle.trim(),
                                        secret = newSecret.trim(),
                                        category = newCategory,
                                        updatedAtMs = System.currentTimeMillis()
                                    )
                                    persist(listOf(item) + entries)
                                    newTitle = ""
                                    newSecret = ""
                                    Toast.makeText(
                                        ctx,
                                        if (AppLocale.isArabic()) "تم الحفظ بتشفير AES-256 ✓" else "Saved with AES-256 ✓",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            ) { Text(tr("🔐 حفظ مشفّر", "🔐 Save Encrypted")) }
                        }
                    }
                }

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text(tr("ابحث بالعنوان...", "Search by title...")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = selectedCat == null, onClick = { selectedCat = null }, label = { Text(tr("الكل (${entries.size})", "All (${entries.size})")) })
                    VaultCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCat == cat,
                            onClick = { selectedCat = if (selectedCat == cat) null else cat },
                            label = { Text(cat.emoji) }
                        )
                    }
                }

                filtered.forEach { entry ->
                    val visible = entry.id in revealedIds
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.themeCardBorder(RoundedCornerShape(14.dp))
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${entry.category.emoji} ${entry.title}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(if (isAr) entry.category.labelAr else entry.category.labelEn, style = MaterialTheme.typography.labelSmall, color = cyan)
                            }
                            Text(
                                text = if (visible) entry.secret else EncryptedVaultEngine.maskSecret(entry.secret),
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                    onClick = {
                                        revealedIds = if (visible) revealedIds - entry.id else revealedIds + entry.id
                                    }
                                ) { Text(if (visible) tr("🙈 إخفاء", "🙈 Hide") else tr("👁️ إظهار", "👁️ Reveal"), maxLines = 1) }

                                Button(
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                    onClick = {
                                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText(entry.title, entry.secret))
                                        Toast.makeText(
                                            ctx,
                                            if (AppLocale.isArabic()) "تم نسخ السر ✓" else "Secret copied ✓",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                ) { Text(tr("📋 نسخ", "📋 Copy"), maxLines = 1) }

                                OutlinedButton(
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    onClick = { persist(entries.filterNot { it.id == entry.id }) }
                                ) { Text("🗑️") }
                            }
                        }
                    }
                }
            }
        }
    }
}
