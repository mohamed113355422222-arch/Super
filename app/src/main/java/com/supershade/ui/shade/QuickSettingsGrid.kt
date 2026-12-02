package com.supershade.ui.shade

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.BorderStroke
import com.supershade.ui.theme.BackdropTheme
import com.supershade.ui.theme.LocalBackdropTheme
import com.supershade.ui.theme.LocalShadeShapeScheme
import com.supershade.ui.theme.getCardBorder
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.supershade.haptics.LocalSuperHaptics
import com.supershade.haptics.SuperHaptics
import com.supershade.domain.tile.TileDefinition
import com.supershade.settings.TileGridColumns
import com.supershade.settings.TileShape
import com.supershade.settings.TileSize
import com.supershade.ui.theme.ShadeTheme
import com.supershade.ui.theme.ChamferedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.testTag
import com.supershade.settings.DeviceControlMode
import com.supershade.domain.tile.CANONICAL_TILES
import com.supershade.domain.tile.KNOWN_TILES
import com.supershade.domain.tile.canonicalTileId
import com.supershade.domain.tile.humanizeTileLabel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Splits quick-settings tiles into pages without truncating at a single page:
 * - Collapsed mode renders a single row of [colCount] tiles.
 * - Edit mode keeps all tiles in one flat grid for uninterrupted drag-and-drop.
 * - Expanded mode allocates 2 rows beneath the connectivity cluster on page 1 (or 3 rows
 *   when wide connectivity cards are hidden) and 4 rows on subsequent pages, producing zero
 *   empty trailing pages.
 */
fun paginateQuickSettingsTiles(
    tiles: List<TileDefinition>,
    isExpanded: Boolean,
    isEditing: Boolean,
    colCount: Int,
    hasCluster: Boolean,
    clusterExcludedIds: Set<String> = emptySet(),
): List<List<TileDefinition>> {
    val safeCols = colCount.coerceAtLeast(1)
    if (isEditing) return if (tiles.isEmpty()) emptyList() else listOf(tiles)
    if (!isExpanded) {
        val collapsed = tiles.take(safeCols)
        return if (collapsed.isEmpty()) emptyList() else listOf(collapsed)
    }

    val remaining = if (hasCluster && clusterExcludedIds.isNotEmpty()) {
        tiles.filter { it.id !in clusterExcludedIds }
    } else {
        tiles
    }
    if (remaining.isEmpty()) return emptyList()

    val firstPageCap = if (hasCluster) safeCols * 2 else safeCols * 3
    val subsequentPageCap = (safeCols * 4).coerceAtLeast(firstPageCap)

    val pages = mutableListOf<List<TileDefinition>>()
    val firstPage = remaining.take(firstPageCap)
    if (firstPage.isNotEmpty()) pages.add(firstPage)

    var index = firstPage.size
    while (index < remaining.size) {
        val nextPage = remaining.subList(index, (index + subsequentPageCap).coerceAtMost(remaining.size))
        if (nextPage.isNotEmpty()) pages.add(nextPage)
        index += subsequentPageCap
    }
    return pages
}

