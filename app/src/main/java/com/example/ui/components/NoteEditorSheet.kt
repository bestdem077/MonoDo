package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.NoteEntity
import com.example.data.model.NoteLink
import com.example.data.model.NoteLinkValidator
import com.example.ui.theme.CategoryTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MonoDoThemeTokens
import com.example.ui.util.HapticFeedbackHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorSheet(
    sheetState: SheetState,
    noteToEdit: NoteEntity? = null,
    onDismiss: () -> Unit,
    onSaveNote: (title: String, content: String, category: String, isPinned: Boolean, links: List<NoteLink>) -> Unit,
    onDeleteNote: ((NoteEntity) -> Unit)? = null,
    onConvertToTask: ((NoteEntity) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = MonoDoThemeTokens.colors
    val context = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    var title by remember(noteToEdit?.id) { mutableStateOf(noteToEdit?.title ?: "") }
    var content by remember(noteToEdit?.id) { mutableStateOf(noteToEdit?.content ?: "") }
    var selectedCategory by remember(noteToEdit?.id) { mutableStateOf(noteToEdit?.category ?: "Personal") }
    var isPinned by remember(noteToEdit?.id) { mutableStateOf(noteToEdit?.isPinned ?: false) }
    val links = remember(noteToEdit?.id) {
        mutableStateListOf<NoteLink>().apply {
            noteToEdit?.links?.let { addAll(it) }
        }
    }

    var isAddingLink by remember(noteToEdit?.id) { mutableStateOf(false) }
    var draftUrl by remember { mutableStateOf("") }
    var draftLabel by remember { mutableStateOf("") }
    var linkError by remember { mutableStateOf<String?>(null) }

    val categories = listOf("Work", "Personal", "Health", "Focus", "Ideas", "General")

    val wordCount = if (content.isBlank()) 0 else content.trim().split("\\s+".toRegex()).size
    val charCount = content.length
    val canSave = title.isNotBlank() || content.isNotBlank() || links.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 8.dp)
                    .width(34.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.softBorder)
            )
        },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 24.dp)
        ) {
            // Swiss Editorial Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (noteToEdit != null) "Edit Note" else "New Note",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.primaryInk,
                    fontWeight = FontWeight.Bold
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (noteToEdit != null && onConvertToTask != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.canvas)
                                .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                                .clickable {
                                    HapticFeedbackHelper.performTaskCreationHaptic(view, haptic)
                                    onConvertToTask(
                                        noteToEdit.copy(
                                            title = title,
                                            content = content,
                                            category = selectedCategory,
                                            links = links.toList()
                                        )
                                    )
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("note_convert_to_task_btn")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.AddTask,
                                    contentDescription = "Convert to Task",
                                    tint = colors.accent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "To Task",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.primaryInk,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }

                    if (noteToEdit != null && onDeleteNote != null) {
                        IconButton(
                            onClick = {
                                HapticFeedbackHelper.performDeleteHaptic(view, haptic)
                                onDeleteNote(noteToEdit)
                                onDismiss()
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete Note",
                                tint = colors.danger
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = colors.secondaryInk
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Unified Swiss Paper Writing Surface (Title + Body)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.canvas)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                BasicTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium.copy(
                        color = colors.primaryInk,
                        fontWeight = FontWeight.SemiBold
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    decorationBox = { inner ->
                        if (title.isEmpty()) {
                            Text(
                                text = "Note title...",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.mutedInk,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        inner()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_title_input")
                )

                HorizontalDivider(
                    color = colors.border,
                    thickness = 1.dp,
                    modifier = Modifier.padding(vertical = 10.dp)
                )

                BasicTextField(
                    value = content,
                    onValueChange = { content = it },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = colors.primaryInk,
                        lineHeight = 22.sp
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    minLines = 5,
                    maxLines = 12,
                    decorationBox = { inner ->
                        if (content.isEmpty()) {
                            Text(
                                text = "Write thoughts, checklists, meeting notes, or reference ideas...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.mutedInk
                            )
                        }
                        inner()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_content_input")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "$wordCount words · $charCount chars",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = colors.secondaryInk,
                    fontSize = 10.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Dedicated Links Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.canvas)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (links.isEmpty()) "LINKS" else "LINKS (${links.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.secondaryInk,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            fontSize = 10.sp
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                            .clickable {
                                isAddingLink = !isAddingLink
                                linkError = null
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("note_add_link_toggle")
                    ) {
                        Icon(
                            imageVector = if (isAddingLink) Icons.Default.Close else Icons.Default.Add,
                            contentDescription = "Add Link",
                            tint = colors.accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isAddingLink) "Close" else "Add Link",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primaryInk,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        )
                    }
                }

                AnimatedVisibility(visible = isAddingLink) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        CompactFormTextField(
                            value = draftUrl,
                            onValueChange = {
                                draftUrl = it
                                linkError = null
                            },
                            placeholder = "Paste link (e.g. https://github.com/...)",
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("note_link_url_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CompactFormTextField(
                                value = draftLabel,
                                onValueChange = { draftLabel = it },
                                placeholder = "Label (optional)",
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("note_link_label_input")
                            )
                            Button(
                                onClick = {
                                    val normalized = NoteLinkValidator.normalizeAndValidate(draftUrl)
                                    if (normalized == null) {
                                        linkError = "Enter a valid web link (http:// or https://)."
                                    } else {
                                        links.add(
                                            NoteLink(
                                                label = draftLabel.trim(),
                                                url = normalized
                                            )
                                        )
                                        draftUrl = ""
                                        draftLabel = ""
                                        linkError = null
                                        isAddingLink = false
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.primaryInk,
                                    contentColor = colors.canvas
                                ),
                                modifier = Modifier
                                    .height(44.dp)
                                    .testTag("note_link_save_btn")
                            ) {
                                Text("Add", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (!linkError.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = linkError!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.danger
                            )
                        }
                    }
                }

                if (links.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        links.forEachIndexed { idx, link ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                    .clickable {
                                        openValidatedNoteLink(context, link.url)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("note_editor_link_row_$idx"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Open link",
                                    tint = colors.accent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = NoteLinkValidator.displayLabel(link),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.primaryInk,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = link.url,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = colors.secondaryInk,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Note Link", link.url))
                                        Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy link",
                                        tint = colors.secondaryInk,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { links.removeAt(idx) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Remove link",
                                        tint = colors.secondaryInk,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                } else if (!isAddingLink) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Attach articles, docs, videos, or reference links to open in 1 tap.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondaryInk
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Calm Swiss Monochrome Category Row
            Text(
                text = "CATEGORY",
                style = MaterialTheme.typography.labelSmall,
                color = colors.secondaryInk,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                categories.forEach { cat ->
                    val isSelected = cat.equals(selectedCategory, ignoreCase = true)
                    val style = CategoryTheme.getStyle(cat, colors.isDark)

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (isSelected) colors.primaryInk else colors.canvas)
                            .border(
                                1.dp,
                                if (isSelected) colors.primaryInk else colors.border,
                                RoundedCornerShape(18.dp)
                            )
                            .clickable {
                                HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                selectedCategory = cat
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                            .testTag("note_category_${cat.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) colors.canvas else style.accentColor)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = cat,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) colors.canvas else colors.primaryInk,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Pin Toggle Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.canvas)
                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = "Pin Note",
                        tint = if (isPinned) colors.accent else colors.secondaryInk,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Pin note to top",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.primaryInk,
                        fontWeight = FontWeight.Medium
                    )
                }

                Switch(
                    checked = isPinned,
                    onCheckedChange = { isPinned = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = colors.accent,
                        uncheckedThumbColor = colors.secondaryInk,
                        uncheckedTrackColor = colors.tileBg
                    )
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = {
                    if (canSave) {
                        HapticFeedbackHelper.performTaskCreationHaptic(view, haptic)
                        onSaveNote(title, content, selectedCategory, isPinned, links.toList())
                        onDismiss()
                    }
                },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_note_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = Color.White,
                    disabledContainerColor = colors.softBorder,
                    disabledContentColor = colors.secondaryInk
                )
            ) {
                Text(
                    text = if (noteToEdit != null) "Save Changes" else "Save Note",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

fun openValidatedNoteLink(context: Context, rawUrl: String) {
    val safeUrl = NoteLinkValidator.normalizeAndValidate(rawUrl)
    if (safeUrl == null) {
        Toast.makeText(context, "Invalid link URL", Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "No browser app found to open link", Toast.LENGTH_SHORT).show()
    }
}
