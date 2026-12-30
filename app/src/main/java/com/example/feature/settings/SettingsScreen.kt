package com.example.feature.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.AppSettings
import com.example.ui.theme.StudioTheme

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onUpdateFontScale: (Float) -> Unit,
    onUpdateProfileName: (String) -> Unit,
    onSaveApiKeys: (gemini: String, openai: String, deepseek: String, claude: String) -> Unit
) {
    val isUrdu = settings.languageCode == "ur"
    val context = LocalContext.current
    val isOnline = remember { checkOnline(context) }

    var brandName by remember(settings.myName) { mutableStateOf(settings.myName) }
    var geminiKey by remember(settings.geminiKey) { mutableStateOf(settings.geminiKey) }
    var openaiKey by remember(settings.openaiKey) { mutableStateOf(settings.openaiKey) }
    var deepseekKey by remember(settings.deepseekKey) { mutableStateOf(settings.deepseekKey) }
    var claudeKey by remember(settings.claudeKey) { mutableStateOf(settings.claudeKey) }
    var showKeys by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = if (isUrdu) "سیٹنگز" else "Settings",
                style = MaterialTheme.typography.headlineSmall
            )
        }

        // Online / Offline Status Banner
        item {
            Surface(
                color = if (isOnline) StudioTheme.colors.successContainer else StudioTheme.colors.warningContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (isOnline) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = if (isOnline) StudioTheme.colors.success else StudioTheme.colors.warning
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isOnline) {
                                if (isUrdu) "آن لائن — انٹرنیٹ دستیاب ہے" else "Online — Internet Connected"
                            } else {
                                if (isUrdu) "آف لائن موڈ — بنیادی فیچرز دستیاب ہیں" else "Offline Mode — Core Features Active"
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (isUrdu) {
                                "ڈیٹا کلیننگ، تجزیہ، ڈیش بورڈ اور تمام ایکسپورٹس بغیر انٹرنیٹ کام کرتے ہیں۔"
                            } else {
                                "Cleaning, analysis, dashboards, templates, scripts & exports work 100% offline."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        // Appearance & Language
        item {
            SettingsCard(if (isUrdu) "ظاہری شکل اور زبان" else "Appearance & Language") {
                Row(
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (isUrdu) "ڈارک موڈ" else "Dark Mode", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.darkMode,
                        onCheckedChange = { onToggleTheme() },
                        modifier = Modifier.testTag("settings_dark_mode_switch")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (isUrdu) "زبان (اردو / English)" else "Language (English / اردو)", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(
                        onClick = onToggleLanguage,
                        modifier = Modifier.height(48.dp).testTag("settings_lang_btn")
                    ) {
                        Text(if (isUrdu) "Switch to English" else "اردو میں بدلیں")
                    }
                }
                Text(
                    if (isUrdu) "ٹیکسٹ سائز: ${"%.2f".format(settings.fontScale)}x" else "Text Size: ${"%.2f".format(settings.fontScale)}x",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = settings.fontScale,
                    onValueChange = onUpdateFontScale,
                    valueRange = 0.85f..1.35f,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Brand / Analyst Profile
        item {
            SettingsCard(if (isUrdu) "آپ کا برانڈ / نام" else "Analyst / Studio Profile") {
                OutlinedTextField(
                    value = brandName,
                    onValueChange = { brandName = it },
                    label = { Text(if (isUrdu) "رپورٹ پر دکھنے والا نام" else "Name shown on reports") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("settings_brand_name_input")
                )
                Button(
                    onClick = { onUpdateProfileName(brandName.trim()) },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_save_brand_btn")
                ) {
                    Text(if (isUrdu) "نام محفوظ کریں" else "Save Profile Name")
                }
            }
        }

        // Optional Custom API Keys (Stored locally on device only)
        item {
            SettingsCard(if (isUrdu) "اختیاری API Keys (پروفیشنل استعمال)" else "Optional Custom API Keys (Pro / Future Use)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Outlined.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isUrdu) {
                            "بلٹ ان ماڈیول 9 (تصویر/PDF سے ایکسل) Firebase AI Logic استعمال کرتا ہے اور اسے کسی API Key کی ضرورت نہیں۔ نیچے دی گئی Keys صرف مستقبل کے پروفیشنل کام کے لیے آپ کے فون پر مقامی طور پر محفوظ ہوں گی۔"
                        } else {
                            "Built-in Module 9 (Image/PDF to Excel) uses Firebase AI Logic and needs NO API key. Keys entered below are optional, masked, and saved strictly locally on your device for custom/pro workflows."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            if (showKeys) "Showing keys" else "Keys hidden",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    IconButton(onClick = { showKeys = !showKeys }, modifier = Modifier.testTag("settings_toggle_keys_visibility")) {
                        Icon(
                            imageVector = if (showKeys) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = "Show or hide API keys"
                        )
                    }
                }

                val transform = if (showKeys) VisualTransformation.None else PasswordVisualTransformation()
                OutlinedTextField(
                    value = geminiKey,
                    onValueChange = { geminiKey = it },
                    label = { Text("Gemini API Key (optional)") },
                    singleLine = true,
                    visualTransformation = transform,
                    modifier = Modifier.fillMaxWidth().testTag("settings_gemini_key_input")
                )
                OutlinedTextField(
                    value = openaiKey,
                    onValueChange = { openaiKey = it },
                    label = { Text("OpenAI API Key (optional)") },
                    singleLine = true,
                    visualTransformation = transform,
                    modifier = Modifier.fillMaxWidth().testTag("settings_openai_key_input")
                )
                OutlinedTextField(
                    value = deepseekKey,
                    onValueChange = { deepseekKey = it },
                    label = { Text("DeepSeek API Key (optional)") },
                    singleLine = true,
                    visualTransformation = transform,
                    modifier = Modifier.fillMaxWidth().testTag("settings_deepseek_key_input")
                )
                OutlinedTextField(
                    value = claudeKey,
                    onValueChange = { claudeKey = it },
                    label = { Text("Claude API Key (optional)") },
                    singleLine = true,
                    visualTransformation = transform,
                    modifier = Modifier.fillMaxWidth().testTag("settings_claude_key_input")
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onSaveApiKeys(geminiKey.trim(), openaiKey.trim(), deepseekKey.trim(), claudeKey.trim())
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("settings_save_keys_btn")
                    ) {
                        Text(if (isUrdu) "Keys محفوظ کریں" else "Save Keys")
                    }
                    OutlinedButton(
                        onClick = {
                            geminiKey = ""
                            openaiKey = ""
                            deepseekKey = ""
                            claudeKey = ""
                            onSaveApiKeys("", "", "", "")
                        },
                        modifier = Modifier.height(48.dp).testTag("settings_clear_keys_btn")
                    ) {
                        Text(if (isUrdu) "صاف کریں" else "Clear")
                    }
                }
            }
        }

        // App Safety & Scope Summary
        item {
            SettingsCard(if (isUrdu) "ایپ کی معلومات" else "About Abbasi Data Studio") {
                Text(
                    "Offline-first client data workspace · 12 Modules including Results Vault.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "• Original imported files are stored read-only and never modified.\n• All calculations are deterministic Kotlin code (no AI guessing).\n• No insurance-claim ML models or .pbix binary editing.",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

private fun checkOnline(context: Context): Boolean {
    return runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)
}
