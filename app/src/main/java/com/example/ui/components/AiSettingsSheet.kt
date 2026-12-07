package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.AiAssistantSettings
import com.example.data.ai.AiCatalog
import com.example.data.ai.AiEndpointValidator
import com.example.data.ai.AiModelOption
import com.example.data.ai.AiProviderType
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MonoDoThemeTokens
import com.example.ui.util.HapticFeedbackHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSettingsSheet(
    sheetState: SheetState,
    settings: AiAssistantSettings,
    fetchedModelsByProvider: Map<AiProviderType, List<AiModelOption>>,
    isFetchingModels: Boolean,
    connectionStatus: Pair<Boolean, String>?,
    initialTab: Int = 0, // 0 = AI Providers, 1 = Voice (AssemblyAI)
    onDismiss: () -> Unit,
    onSaveProviderConfig: (provider: AiProviderType, apiKey: String, modelId: String, baseUrl: String) -> Unit,
    onSetActiveProvider: (AiProviderType) -> Unit,
    onFetchModels: (provider: AiProviderType, draftApiKey: String, draftBaseUrl: String) -> Unit,
    onTestConnection: (provider: AiProviderType, draftApiKey: String, draftModelId: String, draftBaseUrl: String) -> Unit,
    onSaveAssemblyAiConfig: (apiKey: String, speechModel: String, languageCode: String, prompt: String) -> Unit,
    onClearConnectionStatus: () -> Unit
) {
    val colors = MonoDoThemeTokens.colors
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var editingProvider by remember { mutableStateOf(settings.activeProvider) }

    // Draft form state for the currently selected LLM provider tab
    var draftApiKey by remember(editingProvider, settings) {
        mutableStateOf(settings.configFor(editingProvider).apiKey)
    }
    var draftModelId by remember(editingProvider, settings) {
        mutableStateOf(settings.configFor(editingProvider).modelId)
    }
    var draftBaseUrl by remember(editingProvider, settings) {
        mutableStateOf(settings.configFor(editingProvider).baseUrl)
    }
    var showApiKey by remember(editingProvider) { mutableStateOf(false) }
    var showModelPickerDialog by remember { mutableStateOf(false) }

    // Draft form state for AssemblyAI Voice tab
    var assemblyApiKey by remember(settings.assemblyAi) { mutableStateOf(settings.assemblyAi.apiKey) }
    var assemblySpeechModel by remember(settings.assemblyAi) { mutableStateOf(settings.assemblyAi.speechModel) }
    var assemblyLanguageCode by remember(settings.assemblyAi) { mutableStateOf(settings.assemblyAi.languageCode) }
    var assemblyPrompt by remember(settings.assemblyAi) { mutableStateOf(settings.assemblyAi.prompt) }
    var showAssemblyKey by remember { mutableStateOf(false) }
    var showSpeechModelDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }

    val availableModels = fetchedModelsByProvider[editingProvider].orEmpty()

    // Open model picker automatically after a successful model fetch triggered from the sheet
    var pendingOpenPicker by remember { mutableStateOf(false) }
    LaunchedEffect(isFetchingModels, availableModels) {
        if (pendingOpenPicker && !isFetchingModels) {
            pendingOpenPicker = false
            if (availableModels.isNotEmpty()) {
                showModelPickerDialog = true
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            onClearConnectionStatus()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(34.dp)
                    .height(3.5.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.softBorder)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accentSoft)
                            .border(1.dp, colors.accentBorder, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "AI & Voice Assistant",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.primaryInk,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp
                        )
                        Text(
                            text = "Bring your own API keys · Stored only on this device",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryInk,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 2-Tab Segmented Switcher (AI Providers | Voice)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.canvas)
                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AiSettingsSegmentTab(
                    label = "AI Providers",
                    icon = Icons.Default.AutoAwesome,
                    selected = selectedTab == 0,
                    onClick = {
                        HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                        selectedTab = 0
                        onClearConnectionStatus()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_settings_tab_providers")
                )
                AiSettingsSegmentTab(
                    label = "Voice (AssemblyAI)",
                    icon = Icons.Default.Mic,
                    selected = selectedTab == 1,
                    onClick = {
                        HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                        selectedTab = 1
                        onClearConnectionStatus()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_settings_tab_voice")
                )
            }

            // Status Banner (Success / Error feedback)
            if (connectionStatus != null) {
                val (isOk, msg) = connectionStatus
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isOk) colors.accentSoft else Color(0xFFDC2626).copy(alpha = 0.08f))
                        .border(
                            1.dp,
                            if (isOk) colors.accentBorder else Color(0xFFDC2626).copy(alpha = 0.30f),
                            RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isOk) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = if (isOk) colors.accent else Color(0xFFDC2626),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isOk) colors.primaryInk else Color(0xFFDC2626),
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (selectedTab == 0) {
                // ==================== TAB 1: 3 AI PROVIDERS (1 ACTIVE) ====================
                Text(
                    text = "SELECT PROVIDER TO CONFIGURE (ONLY 1 ACTIVE)",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondaryInk,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    fontSize = 10.5.sp
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AiProviderType.entries.forEach { provider ->
                        val isEditing = editingProvider == provider
                        val isActive = settings.activeProvider == provider
                        val isReady = settings.isProviderConfigured(provider)

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    when {
                                        isEditing -> colors.accentSoft
                                        else -> colors.canvas
                                    }
                                )
                                .border(
                                    width = if (isEditing) 1.5.dp else 1.dp,
                                    color = if (isEditing) colors.accent else colors.border,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                    editingProvider = provider
                                    onClearConnectionStatus()
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag("ai_provider_card_${provider.name.lowercase()}"),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isActive && isReady -> colors.accent
                                                isReady -> Color(0xFF16A34A)
                                                else -> colors.softBorder
                                            }
                                        )
                                )
                                if (isActive) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(colors.accent)
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "ACTIVE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 8.5.sp,
                                            letterSpacing = 0.5.sp
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = provider.shortName,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primaryInk,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isReady) "Ready" else "Not set",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isReady) colors.secondaryInk else colors.mutedInk,
                                fontSize = 10.5.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Provider Configuration Card
                val isCurrentlyActive = settings.activeProvider == editingProvider
                val savedCfg = settings.configFor(editingProvider)
                val customUrlValid = editingProvider != AiProviderType.CUSTOM ||
                    AiEndpointValidator.normalizeBaseUrl(draftBaseUrl) != null

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.canvas)
                        .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = editingProvider.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.primaryInk,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when (editingProvider) {
                                    AiProviderType.GEMINI -> "Google AI Studio Gemini REST API"
                                    AiProviderType.OPENROUTER -> "OpenRouter unified models (free & paid)"
                                    AiProviderType.CUSTOM -> "Any OpenAI-compatible base URL (Groq, DeepSeek, Ollama…)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.secondaryInk,
                                fontSize = 11.5.sp
                            )
                        }
                        if (isCurrentlyActive) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.accentSoft)
                                    .border(1.dp, colors.accentBorder, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Active",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    // Base URL (Custom Endpoint only)
                    if (editingProvider == AiProviderType.CUSTOM) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            AiFieldLabel(icon = Icons.Default.Link, text = "BASE URL (HTTPS OR LOCALHOST/LAN)")
                            AiPlainInputBox(
                                value = draftBaseUrl,
                                onValueChange = { draftBaseUrl = it },
                                placeholder = "https://api.openai.com/v1",
                                testTag = "ai_custom_base_url_input"
                            )
                            if (draftBaseUrl.isNotBlank() && !customUrlValid) {
                                Text(
                                    text = "Use https:// for remote servers (http:// allowed only for localhost / local LAN).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFDC2626),
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    // API Key Field (masked with toggle)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AiFieldLabel(
                            icon = Icons.Default.Key,
                            text = if (editingProvider == AiProviderType.CUSTOM) "API KEY (OPTIONAL FOR LOCAL)" else "API KEY"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicTextField(
                                value = draftApiKey,
                                onValueChange = { draftApiKey = it },
                                singleLine = true,
                                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = colors.primaryInk,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 13.sp
                                ),
                                cursorBrush = SolidColor(colors.accent),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 8.dp)
                                    .testTag("ai_api_key_input"),
                                decorationBox = { inner ->
                                    Box {
                                        if (draftApiKey.isEmpty()) {
                                            Text(
                                                text = when (editingProvider) {
                                                    AiProviderType.GEMINI -> "Paste your Gemini API key..."
                                                    AiProviderType.OPENROUTER -> "Paste your OpenRouter key (sk-or-...)..."
                                                    AiProviderType.CUSTOM -> "Paste Bearer API key (or leave blank for Ollama)"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.mutedInk,
                                                fontSize = 12.5.sp
                                            )
                                        }
                                        inner()
                                    }
                                }
                            )
                            IconButton(
                                onClick = { showApiKey = !showApiKey },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                                    tint = colors.secondaryInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Model ID Field + Fetch Models button
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AiFieldLabel(icon = Icons.Default.AutoAwesome, text = "MODEL ID (CUSTOM OR FETCHED)")
                            if (availableModels.isNotEmpty()) {
                                Text(
                                    text = "Pick (${availableModels.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { showModelPickerDialog = true }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("ai_open_model_picker_btn")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AiPlainInputBox(
                                value = draftModelId,
                                onValueChange = { draftModelId = it },
                                placeholder = editingProvider.defaultModelHint,
                                monospace = true,
                                modifier = Modifier.weight(1f),
                                testTag = "ai_model_id_input"
                            )

                            Row(
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.accentSoft)
                                    .border(1.dp, colors.accentBorder, RoundedCornerShape(10.dp))
                                    .clickable(enabled = !isFetchingModels) {
                                        HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                        pendingOpenPicker = true
                                        onFetchModels(editingProvider, draftApiKey, draftBaseUrl)
                                    }
                                    .padding(horizontal = 12.dp)
                                    .testTag("ai_fetch_models_btn"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isFetchingModels) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.accent
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.CloudDownload,
                                        contentDescription = "Fetch available models",
                                        tint = colors.accent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Fetch",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Action Buttons: Save Config + Set Active + Test
                    val canSaveProvider = draftModelId.isNotBlank() && when (editingProvider) {
                        AiProviderType.GEMINI, AiProviderType.OPENROUTER -> draftApiKey.isNotBlank()
                        AiProviderType.CUSTOM -> customUrlValid
                    }
                    val hasUnsavedChanges = draftApiKey.trim() != savedCfg.apiKey ||
                        draftModelId.trim() != savedCfg.modelId ||
                        draftBaseUrl.trim() != savedCfg.baseUrl

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                onSaveProviderConfig(editingProvider, draftApiKey, draftModelId, draftBaseUrl)
                            },
                            enabled = canSaveProvider,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .testTag("ai_save_provider_btn"),
                            shape = RoundedCornerShape(11.dp),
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
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (hasUnsavedChanges) "Save Config" else "Saved",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (!isCurrentlyActive) {
                            OutlinedButton(
                                onClick = {
                                    HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                    if (hasUnsavedChanges && canSaveProvider) {
                                        onSaveProviderConfig(editingProvider, draftApiKey, draftModelId, draftBaseUrl)
                                    }
                                    onSetActiveProvider(editingProvider)
                                },
                                enabled = canSaveProvider || settings.isProviderConfigured(editingProvider),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("ai_set_active_provider_btn"),
                                shape = RoundedCornerShape(11.dp)
                            ) {
                                Text(
                                    text = "Set Active",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (canSaveProvider || settings.isProviderConfigured(editingProvider)) colors.primaryInk else colors.mutedInk,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Subtle Test Connection link button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .clickable(enabled = !isFetchingModels) {
                                HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                                onTestConnection(editingProvider, draftApiKey, draftModelId, draftBaseUrl)
                            }
                            .padding(vertical = 10.dp)
                            .testTag("ai_test_connection_btn"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = colors.secondaryInk,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Test ${editingProvider.shortName} Connection",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primaryInk,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                // ==================== TAB 2: VOICE (ASSEMBLYAI REALTIME) ====================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.canvas)
                        .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AssemblyAI Realtime Voice",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.primaryInk,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Live 16kHz WebSocket speech-to-text for dictating tasks in English, Hindi, Hinglish & 20+ languages.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.secondaryInk,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }

                    // AssemblyAI API Key
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AiFieldLabel(icon = Icons.Default.Key, text = "ASSEMBLYAI API KEY")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicTextField(
                                value = assemblyApiKey,
                                onValueChange = { assemblyApiKey = it },
                                singleLine = true,
                                visualTransformation = if (showAssemblyKey) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = colors.primaryInk,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 13.sp
                                ),
                                cursorBrush = SolidColor(colors.accent),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 8.dp)
                                    .testTag("assembly_api_key_input"),
                                decorationBox = { inner ->
                                    Box {
                                        if (assemblyApiKey.isEmpty()) {
                                            Text(
                                                text = "Paste your AssemblyAI API key...",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.mutedInk,
                                                fontSize = 12.5.sp
                                            )
                                        }
                                        inner()
                                    }
                                }
                            )
                            IconButton(
                                onClick = { showAssemblyKey = !showAssemblyKey },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (showAssemblyKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showAssemblyKey) "Hide AssemblyAI key" else "Show AssemblyAI key",
                                    tint = colors.secondaryInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Speech Model Picker Row
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AiFieldLabel(icon = Icons.Default.GraphicEq, text = "SPEECH MODEL")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                .clickable { showSpeechModelDialog = true }
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                .testTag("assembly_speech_model_picker"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AiCatalog.speechModelLabelFor(assemblySpeechModel),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.primaryInk,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = assemblySpeechModel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = colors.mutedInk,
                                    fontSize = 10.5.sp
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Choose speech model",
                                tint = colors.secondaryInk,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Language Picker Row
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AiFieldLabel(icon = Icons.Default.Language, text = "LANGUAGE")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                .clickable { showLanguageDialog = true }
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                .testTag("assembly_language_picker"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AiCatalog.languageLabelFor(assemblyLanguageCode),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.primaryInk,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (assemblyLanguageCode == "auto") "Automatic detection across supported languages" else "Code: $assemblyLanguageCode",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.mutedInk,
                                    fontSize = 11.sp
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Choose voice language",
                                tint = colors.secondaryInk,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Voice Prompt (e.g., Hindi to hinglish roman script)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AiFieldLabel(icon = Icons.Default.Mic, text = "VOICE PROMPT (OPTIONAL)")
                            if (assemblyPrompt != AiCatalog.DEFAULT_HINGLISH_PROMPT) {
                                Text(
                                    text = "Use Hinglish preset",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { assemblyPrompt = AiCatalog.DEFAULT_HINGLISH_PROMPT }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        AiPlainInputBox(
                            value = assemblyPrompt,
                            onValueChange = { assemblyPrompt = it },
                            placeholder = "e.g., Hindi to hinglish roman script",
                            testTag = "assembly_prompt_input"
                        )
                    }

                    Button(
                        onClick = {
                            HapticFeedbackHelper.performSelectionHaptic(view, haptic)
                            onSaveAssemblyAiConfig(
                                assemblyApiKey,
                                assemblySpeechModel,
                                assemblyLanguageCode,
                                assemblyPrompt
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("assembly_save_btn"),
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Save Voice Settings",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Privacy Guarantee Note
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.canvas)
                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = colors.secondaryInk,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Keys stay private on this device and are never included in MonoDo JSON backups.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryInk,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    // ==================== FETCHED MODELS SEARCHABLE PICKER ====================
    if (showModelPickerDialog) {
        var modelSearch by remember { mutableStateOf("") }
        val filtered = remember(availableModels, modelSearch) {
            if (modelSearch.isBlank()) availableModels
            else availableModels.filter {
                it.id.contains(modelSearch, ignoreCase = true) ||
                    it.displayName.contains(modelSearch, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showModelPickerDialog = false },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "${editingProvider.shortName} Models (${filtered.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primaryInk,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.canvas)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = colors.mutedInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        BasicTextField(
                            value = modelSearch,
                            onValueChange = { modelSearch = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.primaryInk),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                Box {
                                    if (modelSearch.isEmpty()) {
                                        Text(
                                            text = "Search models (e.g. flash, gpt, claude, free)...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.mutedInk
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            val isSelected = item.id == draftModelId.trim()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) colors.accentSoft else colors.canvas)
                                    .border(
                                        1.dp,
                                        if (isSelected) colors.accent else colors.border,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        draftModelId = item.id
                                        showModelPickerDialog = false
                                    }
                                    .padding(horizontal = 11.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.primaryInk,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (item.subtitle.isNotBlank() && item.subtitle != item.displayName) {
                                        Text(
                                            text = item.subtitle,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                            color = colors.mutedInk,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = colors.accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModelPickerDialog = false }) {
                    Text("Close", color = colors.secondaryInk)
                }
            }
        )
    }

    // ==================== ASSEMBLYAI SPEECH MODEL PICKER ====================
    if (showSpeechModelDialog) {
        AlertDialog(
            onDismissRequest = { showSpeechModelDialog = false },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Speech Model",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primaryInk,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiCatalog.SPEECH_MODELS.forEach { option ->
                        val isSelected = option.id == assemblySpeechModel
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) colors.accentSoft else colors.canvas)
                                .border(
                                    1.dp,
                                    if (isSelected) colors.accent else colors.border,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    assemblySpeechModel = option.id
                                    showSpeechModelDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.primaryInk,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (option.badge != null) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(colors.accentSoft)
                                                .border(1.dp, colors.accentBorder, RoundedCornerShape(6.dp))
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = option.badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.accent,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 9.sp
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = option.id,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = colors.mutedInk,
                                    fontSize = 10.sp
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = colors.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeechModelDialog = false }) {
                    Text("Close", color = colors.secondaryInk)
                }
            }
        )
    }

    // ==================== ASSEMBLYAI LANGUAGE PICKER (25 LANGUAGES) ====================
    if (showLanguageDialog) {
        var langSearch by remember { mutableStateOf("") }
        val filteredLangs = remember(langSearch) {
            if (langSearch.isBlank()) AiCatalog.LANGUAGES
            else AiCatalog.LANGUAGES.filter {
                it.label.contains(langSearch, ignoreCase = true) ||
                    it.code.contains(langSearch, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Voice Language",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.primaryInk,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.canvas)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = colors.mutedInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        BasicTextField(
                            value = langSearch,
                            onValueChange = { langSearch = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.primaryInk),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                Box {
                                    if (langSearch.isEmpty()) {
                                        Text(
                                            text = "Search language...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.mutedInk
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        items(filteredLangs, key = { it.code }) { lang ->
                            val isSelected = lang.code.equals(assemblyLanguageCode, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) colors.accentSoft else colors.canvas)
                                    .border(
                                        1.dp,
                                        if (isSelected) colors.accent else colors.border,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        assemblyLanguageCode = lang.code
                                        if (lang.code == "hi" && assemblyPrompt.isBlank()) {
                                            assemblyPrompt = AiCatalog.DEFAULT_HINGLISH_PROMPT
                                        }
                                        showLanguageDialog = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = lang.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.primaryInk,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = colors.accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) {
                    Text("Close", color = colors.secondaryInk)
                }
            }
        )
    }
}

@Composable
private fun AiSettingsSegmentTab(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MonoDoThemeTokens.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) colors.surface else Color.Transparent)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) colors.border else Color.Transparent,
                shape = RoundedCornerShape(9.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.accent else colors.secondaryInk,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.primaryInk else colors.secondaryInk,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun AiFieldLabel(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    val colors = MonoDoThemeTokens.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.secondaryInk,
            modifier = Modifier.size(12.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondaryInk,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun AiPlainInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    monospace: Boolean = false,
    testTag: String? = null
) {
    val colors = MonoDoThemeTokens.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface)
            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = colors.primaryInk,
                fontFamily = if (monospace) JetBrainsMonoFontFamily else MaterialTheme.typography.bodyMedium.fontFamily,
                fontSize = 13.sp
            ),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier
                .fillMaxWidth()
                .let { if (testTag != null) it.testTag(testTag) else it },
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.mutedInk,
                            fontSize = 12.5.sp
                        )
                    }
                    inner()
                }
            }
        )
    }
}
