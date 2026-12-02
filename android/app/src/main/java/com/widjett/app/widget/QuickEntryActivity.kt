package com.widjett.app.widget

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.widjett.app.data.SyncWorker
import com.widjett.app.data.WidJettApp
import com.widjett.app.data.models.Note
import com.widjett.app.data.models.Todo
import com.widjett.app.ui.screens.NOTE_PALETTE
import com.widjett.app.ui.screens.getPaletteItem
import com.widjett.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Translucent floating overlay launched from home screen widgets so users can
 * add to-dos or type/edit notes right over their phone desktop without entering the full app.
 */
class QuickEntryActivity : ComponentActivity() {

    private var modeState by mutableStateOf(MODE_TODO)
    private var noteIdState by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readExtras(intent)

        setContent {
            WidJettTheme {
                QuickEntryOverlay(
                    mode = modeState,
                    editNoteId = noteIdState,
                    onDismiss = { finish() },
                    onSaveTodo = { title, groupId, keepOpen ->
                        saveTodo(title, groupId, keepOpen)
                    },
                    onSaveNote = { existingNote, title, body, colorHex, pinned ->
                        saveNote(existingNote, title, body, colorHex, pinned)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readExtras(intent)
    }

    private fun readExtras(intent: Intent?) {
        modeState = intent?.getStringExtra(EXTRA_MODE) ?: MODE_TODO
        noteIdState = intent?.getStringExtra(EXTRA_NOTE_ID)
    }

    private fun saveTodo(title: String, groupId: String?, keepOpen: Boolean) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val db = WidJettApp.getDatabase(applicationContext)
                db.todoDao().upsert(
                    Todo(
                        uuid = UUID.randomUUID().toString(),
                        title = clean,
                        noteId = groupId,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            WidgetUpdater.refreshAll(applicationContext)
            SyncWorker.runOnce(applicationContext)
            if (keepOpen) {
                Toast.makeText(this@QuickEntryActivity, "Added: $clean", Toast.LENGTH_SHORT).show()
            } else {
                finish()
            }
        }
    }

    private fun saveNote(
        existingNote: Note?,
        title: String,
        body: String,
        colorHex: String,
        pinned: Boolean
    ) {
        val cleanTitle = title.trim()
        val cleanBody = body.trimEnd()
        if (cleanTitle.isEmpty() && cleanBody.isBlank()) {
            finish()
            return
        }
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                val db = WidJettApp.getDatabase(applicationContext)
                val now = System.currentTimeMillis()
                val note = existingNote?.copy(
                    title = cleanTitle,
                    body = cleanBody,
                    color = colorHex,
                    pinned = pinned,
                    deleted = false,
                    updatedAt = now
                ) ?: Note(
                    id = UUID.randomUUID().toString(),
                    title = cleanTitle,
                    body = cleanBody,
                    color = colorHex,
                    pinned = pinned,
                    updatedAt = now
                )
                db.noteDao().upsert(note)
            }
            WidgetUpdater.refreshAll(applicationContext)
            SyncWorker.runOnce(applicationContext)
            finish()
        }
    }

    companion object {
        const val EXTRA_MODE = "quick_mode"
        const val EXTRA_NOTE_ID = "quick_note_id"
        const val MODE_TODO = "todo"
        const val MODE_NOTE = "note"

        fun createTodoIntent(context: Context): Intent =
            Intent(context, QuickEntryActivity::class.java).apply {
                putExtra(EXTRA_MODE, MODE_TODO)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }

        fun createNoteIntent(context: Context, noteId: String? = null): Intent =
            Intent(context, QuickEntryActivity::class.java).apply {
                putExtra(EXTRA_MODE, MODE_NOTE)
                if (!noteId.isNullOrBlank()) putExtra(EXTRA_NOTE_ID, noteId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
    }
}

@Composable
private fun QuickEntryOverlay(
    mode: String,
    editNoteId: String?,
    onDismiss: () -> Unit,
    onSaveTodo: (title: String, groupId: String?, keepOpen: Boolean) -> Unit,
    onSaveNote: (existingNote: Note?, title: String, body: String, colorHex: String, pinned: Boolean) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) { /* consume clicks inside card */ },
            shape = RoundedCornerShape(22.dp),
            color = CardBg,
            tonalElevation = 8.dp,
            shadowElevation = 18.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor)
        ) {
            if (mode == QuickEntryActivity.MODE_NOTE) {
                QuickNoteForm(
                    editNoteId = editNoteId,
                    context = context,
                    onDismiss = onDismiss,
                    onSave = onSaveNote
                )
            } else {
                QuickTodoForm(
                    context = context,
                    onDismiss = onDismiss,
                    onSave = onSaveTodo
                )
            }
        }
    }
}

