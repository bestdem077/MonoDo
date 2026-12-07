package com.example.ui.components

import android.app.DatePickerDialog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.user.PinSecurityHelper
import com.example.ui.theme.MonoDoThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

private enum class LockOverlayStep {
    ENTER_PIN,
    RECOVERY_VERIFY,
    RECOVERY_SET_NEW_PIN
}

@Composable
fun AppLockOverlay(
    workspaceTitle: String,
    recoveryQuestion: String,
    hasSavedDob: Boolean,
    initialLockoutUntilMillis: Long,
    onVerifyPin: (String) -> Pair<Boolean, Long>,
    onVerifyRecovery: (answer: String, dobInput: String) -> Boolean,
    onResetPinAfterRecovery: (String) -> Boolean,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MonoDoThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var step by remember { mutableStateOf(LockOverlayStep.ENTER_PIN) }
    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lockoutUntilMillis by remember { mutableLongStateOf(initialLockoutUntilMillis) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val shakeOffset = remember { Animatable(0f) }

    // Live countdown ticker while locked out
    LaunchedEffect(lockoutUntilMillis) {
        while (lockoutUntilMillis > System.currentTimeMillis()) {
            nowMillis = System.currentTimeMillis()
            delay(500L)
        }
        nowMillis = System.currentTimeMillis()
    }

    val remainingLockoutSec = ((lockoutUntilMillis - nowMillis) / 1000L).coerceAtLeast(0L)
    val isLockedOut = remainingLockoutSec > 0L

    fun triggerErrorShake(message: String) {
        errorMessage = message
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            for (delta in listOf(-16f, 16f, -12f, 12f, -6f, 6f, 0f)) {
                shakeOffset.animateTo(delta, animationSpec = tween(durationMillis = 38))
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .systemBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .testTag("app_lock_overlay"),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = step,
            label = "app_lock_step"
        ) { currentStep ->
            when (currentStep) {
                LockOverlayStep.ENTER_PIN -> {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 400.dp)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .border(1.dp, colors.border, RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_monodo_obsidian_mark),
                                contentDescription = "MonoDo Logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.surface)
                                .border(1.dp, colors.border, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "MONODO PIN LOCK",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.primaryInk,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = workspaceTitle.ifBlank { "MonoDo" },
                            style = MaterialTheme.typography.headlineSmall,
                            color = colors.primaryInk,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (isLockedOut) {
                                "Too many attempts. Try again in ${remainingLockoutSec}s"
                            } else {
                                "Enter your 4-digit PIN to continue"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isLockedOut) colors.danger else colors.secondaryInk,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        // 4 PIN Dots
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
                                .testTag("app_lock_pin_dots")
                        ) {
                            repeat(4) { idx ->
                                val filled = idx < enteredPin.length
                                val dotColor by animateColorAsState(
                                    targetValue = when {
                                        isLockedOut -> colors.danger.copy(alpha = 0.35f)
                                        filled -> colors.accent
                                        else -> Color.Transparent
                                    },
                                    label = "pin_dot_$idx"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                        .border(
                                            width = 1.5.dp,
                                            color = if (filled) colors.accent else colors.border,
                                            shape = CircleShape
                                        )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Box(
                            modifier = Modifier.height(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!errorMessage.isNullOrBlank() && !isLockedOut) {
                                Text(
                                    text = errorMessage!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.danger,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Swiss Numeric Keypad
                        MonoPinKeypad(
                            enabled = !isLockedOut,
                            onDigitClick = { digit ->
                                if (enteredPin.length < 4 && !isLockedOut) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    errorMessage = null
                                    val next = enteredPin + digit
                                    enteredPin = next
                                    if (next.length == 4) {
                                        val (verified, newLockout) = onVerifyPin(next)
                                        if (verified) {
                                            enteredPin = ""
                                            errorMessage = null
                                            onUnlocked()
                                        } else {
                                            enteredPin = ""
                                            lockoutUntilMillis = newLockout
                                            if (newLockout > System.currentTimeMillis()) {
                                                triggerErrorShake("Too many wrong attempts. Locked for 30s.")
                                            } else {
                                                triggerErrorShake("Incorrect PIN. Please try again.")
                                            }
                                        }
                                    }
                                }
                            },
                            onBackspaceClick = {
                                if (enteredPin.isNotEmpty()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    enteredPin = enteredPin.dropLast(1)
                                    errorMessage = null
                                }
                            },
                            onClearClick = {
                                if (enteredPin.isNotEmpty()) {
                                    enteredPin = ""
                                    errorMessage = null
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(18.dp))

                        TextButton(
                            onClick = {
                                enteredPin = ""
                                errorMessage = null
                                step = LockOverlayStep.RECOVERY_VERIFY
                            },
                            modifier = Modifier.testTag("forgot_pin_button")
                        ) {
                            Text(
                                text = "Forgot PIN?",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                LockOverlayStep.RECOVERY_VERIFY -> {
                    PinRecoveryCard(
                        recoveryQuestion = recoveryQuestion,
                        hasSavedDob = hasSavedDob,
                        onBack = { step = LockOverlayStep.ENTER_PIN },
                        onVerify = { answer, dob ->
                            if (onVerifyRecovery(answer, dob)) {
                                step = LockOverlayStep.RECOVERY_SET_NEW_PIN
                                true
                            } else {
                                false
                            }
                        }
                    )
                }

                LockOverlayStep.RECOVERY_SET_NEW_PIN -> {
                    RecoverySetNewPinCard(
                        onBack = { step = LockOverlayStep.RECOVERY_VERIFY },
                        onSaveNewPin = { newPin ->
                            if (onResetPinAfterRecovery(newPin)) {
                                onUnlocked()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MonoPinKeypad(
    enabled: Boolean,
    onDigitClick: (String) -> Unit,
    onBackspaceClick: () -> Unit,
    onClearClick: () -> Unit
) {
    val colors = MonoDoThemeTokens.colors
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9")
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { digit ->
                    PinKeyButton(
                        enabled = enabled,
                        testTag = "pin_key_$digit",
                        onClick = { onDigitClick(digit) }
                    ) {
                        Text(
                            text = digit,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (enabled) colors.primaryInk else colors.mutedInk
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            PinKeyButton(
                enabled = enabled,
                subtle = true,
                testTag = "pin_key_clear",
                onClick = onClearClick
            ) {
                Text(
                    text = "CLR",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.secondaryInk
                )
            }
            PinKeyButton(
                enabled = enabled,
                testTag = "pin_key_0",
                onClick = { onDigitClick("0") }
            ) {
                Text(
                    text = "0",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) colors.primaryInk else colors.mutedInk
                )
            }
            PinKeyButton(
                enabled = enabled,
                subtle = true,
                testTag = "pin_key_backspace",
                onClick = onBackspaceClick
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                    contentDescription = "Delete digit",
                    tint = colors.primaryInk,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun PinKeyButton(
    enabled: Boolean,
    subtle: Boolean = false,
    testTag: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = MonoDoThemeTokens.colors
    Box(
        modifier = Modifier
            .size(68.dp)
            .clip(CircleShape)
            .background(if (subtle) Color.Transparent else colors.surface)
            .border(
                width = if (subtle) 0.dp else 1.dp,
                color = if (subtle) Color.Transparent else colors.border,
                shape = CircleShape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun PinRecoveryCard(
    recoveryQuestion: String,
    hasSavedDob: Boolean,
    onBack: () -> Unit,
    onVerify: (answer: String, dob: String) -> Boolean
) {
    val colors = MonoDoThemeTokens.colors
    val context = LocalContext.current
    var answer by remember { mutableStateOf("") }
    var dobInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .border(1.dp, colors.border, RoundedCornerShape(22.dp))
            .padding(22.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to PIN entry",
                    tint = colors.primaryInk
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column {
                Text(
                    text = "Recover PIN",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.primaryInk,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Offline identity verification",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryInk
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.canvas)
                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                .padding(14.dp)
        ) {
            Column {
                Text(
                    text = "SECURITY QUESTION",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondaryInk,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = recoveryQuestion.ifBlank { "Security question not configured." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.primaryInk,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedTextField(
            value = answer,
            onValueChange = {
                answer = it
                errorText = null
            },
            label = { Text("Your Answer") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.accent,
                unfocusedBorderColor = colors.border,
                focusedTextColor = colors.primaryInk,
                unfocusedTextColor = colors.primaryInk
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recovery_answer_input")
        )

        if (hasSavedDob) {
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = dobInput,
                onValueChange = {
                    dobInput = it
                    errorText = null
                },
                label = { Text("Date of Birth (e.g. 14/05/2001)") },
                singleLine = true,
                trailingIcon = {
                    IconButton(
                        onClick = {
                            val cal = Calendar.getInstance()
                            DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    val picked = Calendar.getInstance().apply { set(y, m, d, 0, 0, 0) }
                                    dobInput = SimpleDateFormat("MMM d, yyyy", Locale.US).format(picked.time)
                                    errorText = null
                                },
                                cal.get(Calendar.YEAR) - 20,
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = "Pick Date of Birth",
                            tint = colors.accent
                        )
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.border,
                    focusedTextColor = colors.primaryInk,
                    unfocusedTextColor = colors.primaryInk
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("recovery_dob_input")
            )
        }

        if (!errorText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = errorText!!,
                style = MaterialTheme.typography.labelSmall,
                color = colors.danger
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = {
                val ok = onVerify(answer, dobInput)
                if (!ok) {
                    errorText = if (hasSavedDob) {
                        "Answer or Date of Birth did not match your saved recovery details."
                    } else {
                        "Security answer did not match."
                    }
                }
            },
            enabled = answer.isNotBlank() && (!hasSavedDob || dobInput.isNotBlank()),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("recovery_verify_button")
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Verify & Reset PIN", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun RecoverySetNewPinCard(
    onBack: () -> Unit,
    onSaveNewPin: (String) -> Unit
) {
    val colors = MonoDoThemeTokens.colors
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var generatedPreview by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .border(1.dp, colors.border, RoundedCornerShape(22.dp))
            .padding(22.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.primaryInk
                )
            }
            Column {
                Text(
                    text = "Set New 4-Digit PIN",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.primaryInk,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Identity verified — your data is safe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryInk
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(colors.canvas)
                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                .clickable {
                    val generated = PinSecurityHelper.generateRandomFourDigitPin()
                    newPin = generated
                    confirmPin = generated
                    generatedPreview = generated
                    errorText = null
                }
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("recovery_generate_pin_button"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Casino,
                contentDescription = "Generate PIN",
                tint = colors.accent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (generatedPreview != null) {
                    "Generated PIN: $generatedPreview (tap to re-roll)"
                } else {
                    "Generate Random 4-Digit PIN"
                },
                style = MaterialTheme.typography.labelMedium,
                color = colors.primaryInk,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedTextField(
            value = newPin,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(4)
                newPin = digits
                generatedPreview = null
                errorText = null
            },
            label = { Text("New 4-Digit PIN") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recovery_new_pin_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = confirmPin,
            onValueChange = { raw ->
                confirmPin = raw.filter { it.isDigit() }.take(4)
                errorText = null
            },
            label = { Text("Confirm 4-Digit PIN") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("recovery_confirm_pin_input")
        )

        if (!errorText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = errorText!!,
                style = MaterialTheme.typography.labelSmall,
                color = colors.danger
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Button(
            onClick = {
                when {
                    !PinSecurityHelper.isValidFourDigitPin(newPin) ->
                        errorText = "Enter exactly 4 digits."
                    newPin != confirmPin ->
                        errorText = "PINs do not match."
                    else -> onSaveNewPin(newPin)
                }
            },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.accent,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("recovery_save_new_pin_button")
        ) {
            Icon(imageVector = Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Save PIN & Unlock", fontWeight = FontWeight.Bold)
        }
    }
}
