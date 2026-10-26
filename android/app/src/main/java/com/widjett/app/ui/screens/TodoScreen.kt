package com.widjett.app.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.SwipeToDismissBoxValue.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.widjett.app.data.models.Note
import com.widjett.app.data.models.Todo
import com.widjett.app.ui.theme.*
import kotlinx.coroutines.launch

// ─── Helpers ─────────────────────────────────────────────────────────────────

val GROUP_PALETTE = listOf(
    "#9d8df5", // Violet
    "#5dd6b5", // Teal
    "#f472b6", // Pink
    "#60a5fa", // Blue
    "#f59e0b", // Amber
    "#a78bfa", // Purple
    "#34d399", // Emerald
    "#fb7185"  // Rose
)

private fun hexToColor(hex: String?): Color? = runCatching {
    if (hex.isNullOrBlank()) return null
    val clean = hex.trimStart('#')
    val long = clean.toLong(16)
    val parsed = when (clean.length) {
        6 -> Color(0xFF000000 or long)
        8 -> Color(long)
        else -> null
    } ?: return null
    // Guard against dark/invisible colors (e.g. #1e1e2e used for note backgrounds)
    val luminance = 0.299f * parsed.red + 0.587f * parsed.green + 0.114f * parsed.blue
    if (luminance < 0.30f) null else parsed
}.getOrNull()

// ─── Data model ──────────────────────────────────────────────────────────────

private data class GroupTab(
    val label: String,
    val noteId: String?,
    val color: Color = AccentViolet,
    val colorHex: String = "#9d8df5"
)