/**
 * Quick settings grid supporting compact mode (1 row, dynamic columns)
 * and expanded mode enclosed in a modern One UI 8 island container.
 * In expanded mode, optional prominent dual connectivity pills (Wi-Fi & Bluetooth)
 * sit at the top of the island matching Samsung One UI 8.
 * In edit mode: freehand drag-and-drop reorder (like home screen), no arrows.
 * Edit mode only entered via the Edit pencil button — NOT by long press.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickSettingsGrid(
    tiles: List<TileDefinition>,
    theme: ShadeTheme,
    isShizukuConnected: Boolean,
    isExpanded: Boolean = false,
    tileShape: TileShape = TileShape.SQUIRCLE,
    tileSize: TileSize = TileSize.STANDARD,
    tileColumns: TileGridColumns = TileGridColumns.STANDARD,
    showWideCards: Boolean = true,
    isEditing: Boolean = false,
    onToggleEdit: () -> Unit = {},
    onMoveTile: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    onRemoveTile: (String) -> Unit = {},
    onAddTile: (String) -> Unit = {},
    onResetTiles: () -> Unit = {},
    onTileClick: (TileDefinition) -> Unit,
    onTileLongClick: ((TileDefinition) -> Unit)? = null,
    deviceControlMode: DeviceControlMode = DeviceControlMode.SHOW_WHEN_EXPANDED,
    onRestoreDeviceControl: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptics = LocalSuperHaptics.current ?: remember(context) { SuperHaptics(context) }
    val colCount = tileColumns.count
    val showOneUiIslandCards = !isEditing && isExpanded && showWideCards
    val wifiTile = if (showOneUiIslandCards) tiles.firstOrNull { it.id == "wifi" || it.id == "internet" } else null
    val btTile   = if (showOneUiIslandCards) tiles.firstOrNull { it.id == "bt"   || it.id == "bluetooth" } else null
    val airplaneTile = if (showOneUiIslandCards) tiles.firstOrNull { it.id == "airplane" } else null
    val hotspotTile = if (showOneUiIslandCards) tiles.firstOrNull { it.id == "hotspot" || it.id.contains("tether") } else null
    val hasCluster = wifiTile != null && btTile != null
    val clusterIds = if (hasCluster) {
        setOfNotNull(wifiTile?.id, btTile?.id, airplaneTile?.id, hotspotTile?.id)
    } else emptySet()

    val pages = remember(tiles, isExpanded, isEditing, colCount, hasCluster, clusterIds) {
        paginateQuickSettingsTiles(
            tiles = tiles,
            isExpanded = isExpanded,
            isEditing = isEditing,
            colCount = colCount,
            hasCluster = hasCluster,
            clusterExcludedIds = clusterIds,
        )
    }

    Surface(
        shape = LocalShadeShapeScheme.current.container,
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f),
        border = getCardBorder(alpha = 0.30f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring<IntSize>(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    )
                )
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // ── Edit mode header ───────────────────────────────────────────────
            if (isEditing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Edit buttons",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Drag to reorder",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TextButton(
                            onClick = {
                                haptics.tileToggleOff()
                                onResetTiles()
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(4.dp))
                            Text("Reset", style = MaterialTheme.typography.labelMedium)
                        }
                        Surface(
                            onClick = {
                                haptics.tileToggleOn()
                                onToggleEdit()
                            },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Done",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Done",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                }
            }

            // ── Tile grid — normal (multi-page HorizontalPager) or drag-to-reorder ─
            if (isEditing) {
                DraggableTileGrid(
                    tiles = tiles,
                    theme = theme,
                    tileShape = tileShape,
                    tileSize = tileSize,
                    colCount = colCount,
                    haptics = haptics,
                    onMoveTile = onMoveTile,
                    onRemoveTile = onRemoveTile,
                )
            } else if (pages.isNotEmpty()) {
                val pagerState = rememberPagerState(pageCount = { pages.size })
                val pagerScope = rememberCoroutineScope()

                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    userScrollEnabled = pages.size > 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qs_pager"),
                ) { pageIdx ->
                    val pageTiles = pages[pageIdx]
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Keep connectivity cluster at top of page 0
                        if (pageIdx == 0 && wifiTile != null && btTile != null) {
                            ConnectivityClusterSection(
                                wifiTile = wifiTile,
                                btTile = btTile,
                                airplaneTile = airplaneTile,
                                hotspotTile = hotspotTile,
                                theme = theme,
                                tileShape = tileShape,
                                onTileClick = onTileClick,
                                onTileLongClick = onTileLongClick,
                            )
                        }

                        pageTiles.chunked(colCount).forEach { rowTiles ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(if (colCount >= 5) 6.dp else 8.dp),
                            ) {
                                rowTiles.forEach { tile ->
                                    Box(modifier = Modifier.weight(1f)) {
                                        TileCard(
                                            tile = tile,
                                            theme = theme,
                                            isShizukuConnected = isShizukuConnected,
                                            tileShape = tileShape,
                                            tileSize = tileSize,
                                            columns = colCount,
                                            onClick = { onTileClick(tile) },
                                            onLongClick = onTileLongClick?.let { cb -> { cb(tile) } },
                                            isEditing = false,
                                        )
                                    }
                                }
                                repeat(colCount - rowTiles.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                // Page indicator dots when multiple pages exist
                if (pages.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(pages.size) { idx ->
                            val selected = pagerState.currentPage == idx
                            val dotWidth by animateDpAsState(
                                targetValue = if (selected) 18.dp else 6.dp,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                                label = "qsPageDotWidth",
                            )
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable {
                                        haptics.lightTap()
                                        pagerScope.launch { pagerState.animateScrollToPage(idx) }
                                    }
                                    .semantics {
                                        role = Role.Tab
                                        contentDescription = "Quick Settings page ${idx + 1} of ${pages.size}"
                                    }
                                    .testTag("qs_page_dot_$idx")
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = dotWidth, height = 6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                        )
                                )
                            }
                        }
                    }
                }
            } else if (wifiTile != null && btTile != null) {
                ConnectivityClusterSection(
                    wifiTile = wifiTile,
                    btTile = btTile,
                    airplaneTile = airplaneTile,
                    hotspotTile = hotspotTile,
                    theme = theme,
                    tileShape = tileShape,
                    onTileClick = onTileClick,
                    onTileLongClick = onTileLongClick,
                )
            }

            // ── Available Buttons drawer ───────────────────────────────────────
            if (isEditing) {
                val availableTileIds = remember(tiles) {
                    val activeCanonical = tiles.map { canonicalTileId(it.id) }.toSet()
                    CANONICAL_TILES.filter { canonicalTileId(it) !in activeCanonical }
                }
                if (availableTileIds.isNotEmpty()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                    )
                    Text(
                        text = "Available buttons (tap + to add)",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (deviceControlMode == DeviceControlMode.DONT_SHOW) {
                            Surface(
                                onClick = {
                                    haptics.tileToggleOn()
                                    onRestoreDeviceControl()
                                },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = getCardBorder(alpha = 0.35f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "Add Device control & Media",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.Devices,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "Device control & Media",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                        availableTileIds.forEach { tileId ->
                            val label = com.supershade.domain.tile.humanizeTileLabel(tileId)
                            Surface(
                                onClick = {
                                    haptics.tileToggleOn()
                                    onAddTile(tileId)
                                },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = getCardBorder(alpha = 0.35f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "Add $label",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Icon(
                                        imageVector = tileIcon(tileId, false, null),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Freehand drag-to-reorder grid for tile editing.
 * Works like home screen app reordering:
 * - Press and hold a tile → it lifts and follows your finger
 * - Drag over another tile slot → that tile shifts to make room (preview swap)
 * - Release → swap commits via [onMoveTile]
 *
 * No arrow buttons. No sliders.
 */
