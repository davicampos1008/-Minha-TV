package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.TextPrimary

/**
 * Automatic +18 Parental Control PIN gate.
 * - If a 4-digit PIN is already configured: prompts the user to enter it to unlock.
 * - If no PIN has been configured yet: guides the user to create a 4-digit PIN first so +18 content stays protected.
 */
@Composable
fun ParentalPinGateDialog(
    hasExistingPin: Boolean,
    contentTitle: String,
    onVerifyPin: (String) -> Boolean,
    onCreatePin: (String) -> Boolean,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit,
) {
    var pinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = CinemaSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, NetflixRed.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth().testTag("parental_pin_dialog"),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = NetflixRed.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = AppIcons.Lock,
                                contentDescription = null,
                                tint = NetflixRed,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasExistingPin) "Conteúdo +18 Bloqueado" else "Criar Senha Parental (+18)",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text =
                                if (hasExistingPin) "Digite o PIN de 4 dígitos para abrir \"$contentTitle\"."
                                else "Defina uma senha de 4 dígitos para proteger conteúdos +18. Eles nunca aparecem em Últimos Assistidos.",
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverMuted,
                        )
                    }
                }

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { raw ->
                        errorText = null
                        pinInput = raw.filter { it.isDigit() }.take(4)
                    },
                    label = { Text(if (hasExistingPin) "Senha Parental (4 dígitos)" else "Nova senha (4 dígitos)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NetflixRed,
                            unfocusedBorderColor = CinemaBorder,
                            focusedContainerColor = CinemaCard,
                            unfocusedContainerColor = CinemaCard,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                        ),
                    modifier = Modifier.fillMaxWidth().testTag("parental_pin_input"),
                )

                if (!hasExistingPin) {
                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = { raw ->
                            errorText = null
                            confirmPinInput = raw.filter { it.isDigit() }.take(4)
                        },
                        label = { Text("Confirmar senha (4 dígitos)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        colors =
                            OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NetflixRed,
                                unfocusedBorderColor = CinemaBorder,
                                focusedContainerColor = CinemaCard,
                                unfocusedContainerColor = CinemaCard,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                            ),
                        modifier = Modifier.fillMaxWidth().testTag("parental_pin_confirm_input"),
                    )
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText!!,
                        color = StatusOffline,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("parental_pin_cancel_button"),
                    ) {
                        Text("Cancelar", color = SilverMuted)
                    }
                    Button(
                        onClick = {
                            if (pinInput.length != 4) {
                                errorText = "Digite exatamente 4 números."
                                return@Button
                            }
                            if (hasExistingPin) {
                                if (onVerifyPin(pinInput)) {
                                    onUnlocked()
                                } else {
                                    errorText = "Senha incorreta. Tente novamente."
                                    pinInput = ""
                                }
                            } else {
                                if (pinInput != confirmPinInput) {
                                    errorText = "As duas senhas não conferem."
                                    return@Button
                                }
                                if (onCreatePin(pinInput)) {
                                    onVerifyPin(pinInput)
                                    onUnlocked()
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NetflixRed, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("parental_pin_confirm_button"),
                    ) {
                        Icon(AppIcons.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (hasExistingPin) "Desbloquear" else "Salvar PIN", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
