package com.example.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.sp
import com.example.model.AiProviderMode
import com.example.model.AppSettings
import com.example.model.ProjectStatus
import com.example.model.StudioProject
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.DeveloperFooter
import com.example.ui.components.EmptyStateView
import com.example.ui.components.HeaderToggleControls
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioHeroCard
import com.example.ui.components.StudioMetricTile
import com.example.ui.components.StudioResponsiveContainer
import com.example.ui.components.StudioWindowSize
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
    val isUrdu = strings.language.code == "ur"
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

    val geminiActive = settings.aiProviderMode != AiProviderMode.NONE

    StudioResponsiveContainer(maxContentWidth = 1280.dp) { windowSize, _ ->
        val isDesktop = windowSize == StudioWindowSize.EXPANDED
        val activeCount = filtered.count { it.status != ProjectStatus.COMPLETED }
        val doneCount = filtered.count { it.status == ProjectStatus.COMPLETED }
        val avgQuality = filtered.mapNotNull { it.qualityScore.takeIf { q -> q > 0 } }
            .takeIf { it.isNotEmpty() }
            ?.average()
            ?.toInt() ?: 0

        if (isDesktop) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Left Desktop Overview & Quick Actions Pane
                Column(
                    modifier = Modifier
                        .weight(0.38f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.appName,
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = strings.tagline,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        HeaderToggleControls(
                            darkMode = settings.darkMode,
                            languageCode = settings.languageCode,
                            onToggleTheme = onToggleTheme,
                            onToggleLanguage = onToggleLanguage
                        )
                    }

                    PrimaryActionButton(
                        text = strings.newProject,
                        onClick = onNewProject,
                        modifier = Modifier.testTag("desktop_new_project_btn")
                    )

                    StudioHeroCard(
                        onClick = onOpenAiAssistant,
                        modifier = Modifier.testTag("home_gemini_hero_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier
                                            .padding(9.dp)
                                            .size(20.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = if (isUrdu) "Gemini AI آن لائن تیار" else "Gemini AI Ready",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (geminiActive) {
                                            if (isUrdu) "مکمل رپورٹ، QA اور صفائی فعال" else "Full reports, QA & auto-fix active"
                                        } else {
                                            if (isUrdu) "آف لائن موڈ فعال" else "Offline local engine mode"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (geminiActive) StudioTheme.colors.successContainer else MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(
                                    1.dp,
                                    (if (geminiActive) StudioTheme.colors.success else MaterialTheme.colorScheme.outline).copy(alpha = 0.35f)
                                )
                            ) {
                                Text(
                                    text = if (geminiActive) (if (isUrdu) "فعال" else "ONLINE") else (if (isUrdu) "آف لائن" else "OFFLINE"),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                                    color = if (geminiActive) StudioTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (isUrdu) {
                                "کسی بھی فائل کا تفصیلی خلاصہ، خودکار غلطیوں کی اصلاح یا ڈیٹا سوال پوچھنے کے لیے کلک کریں۔"
                            } else {
                                "Click to ask questions, generate executive reports, or run autonomous fixes. Built-in Gemini runs online with local ML backup."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 18.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StudioMetricTile(
                            label = if (isUrdu) "فعال" else "Active",
                            value = activeCount.toString(),
                            accent = MaterialTheme.colorScheme.primary,
                            icon = Icons.Outlined.FolderOpen,
                            modifier = Modifier.weight(1f)
                        )
                        StudioMetricTile(
                            label = if (isUrdu) "مکمل" else "Completed",
                            value = doneCount.toString(),
                            accent = StudioTheme.colors.success,
                            icon = Icons.Outlined.CheckCircle,
                            modifier = Modifier.weight(1f)
                        )
                        StudioMetricTile(
                            label = if (isUrdu) "کوالٹی" else "Avg Quality",
                            value = if (avgQuality > 0) "$avgQuality%" else "--",
                            accent = StudioTheme.colors.warning,
                            icon = Icons.Outlined.Insights,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    DeveloperFooter()
                }

                // Right Desktop Search & 2-Column Projects Grid Pane
                Column(
                    modifier = Modifier
                        .weight(0.62f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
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
                                .weight(1f)
                                .testTag("home_search_input")
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = "${filtered.size} ${strings.recentProjects}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    if (filtered.isEmpty()) {
                        StudioCard(contentPadding = PaddingValues(12.dp)) {
                            EmptyStateView(
                                title = strings.emptyHomeTitle,
                                subtitle = strings.emptyHomeSubtitle,
                                actionText = strings.newProject,
                                onAction = onNewProject
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            gridItems(filtered, key = { it.id }) { project ->
                                ProjectCardItem(
                                    project = project,
                                    onClick = { onOpenProject(project) },
                                    onLongClick = { sheetProject = project }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = if (filtered.isNotEmpty()) 104.dp else 28.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
            // Top Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.appName,
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = strings.tagline,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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

            // Unified Gemini AI Online Hero Card
            item {
                StudioHeroCard(
                    onClick = onOpenAiAssistant,
                    modifier = Modifier.testTag("home_gemini_hero_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier
                                        .padding(9.dp)
                                        .size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = if (isUrdu) "Gemini AI آن لائن تیار" else "Gemini AI Ready",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (geminiActive) {
                                        if (isUrdu) "مکمل رپورٹ، QA اور صفائی فعال" else "Full reports, QA & auto-fix active"
                                    } else {
                                        if (isUrdu) "آف لائن موڈ فعال" else "Offline local engine mode"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (geminiActive) StudioTheme.colors.successContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                (if (geminiActive) StudioTheme.colors.success else MaterialTheme.colorScheme.outline).copy(alpha = 0.35f)
                            )
                        ) {
                            Text(
                                text = if (geminiActive) (if (isUrdu) "فعال" else "ONLINE") else (if (isUrdu) "آف لائن" else "OFFLINE"),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                                color = if (geminiActive) StudioTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (isUrdu) {
                            "کسی بھی فائل کا تفصیلی خلاصہ، خودکار غلطیوں کی اصلاح یا ڈیٹا سوال پوچھنے کے لیے ٹیپ کریں۔ انٹرنیٹ نہ ہو تو لوکل ML انجن خودکار چلتا ہے۔"
                        } else {
                            "Tap to ask questions, generate executive reports, or run autonomous fixes. Built-in Gemini runs online with local ML backup."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp
                    )
                }
            }

            // Search bar (consistent across Home & Projects)
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(strings.searchPlaceholder) },
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_search_input")
                )
            }

            if (filtered.isEmpty()) {
                item {
                    // SINGLE New Project button when empty — no duplicate FAB shown!
                    StudioCard(contentPadding = PaddingValues(6.dp)) {
                        EmptyStateView(
                            title = strings.emptyHomeTitle,
                            subtitle = strings.emptyHomeSubtitle,
                            actionText = strings.newProject,
                            onAction = onNewProject
                        )
                    }
                }
            } else {
                // Unified Overview Metric Tiles
                item {
                    val activeCount = filtered.count { it.status != ProjectStatus.COMPLETED }
                    val doneCount = filtered.count { it.status == ProjectStatus.COMPLETED }
                    val avgQuality = filtered.mapNotNull { it.qualityScore.takeIf { q -> q > 0 } }
                        .takeIf { it.isNotEmpty() }
                        ?.average()
                        ?.toInt() ?: 0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StudioMetricTile(
                            label = if (isUrdu) "فعال" else "Active",
                            value = activeCount.toString(),
                            accent = MaterialTheme.colorScheme.primary,
                            icon = Icons.Outlined.FolderOpen,
                            modifier = Modifier.weight(1f)
                        )
                        StudioMetricTile(
                            label = if (isUrdu) "مکمل" else "Completed",
                            value = doneCount.toString(),
                            accent = StudioTheme.colors.success,
                            icon = Icons.Outlined.CheckCircle,
                            modifier = Modifier.weight(1f)
                        )
                        StudioMetricTile(
                            label = if (isUrdu) "کوالٹی" else "Avg Quality",
                            value = if (avgQuality > 0) "$avgQuality%" else "--",
                            accent = StudioTheme.colors.warning,
                            icon = Icons.Outlined.Insights,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.recentProjects,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${filtered.size}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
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
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                DeveloperFooter()
            }
        }

        // Single FAB shown ONLY when projects exist (when empty, EmptyStateView holds the single button)
        if (filtered.isNotEmpty()) {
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
            }
        }
    }

    // Long-press Bottom Sheet
    sheetProject?.let { proj ->
        ModalBottomSheet(onDismissRequest = { sheetProject = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = proj.clientName,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProjectCardItem(
    project: StudioProject,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    footerContent: (@Composable () -> Unit)? = null
) {
    val relTime = remember(project.updatedAt) {
        DateUtils.getRelativeTimeSpanString(
            project.updatedAt,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        ).toString()
    }
    val accent = when (project.status) {
        ProjectStatus.COMPLETED -> StudioTheme.colors.success
        ProjectStatus.IN_PROGRESS -> StudioTheme.colors.warning
        ProjectStatus.ARCHIVED -> MaterialTheme.colorScheme.primary
        ProjectStatus.DRAFT -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    StudioCard(
        modifier = modifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("project_card_${project.id}"),
        borderColor = accent.copy(alpha = 0.22f),
        contentPadding = PaddingValues(15.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = accent.copy(alpha = 0.12f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = project.clientName.ifBlank { "Untitled Project" },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    StatusPill(status = project.status)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = project.originalFileName.ifBlank { "No file uploaded yet" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (project.qualityScore > 0) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    ) {
                        Text(
                            text = "Quality ${project.qualityScore}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                if (project.aiUsedProvider.isNotBlank() && project.aiUsedProvider != "Offline Template") {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = StudioTheme.colors.successContainer.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = "Gemini",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                            color = StudioTheme.colors.success,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = relTime,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (footerContent != null) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            footerContent()
        }
    }
}
