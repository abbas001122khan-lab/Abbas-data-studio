package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.rememberIsInternetOnline
import com.example.model.StudioProject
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
    activeProject: StudioProject? = null,
    projects: List<StudioProject> = emptyList(),
    onSelectProject: (StudioProject) -> Unit = {},
    onRenameFile: (String, String) -> Unit = { _, _ -> },
    onSendPrompt: (String) -> Unit,
    onClearChat: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isUrdu = StudioTheme.strings.language.code == "ur"
    val isOnline by rememberIsInternetOnline()
    var input by remember { mutableStateOf("") }
    var showFileEditor by remember { mutableStateOf(false) }
    var fileNameDraft by remember(activeProject?.id, activeProject?.originalFileName) {
        mutableStateOf(activeProject?.originalFileName.orEmpty())
    }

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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(7.dp)
                                .size(19.dp)
                        )
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                if (isUrdu) "Gemini AI اسسٹنٹ" else "Gemini AI Assistant",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isOnline) StudioTheme.colors.successContainer else androidx.compose.ui.graphics.Color(0xFFFEF3C7),
                                border = BorderStroke(
                                    1.dp,
                                    if (isOnline) StudioTheme.colors.success.copy(alpha = 0.35f) else androidx.compose.ui.graphics.Color(0xFFF59E0B).copy(alpha = 0.45f)
                                ),
                                modifier = Modifier.testTag("assistant_network_status_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        if (isOnline) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                                        contentDescription = null,
                                        tint = if (isOnline) StudioTheme.colors.success else androidx.compose.ui.graphics.Color(0xFFB45309),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        if (isOnline) {
                                            if (isUrdu) "آن لائن" else "Online"
                                        } else {
                                            if (isUrdu) "آف لائن" else "Offline"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isOnline) StudioTheme.colors.success else androidx.compose.ui.graphics.Color(0xFF92400E)
                                    )
                                }
                            }
                        }
                        Text(
                            if (isOnline) {
                                if (isUrdu) "انٹرنیٹ فعال: آن لائن تجزیہ اور مکمل رپورٹ تیار" else "Internet ready - live analysis & edits enabled"
                            } else {
                                if (isUrdu) "آف لائن موڈ: لوکل ڈیٹا اور ML ٹولز فعال ہیں" else "No internet - running local offline data & ML tools"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOnline) StudioTheme.colors.success else androidx.compose.ui.graphics.Color(0xFFB45309)
                        )
                    }
                }
                if (messages.isNotEmpty()) {
                    IconButton(onClick = onClearChat) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear chat")
                    }
                }
            }

            // Optional Target File Bar: shows exact file name + expandable picker/rename editor
            if (activeProject != null || projects.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = activeProject?.originalFileName?.ifBlank { activeProject.clientName }
                                        ?: (if (isUrdu) "فائل منتخب کریں" else "Select a file (optional)"),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = { showFileEditor = !showFileEditor },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.testTag("ai_file_context_toggle")
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    if (showFileEditor) {
                                        if (isUrdu) "بند کریں" else "Done"
                                    } else {
                                        if (isUrdu) "بدلیں / نام" else "Pick / Edit"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }

                        AnimatedVisibility(visible = showFileEditor) {
                            Column(
                                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (projects.isNotEmpty()) {
                                    Text(
                                        if (isUrdu) "فائل منتخب کریں:" else "Choose target file:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        projects.take(10).forEach { proj ->
                                            val label = proj.originalFileName.ifBlank { proj.clientName }
                                            FilterChip(
                                                selected = activeProject?.id == proj.id,
                                                onClick = { onSelectProject(proj) },
                                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                            )
                                        }
                                    }
                                }
                                if (activeProject != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = fileNameDraft,
                                            onValueChange = { fileNameDraft = it },
                                            label = { Text(if (isUrdu) "فائل کا نام (اختیاری تبدیلی)" else "File name (optional rename)") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("ai_file_name_input")
                                        )
                                        IconButton(
                                            onClick = {
                                                val trimmed = fileNameDraft.trim()
                                                if (trimmed.isNotEmpty()) {
                                                    onRenameFile(activeProject.id, trimmed)
                                                    showFileEditor = false
                                                }
                                            },
                                            enabled = fileNameDraft.isNotBlank(),
                                            modifier = Modifier.testTag("ai_file_name_save")
                                        ) {
                                            Icon(
                                                Icons.Outlined.Check,
                                                contentDescription = if (isUrdu) "نام محفوظ کریں" else "Save file name",
                                                tint = StudioTheme.colors.success
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            val quickPrompts = if (isUrdu) {
                if (hasActiveProject) listOf(
                    "اس فائل کی تمام غلطیاں خود درست کرو",
                    "خالی سیلز اور ڈپلیکیٹ قطاریں صاف کرو",
                    "اس ڈیٹا کا تفصیلی خلاصہ بنائیں"
                ) else listOf(
                    "کلائنٹ کے لیے ڈلیوری پیغام لکھیں",
                    "ڈیٹا کلیننگ کے بہترین اصول بتائیں",
                    "ایکسل فارمولا مدد"
                )
            } else {
                if (hasActiveProject) listOf(
                    "Fix all errors, typos & missing values",
                    "Remove duplicates and clean column names",
                    "Write a full summary report for this file"
                ) else listOf(
                    "Write a polite client delivery message",
                    "Give Excel cleaning formula tips",
                    "Explain how to handle outliers"
                )
            }

            if (messages.isEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(vertical = 6.dp)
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
                    .height(265.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isUrdu) {
                                    if (hasActiveProject) {
                                        "السلام علیکم! اوپر فائل کا نام دیکھ کر یا بدل کر اپنا حکم لکھیں — مثلاً 'خالی سیلز بھر دو'، 'شہر کے ہجے درست کرو'، یا 'مکمل رپورٹ لکھو'۔"
                                    } else {
                                        "السلام علیکم! آپ کوئی بھی سوال پوچھ سکتے ہیں یا اوپر 'Pick / Edit' سے کسی فائل کو منتخب کر کے Gemini سے اس پر کام کروا سکتے ہیں۔"
                                    }
                                } else {
                                    if (hasActiveProject) {
                                        "Ask Gemini anything or give a direct edit command for this file — e.g. 'fix spelling variants in City', 'fill missing values', or 'summarize key trends'."
                                    } else {
                                        "Ask any question freely, or tap 'Pick / Edit' above whenever you want Gemini to work on a specific uploaded file."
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
                        Text(if (isUrdu) "اپنا حکم یا سوال لکھیں..." else "Ask Gemini or give instructions...")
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
