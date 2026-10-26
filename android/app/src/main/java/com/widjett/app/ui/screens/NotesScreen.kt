package com.widjett.app.ui.screens

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.widjett.app.data.models.Note
import com.widjett.app.data.models.Todo
import com.widjett.app.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

// ─── Google Keep-style 12-Color Palette (Matching PC smartnotes.py) ────────────

data class NotePaletteItem(
    val hex: String,
    val bg: Color,
    val fg: Color,
    val name: String
)

val NOTE_PALETTE = listOf(
    NotePaletteItem("#1e1e2e", Color(0xFF1E1E2E), Color(0xFFEEEEF8), "Midnight"),
    NotePaletteItem("#1a1a2a", Color(0xFF1A1A2A), Color(0xFFC9C9F0), "Navy"),
    NotePaletteItem("#1e2a1e", Color(0xFF1E2A1E), Color(0xFFB6F0B6), "Forest"),
    NotePaletteItem("#2a1e1e", Color(0xFF2A1E1E), Color(0xFFF0B6B6), "Rose"),
    NotePaletteItem("#2a2610", Color(0xFF2A2610), Color(0xFFF0E6A0), "Amber"),
    NotePaletteItem("#1e2a2a", Color(0xFF1E2A2A), Color(0xFFA0E6F0), "Teal"),
    NotePaletteItem("#2a1a2a", Color(0xFF2A1A2A), Color(0xFFE0A0F0), "Plum"),
    NotePaletteItem("#1e1a2a", Color(0xFF1E1A2A), Color(0xFFB0C0FF), "Indigo"),
    NotePaletteItem("#2a1e10", Color(0xFF2A1E10), Color(0xFFF0C080), "Warm Amber"),
    NotePaletteItem("#101e2a", Color(0xFF101E2A), Color(0xFF80C8F0), "Ocean"),
    NotePaletteItem("#1e2416", Color(0xFF1E2416), Color(0xFF9DE88A), "Sage"),
    NotePaletteItem("#241016", Color(0xFF241016), Color(0xFFF08AAA), "Berry")
)

fun getPaletteItem(hex: String?): NotePaletteItem {
    if (hex.isNullOrBlank()) return NOTE_PALETTE[0]
    return NOTE_PALETTE.firstOrNull { it.hex.equals(hex.trim(), ignoreCase = true) }
        ?: NOTE_PALETTE[0]
}

fun noteCardGradient(baseBg: Color): Brush {
    val lighter = Color(
        red   = (baseBg.red * 1.18f).coerceAtMost(1f),
        green = (baseBg.green * 1.18f).coerceAtMost(1f),
        blue  = (baseBg.blue * 1.18f).coerceAtMost(1f),
        alpha = baseBg.alpha
    )
    return Brush.verticalGradient(listOf(lighter, baseBg))
}

// ─── Main Smart Notes Screen ──────────────────────────────────────────────────

