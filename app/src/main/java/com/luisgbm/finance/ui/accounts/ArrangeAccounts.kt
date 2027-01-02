package com.luisgbm.finance.ui.accounts

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.luisgbm.finance.domain.AccountArrangement
import com.luisgbm.finance.domain.Money
import com.luisgbm.finance.domain.ArrangementRow
import com.luisgbm.finance.ui.components.ScreenList

/** How close to the top or bottom edge a drag starts scrolling the list, and how fast. */
private const val SCROLL_ZONE_PX = 120f
private const val SCROLL_STEP_PX = 14f

/**
 * Tracks one drag. The dragged row follows the finger while the others make room, and [onArrange] is
 * called once it is dropped. Positions are vertical pixels from the top of the list's viewport.
 */
@Stable
private class ArrangeState(
    initial: AccountArrangement,
    private val list: LazyListState,
    private val onArrange: (AccountArrangement) -> Unit,
) {
    var arrangement by mutableStateOf(initial)
        private set
    var draggedKey by mutableStateOf<String?>(null)
        private set
    private var pointer by mutableFloatStateOf(0f)
    private var grabbedAt = 0f
    private var beforeDrag = initial
    private var usualPadding = 0

    /**
     * Blank space above and below the rows. Hiding the accounts makes the list much shorter, and this
     * lets it scroll far enough for the dragged group to stay under the finger.
     */
    var extraPadding by mutableIntStateOf(0)
        private set

    /** While a group is dragged only the groups are listed, so that long ones are easy to reorder. */
    val rows: List<ArrangementRow> by derivedStateOf { rowsWhileDragging(draggedKey) }

    /** -1 or 1 while the finger is held near the top or bottom edge. */
    val scrollDirection: Int by derivedStateOf {
        val info = list.layoutInfo
        when {
            draggedKey == null -> 0
            pointer < SCROLL_ZONE_PX && !isInView(0) -> -1
            pointer > info.viewportSize.height - SCROLL_ZONE_PX && !isInView(info.totalItemsCount - 1) -> 1
            else -> 0
        }
    }

    /** Takes over changes made elsewhere, unless they would pull the list from under a drag. */
    fun sync(latest: AccountArrangement) {
        if (draggedKey == null) arrangement = latest
    }

    fun start(key: String, y: Float) {
        val item = visible(key) ?: return
        beforeDrag = arrangement
        pointer = y
        grabbedAt = y - item.top
        draggedKey = key
        usualPadding = list.layoutInfo.beforeContentPadding
        if (isGroup(key)) {
            extraPadding = list.layoutInfo.viewportSize.height
            keepInPlace(key, item.top, usualPadding + extraPadding)
        }
    }

    fun dragTo(y: Float) {
        pointer = y
        makeRoom()
    }

    fun drop() {
        makeRoom()
        finish()
        if (arrangement != beforeDrag) onArrange(arrangement)
    }

    fun cancel() {
        if (draggedKey != null) arrangement = beforeDrag
        finish()
    }

    private fun finish() {
        val key = draggedKey ?: return
        val top = visible(key)?.top
        draggedKey = null
        if (extraPadding > 0) {
            extraPadding = 0
            if (top != null) keepInPlace(key, top, usualPadding)
        }
    }

    /** Scrolls so that the row is laid out at [top] next, although the rows around it are changing. */
    private fun keepInPlace(key: String, top: Int, padding: Int) =
        list.requestScrollToItem(rows.indexOfFirst { it.key == key }, padding - top)

    /** For accessibility services, which can't drag. */
    fun step(key: String, by: Int): Boolean {
        val index = rowsWhileDragging(key).indexOfFirst { it.key == key }
        val moved = arrangement.move(key, index + by)
        if (moved == arrangement) return false
        arrangement = moved
        onArrange(moved)
        return true
    }

    /** How far the row is from its place in the list. */
    fun displacement(key: String): Float =
        if (key != draggedKey) 0f else visible(key)?.let { pointer - grabbedAt - it.top } ?: 0f

    /** Where the account is now, which may not be saved yet. */
    fun isGrouped(accountId: Long): Boolean =
        arrangement.sections.any { it.group != null && it.accounts.any { account -> account.id == accountId } }

    /** Moves the dragged row past every row whose middle it has crossed. */
    fun makeRoom() {
        val key = draggedKey ?: return
        val items = list.layoutInfo.visibleItemsInfo
        // The last move isn't on screen yet, so positions are out of date. This runs again when it is.
        if (items.any { rows.getOrNull(it.index)?.key != it.key }) return
        if (extraPadding > 0 && list.layoutInfo.beforeContentPadding == usualPadding) return
        val current = visible(key) ?: return
        val top = pointer - grabbedAt
        val bottom = top + current.size
        val target = if (top < current.top) {
            items.firstOrNull { it.index < current.index && top < it.top + it.size / 2f }
        } else {
            items.lastOrNull { it.index > current.index && bottom > it.top + it.size / 2f }
        } ?: return
        val moved = arrangement.move(key, target.index)
        if (moved == arrangement) return
        // Otherwise the list would scroll along when its first visible row is the one that moves.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        arrangement = moved
    }

    private fun isGroup(key: String?) = arrangement.rows(headersOnly = true).any { it.key == key }

    private fun rowsWhileDragging(key: String?) = arrangement.rows(headersOnly = isGroup(key))

    private val LazyListItemInfo.top: Int get() = offset - list.layoutInfo.viewportStartOffset

    private fun isInView(index: Int): Boolean = list.layoutInfo.visibleItemsInfo.any {
        it.index == index && it.top >= 0 && it.top + it.size <= list.layoutInfo.viewportSize.height
    }

    private fun visible(key: String): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.find { it.key == key }
}

