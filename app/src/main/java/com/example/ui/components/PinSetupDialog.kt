package com.example.ui.components

import android.app.DatePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.user.PinSecurityHelper
import com.example.ui.theme.MonoDoThemeTokens
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class PinDialogMode {
    SETUP,
    CHANGE,
    VERIFY_TO_DISABLE
}

@Composable
fun PinSetupDialog(
    mode: PinDialogMode,
    existingDobText: String,
    existingDobTimestamp: Long,
    onDismiss: () -> Unit,
    onVerifyCurrentPin: (String) -> Boolean,
    onCompleteSetup: (pin: String, question: String, answer: String, dobText: String, dobTimestamp: Long) -> Unit,
    onCompleteChange: (newPin: String) -> Unit,
    onCompleteDisable: (currentPin: String) -> Boolean
) {
    val colors = MonoDoThemeTokens.colors
    val context = LocalContext.current

    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var generatedPin by remember { mutableStateOf<String?>(null) }
    var selectedQuestion by remember { mutableStateOf(PinSecurityHelper.PRESET_SECURITY_QUESTIONS.first()) }
    var securityAnswer by remember { mutableStateOf("") }
    var dobText by remember { mutableStateOf(existingDobText) }
    var dobTimestamp by remember { mutableLongStateOf(existingDobTimestamp) }
    var errorText by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(22.dp))
                .background(colors.surface)
                .border(1.dp, colors.border, RoundedCornerShape(22.dp))
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
                .testTag("pin_setup_dialog")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when (mode) {
                        PinDialogMode.SETUP -> "Create 4-Digit PIN"
                        PinDialogMode.CHANGE -> "Change 4-Digit PIN"
                        PinDialogMode.VERIFY_TO_DISABLE -> "Disable PIN Lock"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.primaryInk,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = when (mode) {
                    PinDialogMode.SETUP -> "MonoDo's own offline lock — independent of your phone screen lock."
                    PinDialogMode.CHANGE -> "Verify your current PIN and pick or generate a new 4-digit PIN."
                    PinDialogMode.VERIFY_TO_DISABLE -> "Enter your current 4-digit PIN to turn off MonoDo PIN Lock."
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryInk
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (mode == PinDialogMode.CHANGE || mode == PinDialogMode.VERIFY_TO_DISABLE) {
                OutlinedTextField(
                    value = currentPin,
                    onValueChange = {
                        currentPin = it.filter { ch -> ch.isDigit() }.take(4)
                        errorText = null
                    },
                    label = { Text("Current 4-Digit PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.primaryInk,
                        unfocusedTextColor = colors.primaryInk
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_dialog_current_input")
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            if (mode == PinDialogMode.SETUP || mode == PinDialogMode.CHANGE) {
                // 1-Tap Random PIN Generator Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.canvas)
                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                val pin = PinSecurityHelper.generateRandomFourDigitPin()
                                newPin = pin
                                confirmPin = pin
                                generatedPin = pin
                                errorText = null
                            }
                            .testTag("pin_dialog_generate_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Casino,
                            contentDescription = "Generate random PIN",
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (generatedPin != null) "Generated: $generatedPin" else "Generate Random PIN",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.primaryInk,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (generatedPin != null) "Tap to roll another" else "Strong 4-digit code",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.secondaryInk
                            )
                        }
                    }

                    if (generatedPin != null) {
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("MonoDo PIN", generatedPin))
                                Toast.makeText(context, "PIN copied to clipboard", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy generated PIN",
                                tint = colors.secondaryInk,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = newPin,
                    onValueChange = {
                        newPin = it.filter { ch -> ch.isDigit() }.take(4)
                        generatedPin = null
                        errorText = null
                    },
                    label = { Text("New 4-Digit PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.primaryInk,
                        unfocusedTextColor = colors.primaryInk
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_dialog_new_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = {
                        confirmPin = it.filter { ch -> ch.isDigit() }.take(4)
                        errorText = null
                    },
                    label = { Text("Confirm 4-Digit PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.primaryInk,
                        unfocusedTextColor = colors.primaryInk
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_dialog_confirm_input")
                )
            }

            if (mode == PinDialogMode.SETUP) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "RECOVERY QUESTION (FOR FORGOT PIN)",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.secondaryInk,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PinSecurityHelper.PRESET_SECURITY_QUESTIONS.forEachIndexed { idx, question ->
                        val isSelected = selectedQuestion == question
                        val shortLabel = when (idx) {
                            0 -> "Birth City"
                            1 -> "First School"
                            2 -> "Nickname"
                            3 -> "Fav Book/Movie"
                            else -> "Mother's Name"
                        }
                        Text(
                            text = shortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) colors.canvas else colors.primaryInk,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) colors.primaryInk else colors.canvas)
                                .border(1.dp, if (isSelected) colors.primaryInk else colors.border, RoundedCornerShape(10.dp))
                                .clickable { selectedQuestion = question }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = selectedQuestion,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.primaryInk,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = securityAnswer,
                    onValueChange = {
                        securityAnswer = it
                        errorText = null
                    },
                    label = { Text("Recovery Answer") },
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
                        .testTag("pin_dialog_answer_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = dobText,
                    onValueChange = {
                        dobText = it
                        errorText = null
                    },
                    label = { Text("Date of Birth (for Recovery)") },
                    placeholder = { Text("Tap calendar or enter e.g. 14/05/2001") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val cal = Calendar.getInstance().apply {
                                    if (dobTimestamp > 0L) timeInMillis = dobTimestamp
                                }
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        val picked = Calendar.getInstance().apply { set(y, m, d, 0, 0, 0) }
                                        dobTimestamp = picked.timeInMillis
                                        dobText = SimpleDateFormat("MMM d, yyyy", Locale.US).format(picked.time)
                                        errorText = null
                                    },
                                    cal.get(Calendar.YEAR),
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
                        .testTag("pin_dialog_dob_input")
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

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = colors.secondaryInk)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        when (mode) {
                            PinDialogMode.SETUP -> {
                                when {
                                    !PinSecurityHelper.isValidFourDigitPin(newPin) ->
                                        errorText = "Enter a valid 4-digit PIN."
                                    newPin != confirmPin ->
                                        errorText = "PINs do not match."
                                    securityAnswer.trim().length < 2 ->
                                        errorText = "Enter a recovery answer (at least 2 characters)."
                                    else -> {
                                        onCompleteSetup(
                                            newPin,
                                            selectedQuestion,
                                            securityAnswer.trim(),
                                            dobText.trim(),
                                            dobTimestamp
                                        )
                                        onDismiss()
                                    }
                                }
                            }
                            PinDialogMode.CHANGE -> {
                                when {
                                    !onVerifyCurrentPin(currentPin) ->
                                        errorText = "Current PIN is incorrect."
                                    !PinSecurityHelper.isValidFourDigitPin(newPin) ->
                                        errorText = "Enter a valid new 4-digit PIN."
                                    newPin != confirmPin ->
                                        errorText = "New PINs do not match."
                                    else -> {
                                        onCompleteChange(newPin)
                                        onDismiss()
                                    }
                                }
                            }
                            PinDialogMode.VERIFY_TO_DISABLE -> {
                                if (onCompleteDisable(currentPin)) {
                                    onDismiss()
                                } else {
                                    errorText = "Incorrect PIN. Cannot disable App Lock."
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("pin_dialog_submit_button")
                ) {
                    Text(
                        text = when (mode) {
                            PinDialogMode.SETUP -> "Enable PIN"
                            PinDialogMode.CHANGE -> "Update PIN"
                            PinDialogMode.VERIFY_TO_DISABLE -> "Disable Lock"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