// ─── TodoScreen ───────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TodoScreen(
    todos: List<Todo>,
    notes: List<Note> = emptyList(),
    onNavigate: (String) -> Unit,
    onAdd: (title: String, noteId: String?) -> Unit,
    onAddGroup: ((title: String, color: String) -> Unit)? = null,
    onUpdateGroup: ((id: String, title: String, color: String) -> Unit)? = null,
    onDeleteGroup: ((id: String) -> Unit)? = null,
    onToggle: (Todo) -> Unit,
    onDelete: (Todo) -> Unit,
    onBack: () -> Unit,
    syncStatus: String = "offline"
) {
    val activeTaskNoteIds = remember(todos) {
        todos.filter { !it.deleted && it.noteId != null }.mapNotNull { it.noteId }.toSet()
    }
    val allGroupIds = remember(notes, activeTaskNoteIds) {
        buildList {
            notes.filter { !it.deleted && !it.hideInTodo && (it.isTaskGroup || it.id in activeTaskNoteIds) }
                .forEach { add(it.id) }
            activeTaskNoteIds.filter { !contains(it) }.forEach { add(it) }
        }
    }
    val noteMap = notes.associateBy { it.id }

    val tabs = remember(allGroupIds, noteMap) {
        buildList {
            add(GroupTab("Global", null, AccentViolet, "#9d8df5"))
            allGroupIds.forEach { nid ->
                val note = noteMap[nid]
                val title = note?.title?.takeIf { it.isNotBlank() } ?: "Group"
                val parsedColor = hexToColor(note?.color)
                val color = parsedColor ?: AccentViolet
                val colorHex = if (parsedColor != null && !note?.color.isNullOrBlank()) note!!.color else "#9d8df5"
                add(GroupTab(title, nid, color, colorHex))
            }
        }
    }

    val pagerState    = rememberPagerState(pageCount = { tabs.size })
    val chipListState = rememberLazyListState()
    val scope         = rememberCoroutineScope()
    var inputText     by remember { mutableStateOf("") }
    var showInput     by remember { mutableStateOf(false) }
    var showAddGroupDialog by remember { mutableStateOf(false) }
    var showEditGroupDialog by remember { mutableStateOf(false) }
    var editingGroupTab by remember { mutableStateOf<GroupTab?>(null) }

    val currentTab   = if (pagerState.currentPage < tabs.size) tabs[pagerState.currentPage] else tabs[0]
    val currentTodos = remember(todos, currentTab.noteId) {
        todos.filter { it.noteId == currentTab.noteId && !it.deleted }
    }
    val pending  = currentTodos.filter { !it.done }
    val done     = currentTodos.filter { it.done }
    val tabColor = currentTab.color

    // Sync chip list scroll with pager
    LaunchedEffect(pagerState.currentPage) {
        chipListState.animateScrollToItem(pagerState.currentPage)
    }

    Scaffold(
        containerColor = DeepBg,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showInput = !showInput },
                containerColor = tabColor,
                contentColor   = Color.White,
                shape          = RoundedCornerShape(16.dp),
                modifier       = Modifier.size(56.dp)
            ) {
                AnimatedContent(targetState = showInput, label = "fab_icon") { shown ->
                    Icon(
                        if (shown) Icons.Default.Close else Icons.Default.Add,
                        contentDescription = if (shown) "Close" else "Add task"
                    )
                }
            }
        }
    ) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // ── Header ────────────────────────────────────────────────────────
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF1E1830), Color(0xFF0E0E18))
                        )
                    )
                    .drawBehind {
                        // Bottom accent line colored by active group
                        drawLine(
                            color = tabColor.copy(alpha = 0.7f),
                            start = Offset(0f, size.height),
                            end   = Offset(size.width, size.height),
                            strokeWidth = 2f
                        )
                    }
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, "Back", tint = TextDim)
                    }
                    Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            "TO-DO",
                            fontSize = 11.sp,
                            letterSpacing = 2.sp,
                            color = TextDim,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AnimatedContent(targetState = currentTab.label, label = "group_label") { label ->
                                Text(
                                    label,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tabColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (currentTab.noteId != null && onUpdateGroup != null) {
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(tabColor.copy(alpha = 0.15f))
                                        .clickable {
                                            editingGroupTab = currentTab
                                            showEditGroupDialog = true
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Edit group",
                                        tint = tabColor,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                    // Stats
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 4.dp)) {
                        Text(
                            "${pending.size} pending",
                            fontSize = 12.sp,
                            color = tabColor,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (done.isNotEmpty()) {
                            Text(
                                "${done.size} done",
                                fontSize = 11.sp,
                                color = TextDim
                            )
                        }
                    }
                    SyncStatusChip(syncStatus = syncStatus)
                }
            }

            // ── Group chips ───────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0A0A14))
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    state           = chipListState,
                    contentPadding  = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier        = Modifier.weight(1f)
                ) {
                    items(tabs.size) { index ->
                        val tab      = tabs[index]
                        val selected = pagerState.currentPage == index
                        GroupChip(
                            label       = tab.label,
                            color       = tab.color,
                            selected    = selected,
                            onClick     = { scope.launch { pagerState.animateScrollToPage(index) } },
                            onLongClick = if (tab.noteId != null && onUpdateGroup != null) {
                                {
                                    editingGroupTab = tab
                                    showEditGroupDialog = true
                                }
                            } else null
                        )
                    }
                }
                // Add group button
                if (onAddGroup != null) {
                    Box(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(AccentViolet.copy(alpha = 0.15f))
                            .clickable { showAddGroupDialog = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "New group",
                            tint     = AccentViolet,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // ── Animated input bar ────────────────────────────────────────────
            AnimatedVisibility(
                visible = showInput,
                enter   = expandVertically() + fadeIn(),
                exit    = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF11111E))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassTextField(
                        value         = inputText,
                        onValueChange = { inputText = it },
                        placeholder   = if (currentTab.noteId != null)
                            "Task in \"${currentTab.label}\"…"
                        else
                            "New global task…",
                        modifier      = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(tabColor)
                            .clickable {
                                if (inputText.isNotBlank()) {
                                    onAdd(inputText.trim(), currentTab.noteId)
                                    inputText = ""
                                    showInput = false
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Check, "Add", tint = Color.White)
                    }
                }
            }

            // Divider
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(tabColor.copy(alpha = 0.2f))
            )

            // ── Pager ─────────────────────────────────────────────────────────
            HorizontalPager(
                state    = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val pageTab    = if (page < tabs.size) tabs[page] else tabs[0]
                val pageTodos  = remember(todos, pageTab.noteId) {
                    todos.filter { it.noteId == pageTab.noteId && !it.deleted }
                }
                val pagePending = pageTodos.filter { !it.done }
                val pageDone    = pageTodos.filter { it.done }

                if (pageTodos.isEmpty()) {
                    EmptyState(noteId = pageTab.noteId, groupColor = pageTab.color)
                } else {
                    LazyColumn(
                        modifier       = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start  = 12.dp,
                            end    = 12.dp,
                            top    = 8.dp,
                            bottom = 80.dp  // FAB clearance
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (pagePending.isNotEmpty()) {
                            item {
                                SectionLabel("PENDING", pageTab.color)
                            }
                            items(pagePending, key = { it.uuid }) { todo ->
                                val linkedNote = todo.noteId?.let { noteMap[it] }
                                val isRealSmartNote = linkedNote != null && !linkedNote.deleted && !linkedNote.isTaskGroup
                                SwipeToDeleteTodoItem(
                                    todo       = todo,
                                    groupColor = pageTab.color,
                                    onToggle   = onToggle,
                                    onDelete   = onDelete,
                                    onOpenNote = if (isRealSmartNote) { { onNavigate("notes?noteId=${todo.noteId}") } } else null
                                )
                            }
                        }

                        if (pageDone.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(4.dp))
                                SectionLabel("COMPLETED", TextDim)
                            }
                            items(pageDone, key = { it.uuid }) { todo ->
                                val linkedNote = todo.noteId?.let { noteMap[it] }
                                val isRealSmartNote = linkedNote != null && !linkedNote.deleted && !linkedNote.isTaskGroup
                                SwipeToDeleteTodoItem(
                                    todo       = todo,
                                    groupColor = TextDim,
                                    onToggle   = onToggle,
                                    onDelete   = onDelete,
                                    onOpenNote = if (isRealSmartNote) { { onNavigate("notes?noteId=${todo.noteId}") } } else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ── Add Group Dialog ──────────────────────────────────────────────────────
    if (showAddGroupDialog && onAddGroup != null) {
        var groupName by remember { mutableStateOf("") }
        var selectedColor by remember { mutableStateOf(GROUP_PALETTE[0]) }

        AlertDialog(
            onDismissRequest = { showAddGroupDialog = false },
            title = {
                Text("New Task Group", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    OutlinedTextField(
                        value         = groupName,
                        onValueChange = { groupName = it },
                        placeholder   = { Text("e.g. Work, Shopping, Personal…", color = TextDim) },
                        singleLine    = true,
                        colors        = OutlinedTextFieldDefaults.colors(
                            focusedTextColor     = Color.White,
                            unfocusedTextColor   = Color.White,
                            focusedBorderColor   = hexToColor(selectedColor) ?: AccentViolet,
                            unfocusedBorderColor = BorderColor
                        ),
                        modifier      = Modifier.fillMaxWidth()
                    )
                    ColorPickerRow(
                        selectedColor   = selectedColor,
                        onColorSelected = { selectedColor = it }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = groupName.trim()
                        if (trimmed.isNotBlank()) {
                            onAddGroup(trimmed, selectedColor)
                            showAddGroupDialog = false
                        }
                    }
                ) {
                    Text("Create", color = hexToColor(selectedColor) ?: AccentViolet, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddGroupDialog = false }) {
                    Text("Cancel", color = TextDim)
                }
            },
            containerColor = SurfaceInput
        )
    }

    // ── Edit Group Dialog ─────────────────────────────────────────────────────
    if (showEditGroupDialog && editingGroupTab != null) {
        val targetTab = editingGroupTab!!
        var groupName by remember(targetTab) { mutableStateOf(targetTab.label) }
        var selectedColor by remember(targetTab) { mutableStateOf(targetTab.colorHex) }

        AlertDialog(
            onDismissRequest = { showEditGroupDialog = false },
            title = {
                Text("Edit Task Group", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    OutlinedTextField(
                        value         = groupName,
                        onValueChange = { groupName = it },
                        placeholder   = { Text("Group title…", color = TextDim) },
                        singleLine    = true,
                        colors        = OutlinedTextFieldDefaults.colors(
                            focusedTextColor     = Color.White,
                            unfocusedTextColor   = Color.White,
                            focusedBorderColor   = hexToColor(selectedColor) ?: AccentViolet,
                            unfocusedBorderColor = BorderColor
                        ),
                        modifier      = Modifier.fillMaxWidth()
                    )
                    ColorPickerRow(
                        selectedColor   = selectedColor,
                        onColorSelected = { selectedColor = it }
                    )
                    if (onDeleteGroup != null && targetTab.noteId != null) {
                        Spacer(Modifier.height(16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(DangerRed.copy(alpha = 0.12f))
                                .clickable {
                                    val nid = targetTab.noteId
                                    showEditGroupDialog = false
                                    onDeleteGroup(nid)
                                    if (pagerState.currentPage > 0) {
                                        scope.launch { pagerState.animateScrollToPage(0) }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete group", tint = DangerRed, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Delete Group", color = DangerRed, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = groupName.trim()
                        if (trimmed.isNotBlank() && targetTab.noteId != null) {
                            onUpdateGroup?.invoke(targetTab.noteId, trimmed, selectedColor)
                            showEditGroupDialog = false
                        }
                    }
                ) {
                    Text("Save", color = hexToColor(selectedColor) ?: AccentViolet, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditGroupDialog = false }) {
                    Text("Cancel", color = TextDim)
                }
            },
            containerColor = SurfaceInput
        )
    }
}

// ─── Color Picker Row ────────────────────────────────────────────────────────

@Composable
private fun ColorPickerRow(
    selectedColor: String,
    onColorSelected: (String) -> Unit
) {
    Column(modifier = Modifier.padding(top = 16.dp)) {
        Text(
            "ACCENT COLOR",
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextDim,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GROUP_PALETTE.forEach { hex ->
                val color = hexToColor(hex) ?: AccentViolet
                val isSelected = selectedColor.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) Color.White else Color.Transparent,
                            shape = CircleShape
                        )
                        .clickable { onColorSelected(hex) },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

// ─── Group chip ───────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupChip(
    label: String,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val bgColor by animateColorAsState(
        if (selected) color else color.copy(alpha = 0.08f),
        label = "chip_bg"
    )
    val textColor by animateColorAsState(
        if (selected) Color.White else color.copy(alpha = 0.7f),
        label = "chip_text"
    )
    val borderAlpha by animateFloatAsState(
        if (selected) 0f else 0.3f,
        label = "chip_border"
    )
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(bgColor)
            .border(1.dp, color.copy(alpha = borderAlpha), RoundedCornerShape(15.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text       = label,
            color      = textColor,
            fontSize   = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines   = 1,
            overflow   = TextOverflow.Ellipsis
        )
    }
}

// ─── Section label ────────────────────────────────────────────────────────────

@Composable
private fun SectionLabel(text: String, color: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text          = text,
            style         = MaterialTheme.typography.labelSmall,
            color         = color,
            letterSpacing = 1.5.sp,
            fontSize      = 10.sp
        )
    }
}

// ─── Empty state ──────────────────────────────────────────────────────────────

@Composable
private fun EmptyState(noteId: String?, groupColor: Color) {
    Box(
        modifier         = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(groupColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (noteId != null) Icons.Outlined.Folder else Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint     = groupColor.copy(alpha = 0.6f),
                    modifier = Modifier.size(36.dp)
                )
            }
            Text(
                if (noteId != null) "No tasks in this group" else "No global tasks",
                color      = TextPrimary,
                fontSize   = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Tap  +  to add one",
                color    = TextDim,
                fontSize = 13.sp
            )
        }
    }
}

// ─── Swipe-to-delete wrapper ─────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDeleteTodoItem(
    todo: Todo,
    groupColor: Color,
    onToggle: (Todo) -> Unit,
    onDelete: (Todo) -> Unit,
    onOpenNote: (() -> Unit)? = null
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == EndToStart) { onDelete(todo); true } else false
        }
    )
    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val color by animateColorAsState(
                if (dismissState.dismissDirection == EndToStart) DangerRed.copy(alpha = 0.9f)
                else Color.Transparent,
                label = "swipe_bg"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(color),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    Icons.Default.Delete, "Delete",
                    tint     = Color.White,
                    modifier = Modifier.padding(end = 20.dp)
                )
            }
        },
        enableDismissFromStartToEnd = false
    ) {
        TodoRow(todo = todo, groupColor = groupColor, onToggle = { onToggle(todo) }, onOpenNote = onOpenNote)
    }
}