@Composable
fun NotesScreen(
    notes:        List<Note>,
    todos:        List<Todo> = emptyList(),
    initialNoteId: String? = null,
    onSave:       (Note) -> Unit,
    onDelete:     (Note) -> Unit,
    onAddTodo:    (title: String, noteId: String?) -> Unit = { _, _ -> },
    onToggleTodo: (Todo) -> Unit = {},
    onDeleteTodo: (Todo) -> Unit = {},
    onBack:       () -> Unit,
    syncStatus:   String = "offline"
) {
    var editingNote by remember { mutableStateOf<Note?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var handledInitialId by remember { mutableStateOf(false) }
    var openedDirectly by remember { mutableStateOf(false) }

    LaunchedEffect(initialNoteId) {
        if (initialNoteId != null && !handledInitialId) {
            handledInitialId = true
            val found = notes.firstOrNull { it.id == initialNoteId && !it.deleted && !it.isTaskGroup }
            if (found != null) {
                editingNote = found
                openedDirectly = true
            }
        }
    }

    // Active non-deleted, non-taskgroup notes
    val actualNotes = remember(notes) {
        notes.filter { !it.deleted && !it.isTaskGroup }
    }

    // Filter notes by search query
    val filteredNotes = remember(actualNotes, searchQuery) {
        if (searchQuery.isBlank()) actualNotes
        else {
            val q = searchQuery.trim().lowercase()
            actualNotes.filter {
                it.title.lowercase().contains(q) || it.body.lowercase().contains(q)
            }
        }
    }

    val pinnedNotes = remember(filteredNotes) { filteredNotes.filter { it.pinned } }
    val otherNotes  = remember(filteredNotes) { filteredNotes.filter { !it.pinned } }

    val closeEditor = {
        editingNote = null
        if (openedDirectly) {
            openedDirectly = false
            onBack()
        }
    }

    if (editingNote != null) {
        val currentNote = editingNote!!
        val noteTodos = todos.filter { it.noteId == currentNote.id && !it.deleted }
        NoteEditorScreen(
            note           = currentNote,
            todos          = noteTodos,
            onSaveAndClose = { updatedNote ->
                onSave(updatedNote)
                closeEditor()
            },
            onSaveDraft    = { draftNote ->
                onSave(draftNote)
                editingNote = draftNote
            },
            onDelete       = {
                onDelete(currentNote)
                closeEditor()
            },
            onDiscard      = { closeEditor() },
            onAddTodo      = { title -> onAddTodo(title, currentNote.id) },
            onToggleTodo   = onToggleTodo,
            onDeleteTodo   = onDeleteTodo
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E16))
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // ── Top Bar ───────────────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(Color(0xFF14122E), Color(0xFF0E0E16))))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.ArrowBack, "Back", tint = TextDim)
            }

            Spacer(Modifier.width(4.dp))

            // Search Bar
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(19.dp))
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = "Search",
                        tint = TextDim,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 13.5.sp),
                        cursorBrush = SolidColor(AccentViolet),
                        decorationBox = { innerTextField ->
                            if (searchQuery.isEmpty()) {
                                Text("Search notes…", color = TextDim, fontSize = 13.5.sp)
                            }
                            innerTextField()
                        }
                    )
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextDim, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.width(10.dp))

            // New Note Button (+)
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF9D8DF5), Color(0xFF7C6AF7))
                        )
                    )
                    .clickable {
                        editingNote = Note(
                            id = UUID.randomUUID().toString(),
                            title = "",
                            body = "",
                            color = "#1e1e2e",
                            pinned = false
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Add, contentDescription = "New note", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }

        // Sub-bar: Status count & sync chip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val countText = if (searchQuery.isNotBlank()) {
                "${filteredNotes.size} of ${actualNotes.size} notes"
            } else {
                val s = if (actualNotes.size == 1) "note" else "notes"
                "${actualNotes.size} $s"
            }
            Text(
                countText,
                fontSize = 12.sp,
                color = TextDim,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.weight(1f))
            SyncStatusChip(syncStatus = syncStatus)
        }

        WidJettDivider()

        // ── Notes Staggered Grid ──────────────────────────────────────────────
        if (filteredNotes.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(32.dp)
                ) {
                    Text(if (searchQuery.isNotBlank()) "🔍" else "📝", fontSize = 48.sp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (searchQuery.isNotBlank()) "No notes match your search" else "No notes yet",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (searchQuery.isNotBlank()) "Try another keyword or clear search"
                        else "Tap  ＋  in the top bar to create your first sticky note.",
                        color = TextDim,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                // Pinned section
                if (pinnedNotes.isNotEmpty()) {
                    Text(
                        "📌 PINNED",
                        color = TextDim,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 8.dp)
                    )

                    StaggeredNotesLayout(
                        notes = pinnedNotes,
                        todos = todos,
                        onNoteClick = { editingNote = it },
                        onTogglePin = { note ->
                            onSave(note.copy(pinned = !note.pinned, updatedAt = System.currentTimeMillis()))
                        }
                    )

                    if (otherNotes.isNotEmpty()) {
                        Spacer(Modifier.height(18.dp))
                        Text(
                            "OTHERS",
                            color = TextDim,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                        )
                    }
                }

                // Other / Unpinned notes
                if (otherNotes.isNotEmpty()) {
                    StaggeredNotesLayout(
                        notes = otherNotes,
                        todos = todos,
                        onNoteClick = { editingNote = it },
                        onTogglePin = { note ->
                            onSave(note.copy(pinned = !note.pinned, updatedAt = System.currentTimeMillis()))
                        }
                    )
                }

                // Generous bottom spacing so FAB never occludes cards
                Spacer(Modifier.height(88.dp))
            }
        }
    }

    // Floating Action Button for quick 1-thumb note creation
    FloatingActionButton(
        onClick = {
            editingNote = Note(
                id = UUID.randomUUID().toString(),
                title = "",
                body = "",
                color = "#1e1e2e",
                pinned = false
            )
        },
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(20.dp),
        containerColor = Color(0xFF9D8DF5),
        contentColor = Color.White,
        shape = CircleShape,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp)
    ) {
        Icon(Icons.Default.Add, contentDescription = "New note", modifier = Modifier.size(28.dp))
    }
}
}

