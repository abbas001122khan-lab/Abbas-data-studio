package com.example.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.model.AppSettings
import com.example.model.ProjectStatus
import com.example.model.StudioProject
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.DeveloperFooter
import com.example.ui.components.EmptyStateView
import com.example.ui.components.HeaderToggleControls
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioCard
import com.example.ui.theme.StudioTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    settings: AppSettings,
    projects: List<StudioProject>,
    onToggleTheme: () -> Unit,
    onToggleLanguage: () -> Unit,
    onNewProject: () -> Unit,
    onOpenProject: (StudioProject) -> Unit,
    onDeleteProject: (StudioProject) -> Unit,
    onArchiveProject: (StudioProject, Boolean) -> Unit,
    onDownloadOriginal: (StudioProject) -> Unit,
    onRepeatProject: (StudioProject) -> Unit,
    onStartRevision: (StudioProject) -> Unit,
    onOpenAiAssistant: () -> Unit
) {
    val strings = StudioTheme.strings
    var searchQuery by remember { mutableStateOf("") }
    var sheetProject by remember { mutableStateOf<StudioProject?>(null) }
    var deleteCandidate by remember { mutableStateOf<StudioProject?>(null) }

    val filtered = remember(projects, searchQuery) {
        val visible = projects.filter { !it.isArchived }
        if (searchQuery.isBlank()) visible
        else visible.filter {
            it.clientName.contains(searchQuery.trim(), ignoreCase = true) ||
                it.fiverrOrderNo.contains(searchQuery.trim(), ignoreCase = true) ||
                it.originalFileName.contains(searchQuery.trim(), ignoreCase = true)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.appName,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = strings.tagline,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenAiAssistant,
                            modifier = Modifier.testTag("home_ai_assistant_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = if (strings.language.code == "ur") "AI اسسٹنٹ کھولیں" else "Open AI Assistant",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        HeaderToggleControls(
                            darkMode = settings.darkMode,
                            languageCode = settings.languageCode,
                            onToggleTheme = onToggleTheme,
                            onToggleLanguage = onToggleLanguage
                        )
                    }
                }
            }

            // Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(strings.searchPlaceholder) },
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_search_input")
                )
            }

            if (filtered.isEmpty()) {
                item {
                    EmptyStateView(
                        title = strings.emptyHomeTitle,
                        subtitle = strings.emptyHomeSubtitle,
                        actionText = "+ ${strings.newProject}",
                        onAction = onNewProject,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            } else {
                // Compact overview row
                item {
                    val activeCount = filtered.count { it.status != ProjectStatus.COMPLETED }
                    val doneCount = filtered.count { it.status == ProjectStatus.COMPLETED }
                    val totalUsd = filtered.sumOf { it.amountUsd }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MiniStatBox("Active", activeCount.toString(), Modifier.weight(1f))
                        MiniStatBox("Done", doneCount.toString(), Modifier.weight(1f))
                        MiniStatBox("Value", "$${String.format("%.0f", totalUsd)}", Modifier.weight(1f))
                    }
                }

                item {
                    Text(
                        text = strings.recentProjects,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                items(filtered, key = { it.id }) { project ->
                    ProjectCardItem(
                        project = project,
                        onClick = { onOpenProject(project) },
                        onLongClick = { sheetProject = project }
                    )
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                DeveloperFooter()
            }
        }

        // Primary FAB "+ New Project"
        ExtendedFloatingActionButton(
            onClick = onNewProject,
            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
            text = {
                Text(
                    strings.newProject,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
                .height(54.dp)
                .testTag("new_project_fab")
        )
    }

    // Long-press Bottom Sheet
    sheetProject?.let { proj ->
        ModalBottomSheet(onDismissRequest = { sheetProject = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = proj.clientName,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                ListItem(
                    headlineContent = { Text(strings.downloadOriginal) },
                    leadingContent = { Icon(Icons.Outlined.Download, contentDescription = null) },
                    modifier = Modifier.combinedClickable(onClick = {
                        sheetProject = null
                        onDownloadOriginal(proj)
                    })
                )
                ListItem(
                    headlineContent = { Text(strings.repeatProject) },
                    leadingContent = { Icon(Icons.Outlined.Repeat, contentDescription = null) },
                    modifier = Modifier.combinedClickable(onClick = {
                        sheetProject = null
                        onRepeatProject(proj)
                    })
                )
                ListItem(
                    headlineContent = { Text(strings.startRevision) },
                    leadingContent = { Icon(Icons.Outlined.EditNote, contentDescription = null) },
                    modifier = Modifier.combinedClickable(onClick = {
                        sheetProject = null
                        onStartRevision(proj)
                    })
                )
                if (proj.status == ProjectStatus.COMPLETED || proj.isArchived) {
                    ListItem(
                        headlineContent = { Text(if (proj.isArchived) strings.unarchiveBtn else strings.archiveBtn) },
                        leadingContent = {
                            Icon(
                                if (proj.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                contentDescription = null
                            )
                        },
                        modifier = Modifier.combinedClickable(onClick = {
                            sheetProject = null
                            onArchiveProject(proj, !proj.isArchived)
                        })
                    )
                }
                ListItem(
                    headlineContent = {
                        Text(strings.deleteBtn, color = MaterialTheme.colorScheme.error)
                    },
                    leadingContent = {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                    },
                    modifier = Modifier.combinedClickable(onClick = {
                        sheetProject = null
                        deleteCandidate = proj
                    })
                )
            }
        }
    }

    deleteCandidate?.let { proj ->
        DeleteConfirmDialog(
            clientName = proj.clientName,
            onConfirm = {
                deleteCandidate = null
                onDeleteProject(proj)
            },
            onDismiss = { deleteCandidate = null }
        )
    }
}

@Composable
private fun MiniStatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProjectCardItem(
    project: StudioProject,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val relTime = remember(project.updatedAt) {
        DateUtils.getRelativeTimeSpanString(
            project.updatedAt,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }

    StudioCard(
        modifier = modifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("project_card_${project.id}"),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = project.clientName.ifBlank { "Untitled Client" },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            StatusPill(status = project.status)
        }
        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (project.fiverrOrderNo.isNotBlank()) {
                Text(
                    text = "Fiverr #${project.fiverrOrderNo}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = "$${String.format("%.0f", project.amountUsd)}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = StudioTheme.colors.success
            )
            if (project.qualityScore > 0) {
                Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = "Q:${project.qualityScore}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                Icons.Outlined.Description,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = project.originalFileName.ifBlank { "No file uploaded yet" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = relTime,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
