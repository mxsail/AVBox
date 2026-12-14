@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.github.tvbox.osc.ui.page

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.tvbox.osc.R
import com.github.tvbox.osc.local.LocalMediaAccess
import com.github.tvbox.osc.local.LocalVideoFolder
import com.github.tvbox.osc.local.LocalVideoItem
import com.github.tvbox.osc.local.LocalVideoPermission
import com.github.tvbox.osc.local.LocalVideoSorter
import com.github.tvbox.osc.ui.components.AppTopBarScaffold
import com.github.tvbox.osc.ui.components.TopBarActionBox
import com.github.tvbox.osc.ui.components.glassTopBarSurface
import com.github.tvbox.osc.ui.components.pressScale
import com.github.tvbox.osc.ui.theme.LiquidGlassState
import com.github.tvbox.osc.ui.theme.cardContainer

@Composable
fun LocalVideoPage(
    onBack: () -> Unit,
    vm: LocalVideoViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    val access by vm.access.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val visibleVideos by vm.visibleVideos.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val selectedBucketId by vm.selectedBucketId.collectAsStateWithLifecycle()
    val editMode by vm.editMode.collectAsStateWithLifecycle()
    val selectedIds by vm.selectedIds.collectAsStateWithLifecycle()
    val pendingDeleteTargets by vm.pendingDeleteTargets.collectAsStateWithLifecycle()

    var searchExpanded by remember { mutableStateOf(false) }

    val inVideoList = searchQuery.isNotBlank() || selectedBucketId != null

    val readPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        vm.refreshAccessAndScan()
    }

    val writePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        vm.onWritePermissionResult(granted)
    }

    val deleteIntentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        vm.onSystemDeleteResult(result.resultCode == Activity.RESULT_OK)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshAccessAndScan()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(visibleVideos) {
        vm.pruneSelection(visibleVideos.map { it.id }.toSet())
    }

    LaunchedEffect(vm) {
        vm.deleteIntentSender.collect { sender ->
            deleteIntentLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }
    }

    LaunchedEffect(vm) {
        vm.writePermissionNeeded.collect {
            writePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    LaunchedEffect(vm) {
        vm.toastRes.collect { resId ->
            Toast.makeText(context, context.getString(resId), Toast.LENGTH_SHORT).show()
        }
    }

    BackHandler(enabled = editMode || selectedBucketId != null || searchExpanded) {
        when {
            editMode -> vm.exitEdit()
            searchExpanded -> {
                searchExpanded = false
                vm.setSearchQuery("")
            }
            selectedBucketId != null -> vm.closeFolder()
        }
    }

    val currentFolder = remember(folders, selectedBucketId) {
        folders.firstOrNull { it.bucketId == selectedBucketId }
    }

    if (pendingDeleteTargets.isNotEmpty()) {
        val message = if (pendingDeleteTargets.size == 1) {
            stringResource(R.string.local_video_delete_confirm, pendingDeleteTargets[0].displayName)
        } else {
            stringResource(R.string.local_video_delete_selected_confirm, pendingDeleteTargets.size)
        }
        AlertDialog(
            onDismissRequest = { vm.cancelDelete() },
            title = { Text(stringResource(R.string.local_video_delete_title)) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { vm.confirmDelete() }) {
                    Text(
                        text = stringResource(R.string.local_video_delete_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.cancelDelete() }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            focusRequester.requestFocus()
        }
    }

    val glassEnabled = LiquidGlassState.config.navbarEnabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    AppTopBarScaffold(
        collapseEnabled = !searchExpanded && !editMode,
        navigationIcon = {
            TopBarActionBox(
                iconRes = R.drawable.ic_arrow_left,
                contentDescription = stringResource(R.string.common_back),
                onClick = {
                    when {
                        editMode -> vm.exitEdit()
                        searchExpanded -> {
                            searchExpanded = false
                            vm.setSearchQuery("")
                        }
                        selectedBucketId != null -> vm.closeFolder()
                        else -> onBack()
                    }
                },
            )
        },
        titleContent = {
            AnimatedContent(
                targetState = searchExpanded,
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = {
                    if (targetState) {
                        (expandHorizontally(
                            expandFrom = Alignment.End,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                        ) + fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMedium)))
                            .togetherWith(fadeOut(animationSpec = spring(stiffness = Spring.StiffnessHigh)))
                    } else {
                        fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMedium))
                            .togetherWith(
                                shrinkHorizontally(
                                    shrinkTowards = Alignment.End,
                                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                ) + fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)),
                            )
                    }
                },
                label = "localTopSearch",
            ) { expanded ->
                if (expanded) {
                    val pillModifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .padding(end = 4.dp)
                        .let { base ->
                            if (glassEnabled) {
                                base.glassTopBarSurface(CircleShape, MaterialTheme.colorScheme.surfaceContainerHigh)
                            } else {
                                base
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            }
                        }
                    Box(
                        modifier = pillModifier,
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.local_video_search_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = vm::setSearchQuery,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester),
                                )
                            }
                            IconButton(
                                onClick = {
                                    searchExpanded = false
                                    vm.setSearchQuery("")
                                },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = currentFolder?.name ?: stringResource(R.string.local_video_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        actions = {
            if (!searchExpanded) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (inVideoList && visibleVideos.isNotEmpty()) {
                        AnimatedContent(
                            targetState = editMode,
                            transitionSpec = {
                                (fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                                    scaleIn(
                                        initialScale = 0.8f,
                                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                    ))
                                    .togetherWith(fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)))
                            },
                            label = "localTopEditAction",
                        ) { managing ->
                            ManageActionIcon(
                                iconRes = if (managing) R.drawable.ic_check else R.drawable.ic_edit,
                                contentDescription = stringResource(
                                    if (managing) R.string.common_done else R.string.common_edit,
                                ),
                                onClick = { if (managing) vm.exitEdit() else vm.enterEdit() },
                            )
                        }
                    }
                    TopBarSearchButton(
                        glassEnabled = glassEnabled,
                        contentDescription = stringResource(R.string.local_video_search_hint),
                        onClick = {
                            vm.exitEdit()
                            searchExpanded = true
                        },
                    )
                }
            }
        },
    ) { topPad, bottomPad ->
        val pullState = rememberPullToRefreshState()
        Box(modifier = Modifier.fillMaxSize()) {
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = vm::pullRefresh,
                state = pullState,
                modifier = Modifier.fillMaxSize(),
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = refreshing,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = topPad),
                    )
                },
            ) {
                when {
                    access == LocalMediaAccess.DENIED -> {
                        PermissionDeniedState(
                            modifier = Modifier.padding(top = topPad, bottom = bottomPad),
                            onGrantClick = {
                                readPermissionLauncher.launch(LocalVideoPermission.readPermissions())
                            },
                        )
                    }
                    loading && folders.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = topPad, bottom = bottomPad),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingIndicator(Modifier.size(56.dp))
                        }
                    }
                    inVideoList -> {
                        if (visibleVideos.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = topPad, bottom = bottomPad),
                            ) {
                                if (access == LocalMediaAccess.PARTIAL) {
                                    PartialAccessBanner(
                                        onManageAccess = {
                                            readPermissionLauncher.launch(LocalVideoPermission.readPermissions())
                                        },
                                        onOpenSettings = {
                                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                            }
                                            context.startActivity(intent)
                                        },
                                    )
                                }
                                EmptyLocalVideosState(modifier = Modifier.weight(1f))
                            }
                        } else {
                            val folderLabel = currentFolder?.name ?: stringResource(R.string.local_video_title)
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = topPad + 12.dp,
                                    bottom = bottomPad + if (editMode) 96.dp else 16.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (access == LocalMediaAccess.PARTIAL) {
                                    item(key = "partialBanner") {
                                        PartialAccessBanner(
                                            onManageAccess = {
                                                readPermissionLauncher.launch(LocalVideoPermission.readPermissions())
                                            },
                                            onOpenSettings = {
                                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                    data = Uri.fromParts("package", context.packageName, null)
                                                }
                                                context.startActivity(intent)
                                            },
                                        )
                                    }
                                }
                                itemsIndexed(visibleVideos, key = { _, item -> item.id }) { index, item ->
                                    val selected = item.id in selectedIds
                                    LocalVideoRow(
                                        item = item,
                                        editMode = editMode,
                                        selected = selected,
                                        loadThumb = vm::loadThumbnail,
                                        onClick = {
                                            if (editMode) {
                                                vm.toggleSelected(item.id)
                                            } else {
                                                val names = ArrayList(visibleVideos.map { it.displayName })
                                                val uris = ArrayList(visibleVideos.map { it.contentUri })
                                                context.jumpToLocalDetail(
                                                    videoUri = item.contentUri,
                                                    title = item.displayName,
                                                    episodeNames = names,
                                                    episodeUris = uris,
                                                    playIndex = index,
                                                    folderName = folderLabel,
                                                    persistHistory = true,
                                                )
                                            }
                                        },
                                        onLongClick = {
                                            if (editMode) {
                                                vm.toggleSelected(item.id)
                                            } else {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                vm.enterEditWithSelection(item.id)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    folders.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = topPad, bottom = bottomPad),
                        ) {
                            if (access == LocalMediaAccess.PARTIAL) {
                                PartialAccessBanner(
                                    onManageAccess = {
                                        readPermissionLauncher.launch(LocalVideoPermission.readPermissions())
                                    },
                                    onOpenSettings = {
                                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.fromParts("package", context.packageName, null)
                                        }
                                        context.startActivity(intent)
                                    },
                                )
                            }
                            EmptyLocalVideosState(modifier = Modifier.weight(1f))
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = topPad + 12.dp,
                                bottom = bottomPad + 16.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (access == LocalMediaAccess.PARTIAL) {
                                item(key = "partialBanner") {
                                    PartialAccessBanner(
                                        onManageAccess = {
                                            readPermissionLauncher.launch(LocalVideoPermission.readPermissions())
                                        },
                                        onOpenSettings = {
                                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                            }
                                            context.startActivity(intent)
                                        },
                                    )
                                }
                            }
                            items(folders, key = { it.bucketId }) { folder ->
                                LocalFolderRow(
                                    folder = folder,
                                    onClick = { vm.openFolder(folder.bucketId) },
                                )
                            }
                        }
                    }
                }
            }

            val totalCount = visibleVideos.size
            val selectedCount = selectedIds.size
            val isAllSelected = totalCount > 0 && selectedCount == totalCount
            AnimatedVisibility(
                visible = editMode && inVideoList && totalCount > 0,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) + fadeIn() + scaleIn(initialScale = 0.85f),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                ) + fadeOut() + scaleOut(targetScale = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp, start = 16.dp, end = 16.dp),
            ) {
                FloatingSelectionToolbar(
                    isAllSelected = isAllSelected,
                    selectedCount = selectedCount,
                    onToggleSelectAll = {
                        if (isAllSelected) vm.clearSelection()
                        else vm.selectAll(visibleVideos.map { it.id }.toSet())
                    },
                    onDeleteSelected = vm::requestDeleteSelected,
                )
            }
        }
    }
}