@Composable
private fun QuickTodoForm(
    context: Context,
    onDismiss: () -> Unit,
    onSave: (title: String, groupId: String?, keepOpen: Boolean) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var selectedGroupId by remember { mutableStateOf<String?>(null) }
    var groups by remember { mutableStateOf<List<Note>>(emptyList()) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        groups = withContext(Dispatchers.IO) {
            val db = WidJettApp.getDatabase(context)
            val todos = db.todoDao().getAll()
            val linkedIds = todos.filter { !it.deleted && it.noteId != null }.mapNotNull { it.noteId }.toSet()
            db.noteDao().getAll().filter {
                !it.deleted && !it.hideInTodo && (it.isTaskGroup || it.id in linkedIds)
            }
        }
        delay(80)
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "📝  Quick Add To-Do",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = TextDim)
            }
        }

        if (groups.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    val selected = selectedGroupId == null
                    FilterChip(
                        selected = selected,
                        onClick = { selectedGroupId = null },
                        label = { Text("Global", fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentViolet.copy(alpha = 0.25f),
                            selectedLabelColor = AccentViolet
                        )
                    )
                }
                items(groups, key = { it.id }) { grp ->
                    val selected = selectedGroupId == grp.id
                    FilterChip(
                        selected = selected,
                        onClick = { selectedGroupId = grp.id },
                        label = { Text(grp.title.ifBlank { "Group" }, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentViolet.copy(alpha = 0.25f),
                            selectedLabelColor = AccentViolet
                        )
                    )
                }
            }
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            placeholder = { Text("What needs to be done?", color = TextDim) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (title.isNotBlank()) onSave(title, selectedGroupId, false)
                }
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedBorderColor = AccentViolet,
                unfocusedBorderColor = SurfaceBorder,
                cursorColor = AccentViolet,
                focusedContainerColor = Color(0xFF1A1A28),
                unfocusedContainerColor = Color(0xFF1A1A28)
            ),
            shape = RoundedCornerShape(14.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(title, selectedGroupId, true)
                        title = ""
                    }
                },
                enabled = title.isNotBlank()
            ) {
                Text("+ Add More", color = AccentTeal, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { onSave(title, selectedGroupId, false) },
                enabled = title.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentViolet)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save", fontWeight = FontWeight.Bold, color = Color(0xFF0E0E16))
            }
        }
    }
}

@Composable
private fun QuickNoteForm(
    editNoteId: String?,
    context: Context,
    onDismiss: () -> Unit,
    onSave: (existingNote: Note?, title: String, body: String, colorHex: String, pinned: Boolean) -> Unit
) {
    var loadedNote by remember { mutableStateOf<Note?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var colorHex by remember { mutableStateOf(NOTE_PALETTE[0].hex) }
    var pinned by remember { mutableStateOf(false) }
    var ready by remember(editNoteId) { mutableStateOf(editNoteId == null) }
    val bodyFocus = remember { FocusRequester() }

    LaunchedEffect(editNoteId) {
        if (!editNoteId.isNullOrBlank()) {
            val found = withContext(Dispatchers.IO) {
                WidJettApp.getDatabase(context).noteDao().getAll()
                    .firstOrNull { it.id == editNoteId && !it.deleted }
            }
            if (found != null) {
                loadedNote = found
                title = found.title
                body = found.body
                colorHex = found.color
                pinned = found.pinned
            }
            ready = true
        }
        delay(80)
        runCatching { bodyFocus.requestFocus() }
    }

    val palette = getPaletteItem(colorHex)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.bg.copy(alpha = 0.96f))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (loadedNote != null) "📒  Edit Note" else "📒  Quick Note",
                color = palette.fg,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { pinned = !pinned },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = "Pin Note",
                    tint = if (pinned) AccentTeal else TextDim
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = TextDim)
            }
        }

        // Color swatches
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(NOTE_PALETTE) { item ->
                val selected = item.hex.equals(colorHex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(item.bg)
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) AccentTeal else Color.White.copy(alpha = 0.25f),
                            shape = CircleShape
                        )
                        .clickable { colorHex = item.hex }
                )
            }
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Title (optional)", color = palette.fg.copy(alpha = 0.45f)) },
            singleLine = true,
            textStyle = TextStyle(color = palette.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.fg,
                unfocusedTextColor = palette.fg,
                focusedBorderColor = AccentTeal,
                unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                cursorColor = AccentTeal,
                focusedContainerColor = Color.Black.copy(alpha = 0.18f),
                unfocusedContainerColor = Color.Black.copy(alpha = 0.14f)
            ),
            shape = RoundedCornerShape(12.dp)
        )

        OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 220.dp)
                .focusRequester(bodyFocus),
            placeholder = { Text("Type your note right here...", color = palette.fg.copy(alpha = 0.45f)) },
            textStyle = TextStyle(color = palette.fg, fontSize = 14.sp),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.fg,
                unfocusedTextColor = palette.fg,
                focusedBorderColor = AccentTeal,
                unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                cursorColor = AccentTeal,
                focusedContainerColor = Color.Black.copy(alpha = 0.18f),
                unfocusedContainerColor = Color.Black.copy(alpha = 0.14f)
            ),
            shape = RoundedCornerShape(12.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextDim)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { onSave(loadedNote, title, body, colorHex, pinned) },
                enabled = ready && (title.isNotBlank() || body.isNotBlank()),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentTeal)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF0E0E16))
                Spacer(Modifier.width(6.dp))
                Text("Save Note", fontWeight = FontWeight.Bold, color = Color(0xFF0E0E16))
            }
        }
    }
}
