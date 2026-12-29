package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.StudioTheme

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val isError: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiAssistantSheet(
    messages: List<AiChatMessage>,
    isGenerating: Boolean,
    hasActiveProject: Boolean,
    onSendPrompt: (String) -> Unit,
    onClearChat: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isUrdu = StudioTheme.strings.language.code == "ur"
    var input by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            if (isUrdu) "AI ڈیٹا سائنٹسٹ" else "AI Data Scientist",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            if (isUrdu) "فائل کا تجزیہ اور خودکار درستگی ایپ کے اندر" else "Analyzes & fixes your data directly in the app",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioTheme.colors.success
                        )
                    }
                }
                if (messages.isNotEmpty()) {
                    IconButton(onClick = onClearChat) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear chat")
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            val quickPrompts = if (isUrdu) {
                if (hasActiveProject) listOf(
                    "اس فائل کی تمام غلطیاں خود درست کرو",
                    "خالی سیلز اور ڈپلیکیٹ قطاریں صاف کرو",
                    "اس ڈیٹا کا آسان خلاصہ بنائیں"
                ) else listOf(
                    "کلائنٹ کے لیے فائیور پیغام لکھیں",
                    "ڈیٹا کلیننگ کے بہترین اصول بتائیں",
                    "ایکسل فارمولا مدد"
                )
            } else {
                if (hasActiveProject) listOf(
                    "Fix all errors, typos & missing values",
                    "Remove duplicates and clean column names",
                    "Summarize key insights from this file"
                ) else listOf(
                    "Write a polite Fiverr delivery message",
                    "Give Excel cleaning formula tips",
                    "Explain how to handle outliers"
                )
            }

            if (messages.isEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    quickPrompts.forEach { qp ->
                        AssistChip(
                            onClick = { onSendPrompt(qp) },
                            label = { Text(qp) }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isUrdu) {
                                    if (hasActiveProject) {
                                        "السلام علیکم! آپ مجھے حکم دے کر کھلی ہوئی فائل میں تبدیلیاں کروا سکتے ہیں — مثلاً 'لاہور والے ہجے درست کرو'، 'خالی سیلز بھر دو'، یا 'اس فائل کا خلاصہ بناؤ'۔"
                                    } else {
                                        "السلام علیکم! کوئی بھی پروجیکٹ کھول کر مجھے حکم دیں، میں خود فائل کی غلطیاں پکڑ کر درست کر دوں گا۔"
                                    }
                                } else {
                                    if (hasActiveProject) {
                                        "Give me any command in English or Urdu and I will edit and repair your open dataset directly — e.g. 'fix spelling variants in City', 'fill missing values', or 'summarize key trends'."
                                    } else {
                                        "Open any project to let me inspect, diagnose, and fix your dataset automatically right inside this app."
                                    }
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(messages, key = { it.id }) { msg ->
                        val bg = when {
                            msg.isError -> MaterialTheme.colorScheme.errorContainer
                            msg.isUser -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                        val fg = when {
                            msg.isError -> MaterialTheme.colorScheme.onErrorContainer
                            msg.isUser -> MaterialTheme.colorScheme.onPrimary
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = bg,
                                modifier = Modifier.fillMaxWidth(if (msg.isUser) 0.82f else 0.92f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = msg.text.ifBlank { if (msg.isStreaming) "..." else "" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = fg,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (msg.isStreaming) {
                                        Spacer(Modifier.width(8.dp))
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = {
                        Text(if (isUrdu) "اپنا سوال لکھیں..." else "Ask Gemini AI (EN or اردو)...")
                    },
                    singleLine = false,
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_assistant_input")
                )
                IconButton(
                    onClick = {
                        val trimmed = input.trim()
                        if (trimmed.isNotEmpty() && !isGenerating) {
                            input = ""
                            onSendPrompt(trimmed)
                        }
                    },
                    enabled = input.isNotBlank() && !isGenerating,
                    modifier = Modifier.testTag("ai_assistant_send_button")
                ) {
                    if (isGenerating) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