@Composable
private fun DraggableTileGrid(
    tiles: List<TileDefinition>,
    theme: ShadeTheme,
    tileShape: TileShape,
    tileSize: TileSize,
    colCount: Int,
    haptics: SuperHaptics,
    onMoveTile: (Int, Int) -> Unit,
    onRemoveTile: (String) -> Unit,
) {
    // Track each tile's position in the grid so we can hit-test during drag
    val tileRects = remember { mutableMapOf<Int, androidx.compose.ui.geometry.Rect>() }
    val density = LocalDensity.current.density
    var gridCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val onSwipeActive by rememberUpdatedState(LocalSwipeToDismissActive.current)
    DisposableEffect(Unit) {
        onDispose { onSwipeActive(false) }
    }

    LaunchedEffect(tiles.size) {
        tileRects.keys.removeAll { it >= tiles.size }
    }

    // Drag state
    var dragIndex   by remember { mutableIntStateOf(-1) }
    var targetIndex by remember { mutableIntStateOf(-1) }
    // Finger offset relative to the grid Box origin
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    // Snapshot initial tile dimensions and finger grab offset before preview list shifts slots
    var ghostWidthPx  by remember { mutableFloatStateOf(0f) }
    var ghostHeightPx by remember { mutableFloatStateOf(0f) }
    var grabOffsetX   by remember { mutableFloatStateOf(0f) }
    var grabOffsetY   by remember { mutableFloatStateOf(0f) }

    val lastTargetRef = remember { mutableIntStateOf(-1) }

    // Build a reordered preview list while dragging
    val previewTiles: List<TileDefinition> = remember(tiles, dragIndex, targetIndex) {
        if (dragIndex < 0 || targetIndex < 0 || dragIndex == targetIndex ||
            dragIndex >= tiles.size || targetIndex >= tiles.size
        ) {
            tiles
        } else {
            val mutable = tiles.toMutableList()
            val moved = mutable.removeAt(dragIndex)
            mutable.add(targetIndex, moved)
            mutable
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                gridCoordinates = coords
            }
            .pointerInput(tiles.size, colCount) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position

                    // Find which tile was pressed
                    val pressedEntry = tileRects.entries.firstOrNull { (idx, rect) ->
                        idx in tiles.indices && rect.contains(downPos)
                    } ?: return@awaitEachGesture
                    val pressedIndex = pressedEntry.key
                    val pressedRect = pressedEntry.value

                    val touchSlop = viewConfiguration.touchSlop
                    val longPressMs = viewConfiguration.longPressTimeoutMillis
                    var aborted = false
                    val timedOut = withTimeoutOrNull(longPressMs) {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed || change.isConsumed) {
                                aborted = true
                                break
                            }
                            if ((change.position - downPos).getDistance() > touchSlop) {
                                aborted = true
                                break
                            }
                        }
                    } == null

                    if (!timedOut || aborted || pressedIndex !in tiles.indices) {
                        return@awaitEachGesture
                    }

                    // Long press threshold reached — start drag with tactile arc
                    onSwipeActive(true)
                    dragIndex = pressedIndex
                    targetIndex = pressedIndex
                    lastTargetRef.intValue = pressedIndex
                    ghostWidthPx = pressedRect.width
                    ghostHeightPx = pressedRect.height
                    grabOffsetX = (downPos.x - pressedRect.left).coerceIn(0f, pressedRect.width)
                    grabOffsetY = (downPos.y - pressedRect.top).coerceIn(0f, pressedRect.height)
                    dragX = downPos.x
                    dragY = downPos.y
                    haptics.gestureStart()
                    haptics.tileGrab()

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }

                            change.consume()
                            dragX = change.position.x
                            dragY = change.position.y

                            // Hit-test to find which slot the dragged tile center is over
                            val centerX = dragX - grabOffsetX + ghostWidthPx / 2f
                            val centerY = dragY - grabOffsetY + ghostHeightPx / 2f
                            val hovered = tileRects.entries
                                .filter { it.key in tiles.indices }
                                .minByOrNull { (_, rect) ->
                                    val dx = rect.center.x - centerX
                                    val dy = rect.center.y - centerY
                                    dx * dx + dy * dy
                                }?.key ?: -1

                            if (hovered in tiles.indices && hovered != targetIndex) {
                                targetIndex = hovered
                                if (lastTargetRef.intValue != hovered) {
                                    lastTargetRef.intValue = hovered
                                    haptics.segmentTick()
                                }
                            }
                        }

                        // Commit the swap with decisive landing thud and tactile arc resolution
                        haptics.tileDrop()
                        haptics.gestureEnd()
                        if (dragIndex in tiles.indices && targetIndex in tiles.indices && dragIndex != targetIndex) {
                            onMoveTile(dragIndex, targetIndex)
                        }
                    } finally {
                        onSwipeActive(false)
                        dragIndex = -1
                        targetIndex = -1
                        lastTargetRef.intValue = -1
                    }
                }
            },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            previewTiles.chunked(colCount).forEachIndexed { rowIdx, rowTiles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (colCount >= 5) 6.dp else 8.dp),
                ) {
                    rowTiles.forEachIndexed { colIdx, tile ->
                        val globalIndex = rowIdx * colCount + colIdx
                        // Actual index in the original tiles list (for remove)
                        val originalIndex = tiles.indexOfFirst { it.id == tile.id }
                        val isDragging = dragIndex >= 0 && tiles.getOrNull(dragIndex)?.id == tile.id

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .onGloballyPositioned { coords ->
                                    val grid = gridCoordinates
                                    val pos = if (grid != null && grid.isAttached && coords.isAttached) {
                                        grid.localPositionOf(coords, Offset.Zero)
                                    } else {
                                        coords.positionInParent()
                                    }
                                    val size = coords.size
                                    tileRects[globalIndex] = androidx.compose.ui.geometry.Rect(
                                        offset = pos,
                                        size   = androidx.compose.ui.geometry.Size(
                                            size.width.toFloat(),
                                            size.height.toFloat(),
                                        ),
                                    )
                                }
                                // Fade original slot while ghost floats
                                .graphicsLayer {
                                    alpha = if (dragIndex >= 0 && isDragging) 0.35f else 1f
                                },
                        ) {
                            TileCard(
                                tile = tile,
                                theme = theme,
                                isShizukuConnected = false,
                                tileShape = tileShape,
                                tileSize = tileSize,
                                columns = colCount,
                                onClick = {},
                                onLongClick = null,
                                isEditing = true,
                                isDragging = isDragging,
                                onRemove = if (originalIndex >= 0) {
                                    { onRemoveTile(tile.id) }
                                } else null,
                            )
                        }
                    }
                    repeat(colCount - rowTiles.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // ── Floating ghost tile that follows the finger ───────────────────────
        if (dragIndex in tiles.indices && ghostWidthPx > 0f && ghostHeightPx > 0f) {
            val ghostTile = tiles.getOrNull(dragIndex)
            if (ghostTile != null) {
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (dragX - grabOffsetX).roundToInt(),
                                y = (dragY - grabOffsetY).roundToInt(),
                            )
                        }
                        .size(
                            width  = (ghostWidthPx / density).dp,
                            height = (ghostHeightPx / density).dp,
                        )
                        .graphicsLayer {
                            scaleX = 1.12f
                            scaleY = 1.12f
                            shadowElevation = 32f
                            alpha = 0.95f
                        },
                ) {
                    TileCard(
                        tile = ghostTile,
                        theme = theme,
                        isShizukuConnected = false,
                        tileShape = tileShape,
                        tileSize = tileSize,
                        columns = colCount,
                        onClick = {},
                        onLongClick = null,
                        isEditing = false,
                        isDragging = true,
                        onRemove = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectivityClusterSection(
    wifiTile: TileDefinition,
    btTile: TileDefinition,
    airplaneTile: TileDefinition?,
    hotspotTile: TileDefinition?,
    theme: ShadeTheme,
    tileShape: TileShape,
    onTileClick: (TileDefinition) -> Unit,
    onTileLongClick: ((TileDefinition) -> Unit)?,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConnectivityWideCard(
                tile = wifiTile,
                theme = theme,
                tileShape = tileShape,
                onClick = { onTileClick(wifiTile) },
                onLongClick = onTileLongClick?.let { cb -> { cb(wifiTile) } },
                modifier = Modifier.weight(1f),
            )
            ConnectivityWideCard(
                tile = btTile,
                theme = theme,
                tileShape = tileShape,
                onClick = { onTileClick(btTile) },
                onLongClick = onTileLongClick?.let { cb -> { cb(btTile) } },
                modifier = Modifier.weight(1f),
            )
        }

        if (airplaneTile != null && hotspotTile != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConnectivityWideCard(
                    tile = airplaneTile,
                    theme = theme,
                    tileShape = tileShape,
                    onClick = { onTileClick(airplaneTile) },
                    onLongClick = onTileLongClick?.let { cb -> { cb(airplaneTile) } },
                    modifier = Modifier.weight(1f),
                )
                ConnectivityWideCard(
                    tile = hotspotTile,
                    theme = theme,
                    tileShape = tileShape,
                    onClick = { onTileClick(hotspotTile) },
                    onLongClick = onTileLongClick?.let { cb -> { cb(hotspotTile) } },
                    modifier = Modifier.weight(1f),
                )
            }
        } else if (airplaneTile != null || hotspotTile != null) {
            val secondary = airplaneTile ?: hotspotTile!!
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ConnectivityWideCard(
                    tile = secondary,
                    theme = theme,
                    tileShape = tileShape,
                    onClick = { onTileClick(secondary) },
                    onLongClick = onTileLongClick?.let { cb -> { cb(secondary) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ConnectivityWideCard(
    tile: TileDefinition,
    theme: ShadeTheme,
    tileShape: TileShape = TileShape.SQUIRCLE,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val haptics = LocalSuperHaptics.current ?: remember(context) { SuperHaptics(context) }

    // Icon button interaction
    val iconInteractionSource = remember { MutableInteractionSource() }
    val isIconPressed by iconInteractionSource.collectIsPressedAsState()
    val iconScale by animateFloatAsState(
        targetValue = if (isIconPressed) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "iconScale",
    )

    // Body interaction
    val bodyInteractionSource = remember { MutableInteractionSource() }
    val isBodyPressed by bodyInteractionSource.collectIsPressedAsState()
    val cardScale by animateFloatAsState(
        targetValue = if (isBodyPressed) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "cardScale",
    )

    val containerColor by animateColorAsState(
        targetValue = when {
            tile.isActive -> when (theme) {
                is ShadeTheme.Nothing -> Color.White
                is ShadeTheme.Cyberpunk -> Color(0xFF00F0FF).copy(alpha = 0.22f)
                else -> MaterialTheme.colorScheme.primary
            }
            else -> when (theme) {
                is ShadeTheme.Cyberpunk -> Color(0xFF080D1A)
                is ShadeTheme.Nothing -> Color(0xFF14171C)
                else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
            }
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "connContainer",
    )

    val contentColor by animateColorAsState(
        targetValue = when {
            tile.isActive -> when (theme) {
                is ShadeTheme.Nothing -> Color.Black
                is ShadeTheme.Cyberpunk -> Color(0xFF00F0FF)
                else -> MaterialTheme.colorScheme.onPrimary
            }
            else -> when (theme) {
                is ShadeTheme.Cyberpunk -> Color(0xFF00F0FF).copy(alpha = 0.90f)
                else -> MaterialTheme.colorScheme.onSurface
            }
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "connContent",
    )

    val borderStroke = when {
        theme is ShadeTheme.Cyberpunk -> BorderStroke(
            1.2.dp,
            if (tile.isActive) Color(0xFF00F0FF) else Color(0xFF00F0FF).copy(alpha = 0.35f),
        )
        theme is ShadeTheme.Nothing -> if (tile.isActive) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
        theme is ShadeTheme.Pixel -> null
        tile.isActive -> null
        else -> getCardBorder(alpha = 0.35f)
    }
    val dynamicCornerRadius by animateDpAsState(
        targetValue = when {
            isBodyPressed || isIconPressed -> 18.dp
            tile.isActive -> 26.dp
            else -> 22.dp
        },
        animationSpec = com.supershade.ui.theme.M3ExpressiveMotion.spatialDefault(),
        label = "connCornerRadius",
    )
    val wideCardShape = when (theme) {
        is ShadeTheme.Cyberpunk -> ChamferedCornerShape(8.dp)
        is ShadeTheme.Nothing -> RoundedCornerShape(16.dp)
        is ShadeTheme.Pixel -> RoundedCornerShape(26.dp)
        else -> RoundedCornerShape(dynamicCornerRadius)
    }

    val iconRotation by animateFloatAsState(
        targetValue = when {
            tile.id.contains("airplane") -> if (tile.isActive) 45f else 0f
            tile.id.contains("rotate") -> if (tile.isActive) 90f else 0f
            tile.id.contains("sync") -> if (tile.isActive) 180f else 0f
            isIconPressed -> -5f
            else -> 0f
        },
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 800f),
        label = "connIconRotation",
    )
    val stateDesc = tile.subtitle ?: if (tile.isActive) "Connected" else "Off"

    Surface(
        shape = wideCardShape,
        color = containerColor,
        border = borderStroke,
        modifier = modifier
            .height(66.dp)
            .graphicsLayer { scaleX = cardScale; scaleY = cardScale },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (tile.isActive && LocalBackdropTheme.current == BackdropTheme.LIQUID_GLASS) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.22f),
                                    Color.White.copy(alpha = 0.05f),
                                    Color.Transparent,
                                ),
                                start = Offset.Zero,
                                end = Offset(300f, 200f),
                            )
                        )
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Decoupled Left Icon Badge: toggles state with signature haptics
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .graphicsLayer { scaleX = iconScale; scaleY = iconScale }
                        .clip(CircleShape)
                        .background(
                            if (tile.isActive)
                                Color.White.copy(alpha = 0.22f)
                            else
                                MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                        .combinedClickable(
                            interactionSource = iconInteractionSource,
                            indication = LocalIndication.current,
                            onClick = {
                                if (!tile.isActive) haptics.tileToggleOn() else haptics.tileToggleOff()
                                onClick()
                            },
                            onLongClick = {
                                haptics.sheetDetent()
                                tile.settingsAction?.let { action ->
                                    try {
                                        context.startActivity(
                                            Intent(action).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                                        )
                                    } catch (_: Exception) {}
                                } ?: onLongClick?.invoke()
                            },
                            role = Role.Switch,
                        )
                        .semantics {
                            role = Role.Switch
                            contentDescription = "Toggle ${tile.label}"
                            stateDescription = stateDesc
                        },
                ) {
                    Icon(
                        imageVector = tileIcon(tile.id, tile.isActive, null),
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { rotationZ = iconRotation },
                    )
                }

                // Decoupled Body & Chevron: opens details / quick settings
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            interactionSource = bodyInteractionSource,
                            indication = LocalIndication.current,
                            onClick = {
                                haptics.lightTap()
                                if (onLongClick != null) {
                                    onLongClick()
                                } else if (tile.settingsAction != null) {
                                    try {
                                        context.startActivity(
                                            Intent(tile.settingsAction).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                                        )
                                    } catch (_: Exception) {
                                        onClick()
                                    }
                                } else {
                                    onClick()
                                }
                            },
                            onLongClick = {
                                haptics.sheetDetent()
                                if (tile.settingsAction != null) {
                                    try {
                                        context.startActivity(
                                            Intent(tile.settingsAction).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                                        )
                                    } catch (_: Exception) {
                                        onLongClick?.invoke()
                                    }
                                } else {
                                    onLongClick?.invoke()
                                }
                            },
                            role = Role.Button,
                        )
                        .semantics {
                            role = Role.Button
                            contentDescription = "${tile.label} details: $stateDesc"
                        }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val displayLabel = tile.label.ifBlank { com.supershade.domain.tile.humanizeTileLabel(tile.id) }
                        val formattedConnLabel = when (theme) {
                            is ShadeTheme.Cyberpunk -> "// ${displayLabel.uppercase()}"
                            is ShadeTheme.Nothing -> displayLabel.uppercase()
                            else -> displayLabel
                        }
                        val formattedConnSub = when {
                            theme is ShadeTheme.Cyberpunk -> if (tile.isActive) "SYS // CONNECTED" else "SYS // STANDBY"
                            theme is ShadeTheme.Nothing -> (tile.subtitle ?: if (tile.isActive) "CONNECTED" else "OFF").uppercase()
                            else -> tile.subtitle ?: if (tile.isActive) "Connected" else "Off"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = formattedConnLabel,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = if (theme is ShadeTheme.Nothing) FontWeight.Bold else FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    fontFamily = if (theme is ShadeTheme.Cyberpunk) androidx.compose.ui.text.font.FontFamily.Monospace else null,
                                    letterSpacing = if (theme is ShadeTheme.Nothing) 0.8.sp else 0.sp,
                                ),
                                color = contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (theme is ShadeTheme.Nothing && tile.isActive) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFD71920)),
                                )
                            }
                        }
                        Text(
                            text = formattedConnSub,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Normal,
                                fontFamily = if (theme is ShadeTheme.Cyberpunk) androidx.compose.ui.text.font.FontFamily.Monospace else null,
                                letterSpacing = if (theme is ShadeTheme.Nothing) 0.6.sp else 0.sp,
                            ),
                            color = contentColor.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    val chevronNudge by animateDpAsState(
                        targetValue = if (isBodyPressed) 4.dp else 0.dp,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        label = "connChevronNudge",
                    )
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = contentColor.copy(alpha = 0.55f),
                        modifier = Modifier
                            .size(18.dp)
                            .offset(x = chevronNudge)
                            .testTag("tile_chevron_${tile.id}"),
                    )
                }
            }
        }
    }
}