@Composable
private fun TopBarSearchButton(
    glassEnabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    if (!glassEnabled) {
        val interactionSource = remember { MutableInteractionSource() }
        IconButton(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = Modifier
                .size(40.dp)
                .pressScale(interactionSource, pressedScale = 0.88f),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    } else {
        Box(
            modifier = Modifier
                .size(40.dp)
                .glassTopBarSurface(CircleShape, MaterialTheme.colorScheme.surfaceBright)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun PartialAccessBanner(
    onManageAccess: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = stringResource(R.string.local_video_partial_access_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onManageAccess) {
                    Text(stringResource(R.string.local_video_partial_access_manage))
                }
                TextButton(onClick = onOpenSettings) {
                    Text(stringResource(R.string.local_video_partial_access_settings))
                }
            }
        }
    }
}

@Composable
private fun PermissionDeniedState(
    modifier: Modifier = Modifier,
    onGrantClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.VideoLibrary,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(52.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.local_video_permission_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.local_video_permission_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onGrantClick) {
                Text(stringResource(R.string.local_video_permission_grant))
            }
        }
    }
}

@Composable
private fun EmptyLocalVideosState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.VideoLibrary,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.local_video_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LocalFolderRow(
    folder: LocalVideoFolder,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.cardContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name.ifBlank { stringResource(R.string.local_video_internal_storage) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                val countText = stringResource(R.string.local_video_folder_count, folder.videos.size)
                val sizeText = LocalVideoSorter.formatFileSize(folder.totalSizeBytes)
                Text(
                    text = "$countText · $sizeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalVideoRow(
    item: LocalVideoItem,
    editMode: Boolean,
    selected: Boolean,
    loadThumb: suspend (Long) -> Bitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.cardContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(116.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                LocalVideoThumbnail(videoId = item.id, loadThumb = loadThumb)
                if (editMode) {
                    SelectCircle(
                        selected = selected,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp),
                    )
                }
                if (item.durationMs > 0L) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = LocalVideoSorter.formatDuration(item.durationMs),
                            color = Color.White,
                            fontSize = 10.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val sizeText = LocalVideoSorter.formatFileSize(item.sizeBytes)
                val resText = LocalVideoSorter.formatResolution(item.width, item.height)
                val meta = listOf(sizeText, resText).filter { it.isNotEmpty() }.joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LocalVideoThumbnail(
    videoId: Long,
    loadThumb: suspend (Long) -> Bitmap?,
) {
    var bitmap by remember(videoId) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(videoId) {
        bitmap = loadThumb(videoId)
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        Icon(
            imageVector = Icons.Rounded.PlayCircleOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp),
        )
    }
}
