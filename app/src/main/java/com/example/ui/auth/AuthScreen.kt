package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    onSignedIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(false) }
    var isCheckingSilent by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val user = GoogleSignInHelper.attemptAutoSignIn(context)
        isCheckingSilent = false
        if (user != null) {
            onSignedIn()
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF14070A), CinemaBlack, Color(0xFF070B12)),
                    ),
                )
                .padding(24.dp)
                .testTag("auth_screen"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = CinemaSurface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, CinemaBorder),
            modifier = Modifier.fillMaxWidth().widthIn(max = 440.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    color = NetflixRed.copy(alpha = 0.16f),
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, NetflixRed.copy(alpha = 0.6f)),
                    modifier = Modifier.size(68.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.LiveTv,
                            contentDescription = "Minha TV",
                            tint = NetflixRed,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "MINHA ",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.6.sp,
                    )
                    Text(
                        text = "TV",
                        style = MaterialTheme.typography.headlineMedium,
                        color = NetflixRed,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.6.sp,
                    )
                }

                Text(
                    text = "Entre com sua conta Google para salvar seus Favoritos, Continuar Assistindo, Perfis, Controle Parental e Playlists na nuvem.",
                    color = SilverMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )

                Surface(
                    color = CinemaCard,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CinemaBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AuthFeatureRow(AppIcons.Bookmark, "Minha Lista e Favoritos sincronizados na nuvem")
                        AuthFeatureRow(AppIcons.Person, "Perfis personalizados e Controle Parental (+18)")
                        AuthFeatureRow(AppIcons.Tv, "TV Ao Vivo, Filmes, Séries e transmissão fluida")
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        color = StatusOffline.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StatusOffline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = errorMessage!!,
                            color = StatusOffline,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                Button(
                    onClick = {
                        if (isLoading) return@Button
                        errorMessage = null
                        isLoading = true
                        scope.launch {
                            val result = GoogleSignInHelper.signInWithGoogle(context)
                            isLoading = false
                            result
                                .onSuccess { onSignedIn() }
                                .onFailure { err ->
                                    if (err !is GetCredentialCancellationException) {
                                        errorMessage = err.message ?: "Não foi possível entrar com o Google."
                                    }
                                }
                        }
                    },
                    enabled = !isLoading && !isCheckingSilent,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF111827)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(54.dp).testTag("google_sign_in_button"),
                ) {
                    if (isLoading || isCheckingSilent) {
                        CircularProgressIndicator(
                            color = NetflixRed,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (isCheckingSilent) "Verificando conta..." else "Conectando...",
                            fontWeight = FontWeight.Bold,
                        )
                    } else {
                        Icon(
                            imageVector = AppIcons.Person,
                            contentDescription = null,
                            tint = NetflixRed,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Entrar com Google",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }

                Text(
                    text = "Login seguro via Google • Seus dados ficam privados na sua conta.",
                    color = SilverMuted,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun AuthFeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
        Text(text = text, color = TextPrimary, style = MaterialTheme.typography.labelMedium)
    }
}