// ─── 2-Column Staggered Masonry Layout (Glitch-free layout) ────────────────────

@Composable
private fun StaggeredNotesLayout(
    notes: List<Note>,
    todos: List<Todo>,
    onNoteClick: (Note) -> Unit,
    onTogglePin: (Note) -> Unit,
    modifier: Modifier = Modifier
) {
    val col1Notes = remember(notes) { notes.filterIndexed { index, _ -> index % 2 == 0 } }
    val col2Notes = remember(notes) { notes.filterIndexed { index, _ -> index % 2 != 0 } }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Column 1 (Left lane)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            col1Notes.forEach { note ->
                val noteTodos = todos.filter { it.noteId == note.id && !it.deleted }
                SmartNoteCard(
                    note = note,
                    todos = noteTodos,
                    onClick = { onNoteClick(note) },
                    onTogglePin = { onTogglePin(note) }
                )
            }
        }

        // Column 2 (Right lane)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            col2Notes.forEach { note ->
                val noteTodos = todos.filter { it.noteId == note.id && !it.deleted }
                SmartNoteCard(
                    note = note,
                    todos = noteTodos,
                    onClick = { onNoteClick(note) },
                    onTogglePin = { onTogglePin(note) }
                )
            }
        }
    }
}

// ─── Individual Smart Note Card (Google Keep card aesthetics) ─────────────────

