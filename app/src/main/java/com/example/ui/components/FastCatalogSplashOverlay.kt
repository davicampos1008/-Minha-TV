package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.TextPrimary

/**
 * Ultra-fast loading screen shown briefly while the cached stock snapshot ("imagem do estoque")
 * hydrates on IO, fading out immediately as soon as the catalog is populated.
 */
@Composable
fun FastCatalogSplashOverlay(
    visible: Boolean,
    statusLabel: String = "Carregando catálogo em cache...",
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF14070A), CinemaBlack, Color(0xFF06090F)),
                        ),
                    )
                    .testTag("fast_catalog_splash"),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(32.dp),
            ) {
                Surface(
                    color = NetflixRed.copy(alpha = 0.16f),
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, NetflixRed.copy(alpha = 0.65f)),
                    modifier = Modifier.size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.LiveTv,
                            contentDescription = "Minha TV",
                            tint = NetflixRed,
                            modifier = Modifier.size(36.dp),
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
                LinearProgressIndicator(
                    color = NetflixRed,
                    trackColor = CinemaCard,
                    modifier = Modifier.width(180.dp).clip(RoundedCornerShape(8.dp)),
                )
                Text(
                    text = statusLabel,
                    color = SilverMuted,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}
