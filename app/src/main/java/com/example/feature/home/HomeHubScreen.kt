package com.example.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.SharedWorkspaceProject
import com.example.core.StudioMath
import com.example.core.StudioModule
import com.example.ui.theme.StudioTheme
import com.example.ui.workspace.WorkspaceUiState

/**
 * Clean, simple Home Screen.
 * Shows only: brand header, big "New Project" button, and saved Projects list.
 * Tapping "New Project" or any project opens the Project Workspace Hub with all 12 modules.
 */
@Composable
fun HomeHubScreen(
    state: WorkspaceUiState,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onCreateProject: (name: String, client: String) -> Unit,
    onSelectProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onOpenModule: (StudioModule) -> Unit = {}
) {
    val isUrdu = state.settings.languageCode == "ur"
    var showNewProjectDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Simple Branded Hero Header
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = if (StudioTheme.colors.isDark) {
                                    listOf(Color(0xFF1E1B4B), Color(0xFF312E81))
                                } else {
                                    listOf(Color(0xFF312E81), Color(0xFF4F46E5))
                                }
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isUrdu) "عباسی ڈیٹا اسٹوڈیو" else "Abbasi Data Studio",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White
                                )
                                Text(
                                    text = if (isUrdu) {
                                        "نیا پراجیکٹ شروع کریں اور آسانی سے مکمل رزلٹ تیار کریں"
                                    } else {
                                        "Start a project to upload, clean, analyze & export results"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.88f)
                                )
                            }
                            Row {
                                IconButton(
                                    onClick = onToggleLanguage,
                                    modifier = Modifier.testTag("home_lang_toggle")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Translate,
                                        contentDescription = "Switch Language",
                                        tint = Color.White
                                    )
                                }
                                IconButton(
                                    onClick = onToggleTheme,
                                    modifier = Modifier.testTag("home_theme_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (state.settings.darkMode) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                        contentDescription = "Toggle Theme",
                                        tint = Color.White
                                    )
                                }
                            }
                        }

                        // Primary CTA: New Project
                        Button(
                            onClick = { showNewProjectDialog = true },
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF312E81)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("home_new_project_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isUrdu) "نیا پراجیکٹ بنائیں (New Project)" else "New Project",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }

        // Quick 3-Step Flow Hint
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SimpleFlowStep("1", if (isUrdu) "فائل اپلوڈ" else "Upload")
                    Text("→", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SimpleFlowStep("2", if (isUrdu) "کام / ڈیش بورڈ" else "Analyze")
                    Text("→", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SimpleFlowStep("3", if (isUrdu) "رزلٹ ایکسپورٹ" else "Results")
                }
            }
        }

        // Saved Projects List
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isUrdu) "محفوظ پراجیکٹس (${state.projects.size})" else "Your Projects (${state.projects.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = if (isUrdu) "کھولنے کے لیے ٹیپ کریں" else "Tap to open",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(state.projects, key = { it.id }) { proj ->
            SavedProjectCard(
                project = proj,
                isUrdu = isUrdu,
                canDelete = state.projects.size > 1,
                onOpen = { onSelectProject(proj.id) },
                onDelete = { onDeleteProject(proj.id) }
            )
        }
    }

    if (showNewProjectDialog) {
        var projName by remember { mutableStateOf("") }
        var clientName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewProjectDialog = false },
            title = { Text(if (isUrdu) "نیا پراجیکٹ بنائیں" else "Create New Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = projName,
                        onValueChange = { projName = it },
                        label = { Text(if (isUrdu) "پراجیکٹ کا نام" else "Project Name") },
                        placeholder = { Text("e.g. Q1 Sales Audit") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_project_name_input")
                    )
                    OutlinedTextField(
                        value = clientName,
                        onValueChange = { clientName = it },
                        label = { Text(if (isUrdu) "کلائنٹ کا نام (اختیاری)" else "Client Name (optional)") },
                        placeholder = { Text("e.g. Al-Noor Traders") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateProject(projName, clientName)
                        showNewProjectDialog = false
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("confirm_new_project_button")
                ) {
                    Text(if (isUrdu) "شروع کریں" else "Create & Open")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showNewProjectDialog = false },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(if (isUrdu) "منسوخ" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun SimpleFlowStep(num: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = num,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(text = label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun SavedProjectCard(
    project: SharedWorkspaceProject,
    isUrdu: Boolean,
    canDelete: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val stats = remember(project.workingFrame) {
        if (project.workingFrame.columns.isNotEmpty()) StudioMath.computeDatasetStats(project.workingFrame) else null
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("project_card_${project.id}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (stats != null) {
                        "${stats.rowCount} rows · ${stats.colCount} cols" +
                            (if (project.clientName.isNotBlank()) " · ${project.clientName}" else "")
                    } else {
                        (if (project.clientName.isNotBlank()) "${project.clientName} · " else "") +
                            (if (isUrdu) "ڈیٹا ابھی اپلوڈ نہیں ہوا" else "No data uploaded yet")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (project.originalFile != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = null,
                                tint = StudioTheme.colors.success,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                if (isUrdu) "اصل محفوظ" else "Original Safe",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTheme.colors.success
                            )
                        }
                    }
                    if (project.resultsVault.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Icon(
                                Icons.Outlined.Inventory2,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                if (isUrdu) "${project.resultsVault.size} رزلٹ" else "${project.resultsVault.size} Result(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            if (canDelete) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete project")
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Open project",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