/** The home screen's edit mode: drag to reorder, tap to rename or delete. */
@Composable
fun ArrangeAccounts(
    arrangement: AccountArrangement,
    padding: PaddingValues,
    onArrange: (AccountArrangement) -> Unit,
    onEditAccount: (Long) -> Unit,
    onEditGroup: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val currentOnArrange by rememberUpdatedState(onArrange)
    val state = remember { ArrangeState(arrangement, listState) { currentOnArrange(it) } }
    LaunchedEffect(arrangement) { state.sync(arrangement) }
    LaunchedEffect(state.draggedKey) {
        if (state.draggedKey != null) snapshotFlow { listState.layoutInfo }.collect { state.makeRoom() }
    }
    LaunchedEffect(state.scrollDirection) {
        val step = state.scrollDirection * SCROLL_STEP_PX
        while (step != 0f && listState.scrollBy(step) != 0f) withFrameNanos {}
    }

    var listCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun toListY(handle: LayoutCoordinates, position: Offset): Float =
        listCoordinates!!.localPositionOf(handle, position).y

    ScreenList(
        padding,
        Modifier.onGloballyPositioned { listCoordinates = it },
        state = listState,
        extraPadding = with(LocalDensity.current) { state.extraPadding.toDp() },
    ) {
        items(state.rows, key = { it.key }, contentType = { it::class }) { row ->
            val handle = @Composable { name: String -> DragHandle(name, row.key, state, ::toListY) }
            when (row) {
                is ArrangementRow.Header -> {
                    val group = row.section.group
                    if (group == null) {
                        Text(
                            "No group",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.animateItem().fillMaxWidth().padding(8.dp),
                        )
                    } else {
                        ArrangeCard(row.key, state, onClick = { onEditGroup(group.id) }) {
                            ListItem(
                                leadingContent = {
                                    Icon(
                                        Icons.Filled.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                headlineContent = {
                                    Text(
                                        group.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                },
                                supportingContent = { Balance(row.section.total(arrangement.rates), FontWeight.Bold) },
                                trailingContent = {
                                    EditAndDrag(group.name, onEdit = { onEditGroup(group.id) }, handle)
                                },
                            )
                        }
                    }
                }
                is ArrangementRow.Item -> {
                    val account = row.account
                    ArrangeCard(
                        row.key, state,
                        onClick = { onEditAccount(account.id) },
                        modifier = if (state.isGrouped(account.id)) Modifier.padding(start = 24.dp) else Modifier,
                    ) {
                        ListItem(
                            headlineContent = { Text(account.name) },
                            supportingContent = { Balance(Money(account.balance, account.currency)) },
                            trailingContent = {
                                EditAndDrag(account.name, onEdit = { onEditAccount(account.id) }, handle)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LazyItemScope.ArrangeCard(
    key: String,
    state: ArrangeState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val isDragged = state.draggedKey == key
    val placement = if (isDragged) {
        Modifier.zIndex(1f).graphicsLayer { translationY = state.displacement(key) }
    } else {
        Modifier.animateItem()
    }
    OutlinedCard(
        onClick = onClick,
        elevation = CardDefaults.outlinedCardElevation(defaultElevation = if (isDragged) 8.dp else 0.dp),
        modifier = placement.then(modifier).fillMaxWidth().semantics {
            customActions = listOf(
                CustomAccessibilityAction("Move up") { state.step(key, -1) },
                CustomAccessibilityAction("Move down") { state.step(key, 1) },
            )
        },
    ) { content() }
}

@Composable
private fun EditAndDrag(name: String, onEdit: () -> Unit, handle: @Composable (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Edit $name") }
        handle(name)
    }
}

@Composable
private fun DragHandle(
    name: String,
    key: String,
    state: ArrangeState,
    toListY: (LayoutCoordinates, Offset) -> Float,
) {
    // The handle moves along with its row, so its own coordinates are no use for measuring a drag.
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Icon(
        Icons.Filled.DragHandle,
        // Accessibility services use the row's "Move up" and "Move down" actions instead.
        contentDescription = null,
        modifier = Modifier
            .testTag("drag $name")
            .onGloballyPositioned { coordinates = it }
            .pointerInput(key) {
                detectDragGestures(
                    onDragStart = { position -> coordinates?.let { state.start(key, toListY(it, position)) } },
                    onDrag = { change, _ ->
                        change.consume()
                        coordinates?.let { state.dragTo(toListY(it, change.position)) }
                    },
                    onDragEnd = state::drop,
                    onDragCancel = state::cancel,
                )
            }
            .size(48.dp)
            .padding(12.dp),
    )
}
