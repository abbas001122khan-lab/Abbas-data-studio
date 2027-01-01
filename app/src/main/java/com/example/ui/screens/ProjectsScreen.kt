package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ProjectStatus
import com.example.model.StudioProject
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioResponsiveContainer
import com.example.ui.components.StudioWindowSize
import com.example.ui.theme.StudioTheme

@Composable
fun ProjectsScreen(
    projects: List<StudioProject>,
    onNewProject: () -> Unit,
    onOpenProject: (StudioProject) -> Unit,
    onDeleteProject: (StudioProject) -> Unit,
    onArchiveProject: (StudioProject, Boolean) -> Unit,
    onDownloadOriginal: (StudioProject) -> Unit,
    onRepeatProject: (StudioProject) -> Unit
) {
    val strings = StudioTheme.strings
    var tabIndex by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var deleteCandidate by remember { mutableStateOf<StudioProject?>(null) }

    val tabs = listOf(strings.tabActive, strings.tabCompleted, strings.tabArchived)

    val filtered = remember(projects, tabIndex, query) {
        val byTab = when (tabIndex) {
            0 -> projects.filter { !it.isArchived && it.status != ProjectStatus.COMPLETED }
            1 -> projects.filter { !it.isArchived && it.status == ProjectStatus.COMPLETED }
            else -> projects.filter { it.isArchived }
        }
        if (query.isBlank()) byTab
        else byTab.filter { it.clientName.contains(query.trim(), ignoreCase = true) }
    }

    StudioResponsiveContainer(maxContentWidth = 1280.dp) { windowSize, _ ->
        val gridCols = when (windowSize) {
            StudioWindowSize.EXPANDED -> 3
            StudioWindowSize.MEDIUM -> 2
            StudioWindowSize.COMPACT -> 1
        }
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = strings.navProjects,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )

            TabRow(selectedTabIndex = tabIndex) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = tabIndex == idx,
                        onClick = { tabIndex = idx },
                        text = { Text(title, maxLines = 1) }
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(strings.searchPlaceholder) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )

            if (filtered.isEmpty()) {
                StudioCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(6.dp)
                ) {
                    EmptyStateView(
                        title = strings.emptyHomeTitle,
                        subtitle = "Switch tabs or start a new client project.",
                        actionText = strings.newProject,
                        onAction = onNewProject
                    )
                }
            } else if (gridCols > 1) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(gridCols),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    gridItems(filtered, key = { it.id }) { proj ->
                        ProjectCardItem(
                            project = proj,
                            onClick = { onOpenProject(proj) },
                            onLongClick = { },
                            footerContent = {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { onDownloadOriginal(proj) }) {
                                        Icon(
                                            Icons.Outlined.Download,
                                            contentDescription = strings.downloadOriginal,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(onClick = { onRepeatProject(proj) }) {
                                        Icon(
                                            Icons.Outlined.Repeat,
                                            contentDescription = strings.repeatProject,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    if (proj.status == ProjectStatus.COMPLETED || proj.isArchived) {
                                        IconButton(onClick = { onArchiveProject(proj, !proj.isArchived) }) {
                                            Icon(
                                                if (proj.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                                contentDescription = strings.archiveBtn,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    IconButton(onClick = { deleteCandidate = proj }) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = strings.deleteBtn,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filtered, key = { it.id }) { proj ->
                        ProjectCardItem(
                            project = proj,
                            onClick = { onOpenProject(proj) },
                            onLongClick = { },
                            footerContent = {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { onDownloadOriginal(proj) }) {
                                        Icon(
                                            Icons.Outlined.Download,
                                            contentDescription = strings.downloadOriginal,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(onClick = { onRepeatProject(proj) }) {
                                        Icon(
                                            Icons.Outlined.Repeat,
                                            contentDescription = strings.repeatProject,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    if (proj.status == ProjectStatus.COMPLETED || proj.isArchived) {
                                        IconButton(onClick = { onArchiveProject(proj, !proj.isArchived) }) {
                                            Icon(
                                                if (proj.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                                contentDescription = strings.archiveBtn,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    IconButton(onClick = { deleteCandidate = proj }) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = strings.deleteBtn,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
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
