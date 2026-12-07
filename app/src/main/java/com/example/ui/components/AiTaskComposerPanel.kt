package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.core.content.ContextCompat
import com.example.data.ai.AiAssistantSettings
import com.example.data.ai.AiCatalog
import com.example.data.ai.AiTaskDraft
import com.example.data.ai.AiTaskGenerationState
import com.example.data.ai.VoiceDictationState
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRecurrence
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MonoDoThemeTokens
import com.example.ui.util.HapticFeedbackHelper
import com.example.ui.util.LocalDayUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Swiss Paper AI Task Composer & Multi-Task Preview Checklist embedded inside CreateTaskSheet.
 * Supports natural text prompts (English / Hindi / Hinglish) + Deepgram Nova-3 Realtime Voice Dictation.
 * User taps Stop to review/edit transcript, then taps Generate Tasks, reviews checklist, and confirms.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiTaskComposerPanel(
    aiSettings: AiAssistantSettings,
    promptText: String,
    generationState: AiTaskGenerationState,
    voiceState: VoiceDictationState,
    onPromptChange: (String) -> Unit,
    onStartVoiceDictation: () -> Unit,
    onStopVoiceDictation: () -> Unit,
    onClearVoiceError: () -> Unit,
    onGenerateTasks: () -> Unit,
    onToggleDraft: (String) -> Unit,
    onRemoveDraft: (String) -> Unit,
    onLoadDraftIntoManualForm: (AiTaskDraft) -> Unit,
    onCommitSelectedDrafts: () -> Unit,
    onResetGeneration: () -> Unit,
    onOpenAiSettings: (initialTab: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MonoDoThemeTokens.colors
    val context = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    val activeProvider = aiSettings.activeProvider
    val activeConfig = aiSettings.configFor(activeProvider)
    val isAiReady = aiSettings.isActiveProviderReady()
    val isVoiceReady = aiSettings.isDeepgramReady()
    val isListening = voiceState is VoiceDictationState.Listening
    val isConnectingVoice = voiceState is VoiceDictationState.Connecting
    val isGenerating = generationState is AiTaskGenerationState.Generating

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onStartVoiceDictation()
        } else {
            Toast.makeText(
                context,
                "Microphone permission is required for Deepgram voice dictation.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun triggerVoiceToggle() {
        HapticFeedbackHelper.performSelectionHaptic(view, haptic)
        if (isListening || isConnectingVoice) {
            onStopVoiceDictation()
            return
        }
        if (!isVoiceReady) {
            onOpenAiSettings(1)
            return
        }
        val hasAudioPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasAudioPerm) {
            onStartVoiceDictation()
        } else {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Active Provider Status Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(colors.canvas)
                .border(1.dp, colors.border, RoundedCornerShape(11.dp))
                .clickable { onOpenAiSettings(0) }
                .padding(horizontal = 12.dp, vertical = 9.dp)
                .testTag("ai_composer_provider_bar"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isAiReady) colors.accent else Color(0xFFD97706))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAiReady) {
                            "${activeProvider.shortName} · ${activeConfig.modelId}"
                        } else {
                            "AI Provider Not Configured"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primaryInk,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isVoiceReady) {
                            "Voice: Deepgram Nova-3 · ${AiCatalog.deepgramLanguageLabelFor(aiSettings.deepgram.languageCode)}"
                        } else {
                            "Tap to add Gemini, OpenRouter, Custom or Deepgram key"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondaryInk,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Configure AI & Voice",
                    tint = colors.accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isAiReady) "Setup" else "Configure",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Prompt Input Card + Mic Control Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.canvas)
                .border(
                    width = if (isListening) 1.5.dp else 1.dp,
                    color = if (isListening) Color(0xFFDC2626) else colors.border,
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(14.dp)
        ) {
            BasicTextField(
                value = promptText,
                onValueChange = {
                    onPromptChange(it)
                    if (voiceState is VoiceDictationState.Error) onClearVoiceError()
                },
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = colors.primaryInk,
                    fontSize = 14.5.sp,
                    lineHeight = 20.sp
                ),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 84.dp, max = 180.dp)
                    .testTag("ai_prompt_input"),
                decorationBox = { inner ->
                    Box {
                        if (promptText.isEmpty()) {
                            Text(
                                text = "Describe your tasks naturally in English, Hindi, or Hinglish...\n\ne.g. \"Aaj shaam 6 baje video edit finish karna hai high priority, aur kal subah 9 baje thumbnail design with reminder\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.mutedInk,
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                        }
                        inner()
                    }
                }
            )

            // Live Interim Transcript Strip (shown while Deepgram Nova-3 is streaming live words)
            if (voiceState is VoiceDictationState.Listening && voiceState.interimTranscript.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.accentSoft)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = voiceState.interimTranscript,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accent,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Bottom Composer Toolbar: Mic / Stop button + Clear
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            when {
                                isListening -> Color(0xFFDC2626)
                                isConnectingVoice -> colors.accentSoft
                                else -> colors.surface
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                isListening -> Color(0xFFDC2626)
                                isConnectingVoice -> colors.accentBorder
                                else -> colors.border
                            },
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { triggerVoiceToggle() }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("ai_voice_mic_btn"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        isConnectingVoice -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = colors.accent
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Connecting mic...",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        isListening -> {
                            val secs = (voiceState as VoiceDictationState.Listening).elapsedSeconds
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "Stop dictation",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = String.format(Locale.US, "Stop · %02d:%02d", secs / 60, secs % 60),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Dictate tasks with Deepgram",
                                tint = if (isVoiceReady) colors.accent else colors.secondaryInk,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isVoiceReady) "Dictate" else "Setup Mic",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.primaryInk,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (promptText.isNotBlank() && !isListening) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondaryInk,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onPromptChange("")
                                onResetGeneration()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Voice Error Banner
        if (voiceState is VoiceDictationState.Error) {
            AiErrorBanner(
                message = voiceState.message,
                actionLabel = if (!isVoiceReady) "Setup Voice" else null,
                onAction = { onOpenAiSettings(1) }
            )
        }

        // Generation Error Banner
        if (generationState is AiTaskGenerationState.Error) {
            AiErrorBanner(
                message = generationState.message,
                actionLabel = if (!isAiReady) "Setup AI" else null,
                onAction = { onOpenAiSettings(0) }
            )
        }

        // Generate Tasks Primary Action (shown in Idle / Error / Generating, or as Regenerate)
        if (generationState !is AiTaskGenerationState.Preview) {
            Button(
                onClick = {
                    HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                    if (!isAiReady) {
                        onOpenAiSettings(0)
                    } else {
                        onGenerateTasks()
                    }
                },
                enabled = !isGenerating && (!isAiReady || promptText.isNotBlank()),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("ai_generate_tasks_btn"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = Color.White,
                    disabledContainerColor = colors.tileBg,
                    disabledContentColor = colors.mutedInk
                )
            ) {
                if (isGenerating) {
                    val gen = generationState as AiTaskGenerationState.Generating
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Structuring with ${gen.providerName}...",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isAiReady) "Generate Tasks" else "Configure AI Provider",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // ==================== QUICK PREVIEW CHECKLIST ====================
        if (generationState is AiTaskGenerationState.Preview) {
            val drafts = generationState.drafts
            val selectedCount = drafts.count { it.isSelected }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PREVIEW (${selectedCount}/${drafts.size} SELECTED)",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.secondaryInk,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        fontSize = 10.5.sp
                    )
                    if (generationState.assistantSummary.isNotBlank()) {
                        Text(
                            text = generationState.assistantSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryInk,
                            fontSize = 12.sp
                        )
                    }
                }
                Text(
                    text = "Regenerate",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onGenerateTasks() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                drafts.forEach { draft ->
                    AiTaskDraftPreviewCard(
                        draft = draft,
                        onToggle = {
                            HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                            onToggleDraft(draft.draftId)
                        },
                        onEditInForm = {
                            HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                            onLoadDraftIntoManualForm(draft)
                        },
                        onRemove = { onRemoveDraft(draft.draftId) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    HapticFeedbackHelper.performTaskCreationHaptic(view, haptic)
                    onCommitSelectedDrafts()
                },
                enabled = selectedCount > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("ai_commit_drafts_btn"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = Color.White,
                    disabledContainerColor = colors.tileBg,
                    disabledContentColor = colors.mutedInk
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = if (selectedCount == 1) "Add 1 Selected Task" else "Add $selectedCount Selected Tasks",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiTaskDraftPreviewCard(
    draft: AiTaskDraft,
    onToggle: () -> Unit,
    onEditInForm: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = MonoDoThemeTokens.colors
    val dueLabel = draft.dueDateMillis?.let { formatAiPreviewDate(it) }
    val reminderLabel = draft.reminderAtMillis?.let { formatAiPreviewTime(it) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(if (draft.isSelected) colors.canvas else colors.canvas.copy(alpha = 0.55f))
            .border(
                width = if (draft.isSelected) 1.2.dp else 1.dp,
                color = if (draft.isSelected) colors.accentBorder else colors.border,
                shape = RoundedCornerShape(13.dp)
            )
            .clickable(onClick = onToggle)
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            // Checkbox
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (draft.isSelected) colors.accent else colors.surface)
                    .border(
                        1.2.dp,
                        if (draft.isSelected) colors.accent else colors.softBorder,
                        RoundedCornerShape(6.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (draft.isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = draft.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (draft.isSelected) colors.primaryInk else colors.mutedInk,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 19.sp
                )
                if (draft.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = draft.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryInk,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(7.dp))

                // Monochrome Swiss Paper Metadata Chips
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    AiMetaTag(text = draft.category)
                    AiMetaTag(
                        text = when (draft.priority) {
                            TaskPriority.LOW -> "• Low"
                            TaskPriority.MEDIUM -> "•• Medium"
                            TaskPriority.HIGH -> "••• High"
                        },
                        emphasized = draft.priority == TaskPriority.HIGH
                    )
                    if (dueLabel != null) {
                        AiMetaTag(icon = Icons.Default.CalendarToday, text = dueLabel)
                    }
                    if (reminderLabel != null) {
                        AiMetaTag(
                            icon = Icons.Default.Alarm,
                            text = reminderLabel,
                            accent = true
                        )
                    }
                    if (draft.recurrence != TaskRecurrence.NONE) {
                        AiMetaTag(
                            icon = Icons.Default.Repeat,
                            text = draft.recurrence.name.lowercase().replaceFirstChar { it.uppercase() }
                        )
                    }
                }

                // Subtasks preview
                if (draft.subtasks.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(7.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        draft.subtasks.forEach { step ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(colors.secondaryInk)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = step,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryInk,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                }
            }

            // Edit in Manual Form + Remove buttons
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(
                    onClick = onEditInForm,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit task in manual form",
                        tint = colors.secondaryInk,
                        modifier = Modifier.size(15.dp)
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Discard draft",
                        tint = colors.mutedInk,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AiMetaTag(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    emphasized: Boolean = false,
    accent: Boolean = false
) {
    val colors = MonoDoThemeTokens.colors
    val bg = when {
        accent -> colors.accentSoft
        emphasized -> colors.primaryInk
        else -> colors.surface
    }
    val fg = when {
        accent -> colors.accent
        emphasized -> colors.canvas
        else -> colors.secondaryInk
    }
    val border = when {
        accent -> colors.accentBorder
        emphasized -> colors.primaryInk
        else -> colors.border
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(11.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.5.sp
        )
    }
}

@Composable
private fun AiErrorBanner(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(Color(0xFFDC2626).copy(alpha = 0.08f))
            .border(1.dp, Color(0xFFDC2626).copy(alpha = 0.28f), RoundedCornerShape(11.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = Color(0xFFDC2626),
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFDC2626),
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFDC2626),
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

private fun formatAiPreviewDate(millis: Long): String {
    val todayDay = LocalDayUtils.toLocalEpochDay()
    val targetDay = LocalDayUtils.toLocalEpochDay(millis)
    return when {
        targetDay == todayDay -> "Today"
        targetDay == todayDay + 1L -> "Tomorrow"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(millis))
    }
}

private fun formatAiPreviewTime(millis: Long): String {
    val todayDay = LocalDayUtils.toLocalEpochDay()
    val targetDay = LocalDayUtils.toLocalEpochDay(millis)
    val timePart = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))
    return when {
        targetDay == todayDay -> timePart
        targetDay == todayDay + 1L -> "Tmrw $timePart"
        else -> SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(millis))
    }
}