// ─── Single todo row ──────────────────────────────────────────────────────────

@Composable
private fun TodoRow(
    todo: Todo,
    groupColor: Color,
    onToggle: () -> Unit,
    onOpenNote: (() -> Unit)? = null
) {
    val bgColor     = if (todo.done) Color(0xFF0D0D18) else Color(0xFF13131F)
    val borderColor = if (todo.done) groupColor.copy(alpha = 0.1f) else groupColor.copy(alpha = 0.25f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Custom checkbox
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    if (todo.done) groupColor.copy(alpha = 0.9f) else Color.Transparent
                )
                .border(
                    1.5.dp,
                    if (todo.done) groupColor else TextDim.copy(alpha = 0.5f),
                    RoundedCornerShape(6.dp)
                )
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center
        ) {
            if (todo.done) {
                Icon(
                    Icons.Default.Check, null,
                    tint     = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text           = todo.title,
                color          = if (todo.done) TextDim else TextPrimary,
                fontWeight     = if (todo.done) FontWeight.Normal else FontWeight.Medium,
                textDecoration = if (todo.done) TextDecoration.LineThrough else TextDecoration.None,
                fontSize       = 15.sp,
                maxLines       = 2,
                overflow       = TextOverflow.Ellipsis
            )
            if (todo.description.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text     = todo.description,
                    style    = MaterialTheme.typography.bodySmall,
                    color    = TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (onOpenNote != null) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(groupColor.copy(alpha = 0.15f))
                    .clickable(onClick = onOpenNote),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.FolderOpen, null,
                    tint     = groupColor.copy(alpha = 0.8f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