@Composable
private fun SmartNoteCard(
    note: Note,
    todos: List<Todo>,
    onClick: () -> Unit,
    onTogglePin: () -> Unit
) {
    val palette = remember(note.color) { getPaletteItem(note.color) }
    val gradient = remember(palette.bg) { noteCardGradient(palette.bg) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(gradient)
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header: Pinned icon & Due date badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!note.dueDate.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.35f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "🗓️ ${note.dueDate}",
                            color = palette.fg.copy(alpha = 0.9f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                if (note.pinned) {
                    Text(
                        "📌",
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onTogglePin
                            )
                    )
                }
            }

            if (!note.dueDate.isNullOrBlank() || note.pinned) {
                Spacer(Modifier.height(6.dp))
            }

            // Title
            if (note.title.isNotBlank()) {
                Text(
                    text = note.title,
                    color = palette.fg,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Body
            if (note.body.isNotBlank()) {
                if (note.title.isNotBlank()) Spacer(Modifier.height(4.dp))
                Text(
                    text = note.body,
                    color = palette.fg.copy(alpha = 0.82f),
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    maxLines = 7,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Contextual tasks summary
            if (todos.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                val doneCount = todos.count { it.done }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        "☑  $doneCount/${todos.size} tasks",
                        color = palette.fg.copy(alpha = 0.9f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (note.title.isBlank() && note.body.isBlank() && todos.isEmpty()) {
                Text(
                    "(empty note)",
                    color = palette.fg.copy(alpha = 0.4f),
                    fontSize = 12.sp,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                )
            }
        }
    }
}

// ─── Full-screen Note Editor (Matching PC NoteEditDialog) ─────────────────────

@Composable
private fun NoteEditorScreen(
    note:           Note,
    todos:          List<Todo>,
    onSaveAndClose: (Note) -> Unit,
    onSaveDraft:    (Note) -> Unit,
    onDelete:       () -> Unit,
    onDiscard:      () -> Unit,
    onAddTodo:      (String) -> Unit,
    onToggleTodo:   (Todo) -> Unit,
    onDeleteTodo:   (Todo) -> Unit
) {
    val context = LocalContext.current
    var title    by remember { mutableStateOf(note.title) }
    var body     by remember { mutableStateOf(note.body) }
    var colorHex by remember { mutableStateOf(note.color.ifBlank { "#1e1e2e" }) }
    var pinned   by remember { mutableStateOf(note.pinned) }
    var dueDate  by remember { mutableStateOf(note.dueDate) }
    var newTaskText by remember { mutableStateOf("") }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val palette = remember(colorHex) { getPaletteItem(colorHex) }
    val gradient = remember(palette.bg) {
        Brush.verticalGradient(
            listOf(
                Color(
                    (palette.bg.red * 1.25f).coerceAtMost(1f),
                    (palette.bg.green * 1.25f).coerceAtMost(1f),
                    (palette.bg.blue * 1.25f).coerceAtMost(1f)
                ),
                palette.bg,
                Color(0xFF0E0E16)
            )
        )
    }

    // Android DatePickerDialog
    val calendar = Calendar.getInstance()
    val datePickerDialog = remember {
        DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                dueDate = "%04d-%02d-%02d".format(year, month + 1, dayOfMonth)
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    val saveAndClose = {
        val trimmedTitle = title.trim()
        val trimmedBody  = body.trim()
        if (trimmedTitle.isNotBlank() || trimmedBody.isNotBlank() || todos.isNotEmpty() || dueDate != null) {
            onSaveAndClose(
                note.copy(
                    title     = trimmedTitle,
                    body      = trimmedBody,
                    color     = colorHex,
                    pinned    = pinned,
                    dueDate   = dueDate,
                    updatedAt = System.currentTimeMillis()
                )
            )
        } else {
            onDiscard()
        }
    }

    BackHandler {
        saveAndClose()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(gradient)
            .statusBarsPadding()
    ) {
        // ── Header Actions ───────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = saveAndClose, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back and Save", tint = palette.fg)
            }

            Spacer(Modifier.weight(1f))

            // Pin Button
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (pinned) Color(0xFF5DD6B5).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
                    .border(
                        1.dp,
                        if (pinned) Color(0xFF5DD6B5).copy(alpha = 0.8f) else Color.White.copy(alpha = 0.15f),
                        RoundedCornerShape(8.dp)
                    )
                    .clickable { pinned = !pinned }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (pinned) "📌 Pinned" else "📌 Pin",
                        color = if (pinned) Color(0xFF5DD6B5) else palette.fg.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        fontWeight = if (pinned) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            // Date Button
            if (dueDate != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF9D8DF5).copy(alpha = 0.25f))
                        .border(1.dp, Color(0xFF9D8DF5).copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                        .clickable { datePickerDialog.show() }
                        .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "🗓️ $dueDate",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(2.dp))
                        IconButton(
                            onClick = { dueDate = null },
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Clear date", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(13.dp))
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                        .clickable { datePickerDialog.show() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "🗓️ Date",
                        color = palette.fg.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            // Save Button
            Button(
                onClick = saveAndClose,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9D8DF5)),
                shape  = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text("Save", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        Divider(color = Color.White.copy(alpha = 0.1f), thickness = 1.dp)

        // ── Scrollable Note Body & Tasks ──────────────────────────────────────
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            // Title Input
            BasicTextField(
                value = title,
                onValueChange = { title = it },
                textStyle = TextStyle(
                    color = palette.fg,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                ),
                cursorBrush = SolidColor(Color(0xFF9D8DF5)),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { innerTextField ->
                    if (title.isEmpty()) {
                        Text("Title", color = palette.fg.copy(alpha = 0.35f), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    innerTextField()
                }
            )

            Spacer(Modifier.height(14.dp))

            // Body Input
            BasicTextField(
                value = body,
                onValueChange = { body = it },
                textStyle = TextStyle(
                    color = palette.fg.copy(alpha = 0.9f),
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                ),
                cursorBrush = SolidColor(Color(0xFF9D8DF5)),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 120.dp),
                decorationBox = { innerTextField ->
                    if (body.isEmpty()) {
                        Text("Take a note…", color = palette.fg.copy(alpha = 0.35f), fontSize = 15.sp)
                    }
                    innerTextField()
                }
            )

            Spacer(Modifier.height(20.dp))

            // ── Contextual Tasks (Google Keep / PC smartnotes task list) ───────
            Divider(color = Color.White.copy(alpha = 0.12f), thickness = 1.dp)
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "TASKS",
                    color = palette.fg.copy(alpha = 0.7f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                if (todos.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "(${todos.count { it.done }}/${todos.size})",
                        color = Color(0xFF5DD6B5),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // List existing tasks
            todos.forEach { todo ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onToggleTodo(todo) }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (todo.done) Icons.Default.CheckCircle else Icons.Outlined.Circle,
                        contentDescription = "Toggle",
                        tint = if (todo.done) Color(0xFF5DD6B5) else palette.fg.copy(alpha = 0.45f),
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = todo.title,
                        color = if (todo.done) palette.fg.copy(alpha = 0.4f) else palette.fg,
                        fontSize = 14.sp,
                        textDecoration = if (todo.done) TextDecoration.LineThrough else TextDecoration.None,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onDeleteTodo(todo) },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Delete task",
                            tint = palette.fg.copy(alpha = 0.4f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // Add task input line
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.25f))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val submitTask = {
                    if (newTaskText.isNotBlank()) {
                        val text = newTaskText.trim()
                        newTaskText = ""
                        // Persist note draft without closing editor
                        onSaveDraft(
                            note.copy(
                                title     = title.trim(),
                                body      = body.trim(),
                                color     = colorHex,
                                pinned    = pinned,
                                dueDate   = dueDate,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                        onAddTodo(text)
                    }
                }
                BasicTextField(
                    value = newTaskText,
                    onValueChange = { newTaskText = it },
                    textStyle = TextStyle(color = Color.White, fontSize = 13.5.sp),
                    cursorBrush = SolidColor(Color(0xFF9D8DF5)),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { submitTask() }
                    ),
                    modifier = Modifier.weight(1f),
                    decorationBox = { innerTextField ->
                        if (newTaskText.isEmpty()) {
                            Text("+ Add a task (press Enter to add)", color = palette.fg.copy(alpha = 0.4f), fontSize = 13.5.sp)
                        }
                        innerTextField()
                    }
                )
                if (newTaskText.isNotBlank()) {
                    TextButton(
                        onClick = submitTask,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Add", color = Color(0xFF9D8DF5), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }

        // ── Bottom Section: Color Palette & Delete Button ─────────────────────
        Divider(color = Color.White.copy(alpha = 0.1f), thickness = 1.dp)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.4f))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // Swatches Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Color:", color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(end = 4.dp))

                NOTE_PALETTE.forEach { item ->
                    val isSelected = item.hex.equals(colorHex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(item.bg)
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.25f),
                                shape = CircleShape
                            )
                            .clickable { colorHex = item.hex },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Delete Note button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { showDeleteDialog = true },
                    border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRed),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete Note", fontSize = 12.sp)
                }

                Spacer(Modifier.weight(1f))

                // Timestamp
                val dateStr = remember(note.updatedAt) {
                    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(note.updatedAt))
                }
                Text("Edited $dateStr", color = TextDim, fontSize = 11.sp)
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete note?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text("This will remove this sticky note and sync the deletion with your PC.", color = TextDim) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onDelete()
                }) {
                    Text("Delete", color = DangerRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel", color = TextDim)
                }
            },
            containerColor = Color(0xFF1E1E2E)
        )
    }
}
