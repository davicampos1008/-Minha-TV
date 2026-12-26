package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.UserProfileEntity
import com.example.data.repository.ProfileRepository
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

@Composable
fun ProfilePickerScreen(
    profiles: List<UserProfileEntity>,
    customPlaylists: List<CustomPlaylistEntity>,
    canDismiss: Boolean,
    onSelectProfile: (UserProfileEntity, String) -> Boolean,
    onCreateProfile: (
        name: String,
        avatarKey: String,
        accentColorHex: String,
        isKids: Boolean,
        isAdmin: Boolean,
        rawPin: String,
        preferredPlaylistId: Long?,
    ) -> Unit,
    onUpdateProfile: (
        existing: UserProfileEntity,
        name: String,
        avatarKey: String,
        accentColorHex: String,
        isKids: Boolean,
        isAdmin: Boolean,
        newRawPin: String?,
        preferredPlaylistId: Long?,
    ) -> Unit,
    onDeleteProfile: (Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isManageMode by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<UserProfileEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingPinProfile by remember { mutableStateOf<UserProfileEntity?>(null) }

    if (pendingPinProfile != null) {
        val target = pendingPinProfile!!
        ProfilePinDialog(
            title = "Perfil protegido: ${target.name}",
            subtitle = "Digite o PIN de 4 dígitos para entrar",
            onConfirm = { pin ->
                if (onSelectProfile(target, pin)) {
                    pendingPinProfile = null
                }
            },
            onDismiss = { pendingPinProfile = null },
        )
    }

    if (showCreateDialog || editingProfile != null) {
        ProfileEditorDialog(
            existing = editingProfile,
            customPlaylists = customPlaylists,
            canDelete = editingProfile != null && profiles.size > 1,
            onSave = { name, avatarKey, accentHex, isKids, isAdmin, pinInput, preferredPlaylistId ->
                val target = editingProfile
                if (target == null) {
                    onCreateProfile(name, avatarKey, accentHex, isKids, isAdmin, pinInput.orEmpty(), preferredPlaylistId)
                } else {
                    onUpdateProfile(target, name, avatarKey, accentHex, isKids, isAdmin, pinInput, preferredPlaylistId)
                }
                showCreateDialog = false
                editingProfile = null
            },
            onDelete = {
                editingProfile?.let { onDeleteProfile(it.id) }
                editingProfile = null
            },
            onDismiss = {
                showCreateDialog = false
                editingProfile = null
            },
        )
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF1A070A),
                            CinemaBlack,
                            CinemaBlack,
                        )
                    )
                ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top Brand Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "MINHA ",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp,
                    )
                    Text(
                        text = "TV",
                        style = MaterialTheme.typography.headlineSmall,
                        color = NetflixRed,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { isManageMode = !isManageMode },
                        modifier = Modifier.testTag("manage_profiles_button"),
                    ) {
                        Icon(
                            imageVector = AppIcons.Edit,
                            contentDescription = null,
                            tint = if (isManageMode) NetflixRed else SilverMuted,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isManageMode) "Concluir" else "Gerenciar",
                            color = if (isManageMode) NetflixRed else TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (canDismiss) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_profile_picker_button"),
                        ) {
                            Icon(
                                imageVector = AppIcons.Home,
                                contentDescription = "Voltar",
                                tint = SilverMuted,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(28.dp))

            Text(
                text = if (isManageMode) "Gerenciar perfis" else "Quem está assistindo?",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text =
                    if (isManageMode) "Toque em um perfil para editar avatar, PIN, modo Kids ou playlist padrão"
                    else "Cada perfil tem sua própria lista, histórico e playlist favorita",
                style = MaterialTheme.typography.bodyMedium,
                color = SilverMuted,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(28.dp))

            if (profiles.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = NetflixRed)
                }
            } else {
                val gridState = rememberLazyGridState()
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f).testTag("profiles_grid"),
                ) {
                    items(profiles, key = { it.id }) { profile ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (isManageMode) {
                                            editingProfile = profile
                                        } else if (profile.hasPin) {
                                            pendingPinProfile = profile
                                        } else {
                                            onSelectProfile(profile, "")
                                        }
                                    }
                                    .padding(6.dp)
                                    .testTag("profile_card_${profile.name}"),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(104.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .border(
                                            width = if (isManageMode) 2.dp else 1.dp,
                                            color = if (isManageMode) NetflixRed else CinemaBorder,
                                            shape = RoundedCornerShape(14.dp),
                                        ),
                                contentAlignment = Alignment.Center,
                            ) {
                                ProfileAvatarArt(
                                    avatarKey = profile.avatarKey,
                                    accentColorHex = profile.accentColorHex,
                                    name = profile.name,
                                    size = 104.dp,
                                )
                            if (isManageMode) {
                                Box(
                                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.16f),
                                        border = BorderStroke(1.5.dp, Color.White),
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Edit,
                                            contentDescription = "Editar perfil",
                                            tint = Color.White,
                                            modifier = Modifier.padding(10.dp).size(22.dp),
                                        )
                                    }
                                }
                            } else {
                                // Badges (KIDS / ADM / PIN)
                                if (profile.isKids) {
                                    Surface(
                                        color = Color(0xFF0EA5E9),
                                        shape = RoundedCornerShape(topStart = 8.dp),
                                        modifier = Modifier.align(Alignment.BottomEnd),
                                    ) {
                                        Text(
                                            text = "KIDS",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                } else if (profile.isAdmin) {
                                    Surface(
                                        color = NetflixRed,
                                        shape = RoundedCornerShape(topStart = 8.dp),
                                        modifier = Modifier.align(Alignment.BottomEnd),
                                    ) {
                                        Text(
                                            text = "ADM",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                if (profile.hasPin) {
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.72f),
                                        shape = CircleShape,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Lock,
                                            contentDescription = "PIN ativo",
                                            tint = Color.White,
                                            modifier = Modifier.padding(4.dp).size(14.dp),
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                    // Add New Profile tile
                    item(key = "add_profile_tile") {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { showCreateDialog = true }
                                    .padding(6.dp)
                                    .testTag("add_profile_button"),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(104.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(CinemaCard)
                                        .border(1.5.dp, CinemaBorder, RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = AppIcons.Add,
                                    contentDescription = "Adicionar perfil",
                                    tint = SilverMuted,
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Adicionar perfil",
                                style = MaterialTheme.typography.titleSmall,
                                color = SilverMuted,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileAvatarArt(
    avatarKey: String,
    accentColorHex: String,
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val parsedColor =
        remember(accentColorHex) {
            runCatching { Color(android.graphics.Color.parseColor(accentColorHex)) }.getOrDefault(NetflixRed)
        }
    val drawableRes =
        when (avatarKey) {
            "cinema_red" -> R.drawable.img_avatar_cinema_1798290076136
            "kids_cosmic" -> R.drawable.img_avatar_kids_1798290075489
            else -> null
        }

    if (drawableRes != null) {
        val previewPainter = if (LocalInspectionMode.current) painterResource(drawableRes) else null
        AsyncImage(
            model = drawableRes,
            contentDescription = "Avatar de $name",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size),
        )
    } else {
        // Stylized Netflix-like geometric smile avatar tile
        Box(
            modifier =
                modifier
                    .size(size)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                parsedColor,
                                parsedColor.copy(alpha = 0.65f),
                                Color(0xFF141418),
                            )
                        )
                    ),
            contentAlignment = Alignment.Center,
        ) {
            val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "U"
            Text(
                text = initial,
                color = Color.White,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
fun ProfilePinDialog(
    title: String,
    subtitle: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaSurface,
        title = { Text(title, color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(subtitle, color = SilverMuted, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pin = it },
                    label = { Text("PIN (4 dígitos)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("profile_pin_verify_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(pin) },
                enabled = pin.length == 4,
                colors = ButtonDefaults.buttonColors(containerColor = NetflixRed),
                modifier = Modifier.testTag("profile_pin_confirm_button"),
            ) {
                Text("Entrar", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = SilverMuted) }
        },
    )
}

@Composable
private fun ProfileEditorDialog(
    existing: UserProfileEntity?,
    customPlaylists: List<CustomPlaylistEntity>,
    canDelete: Boolean,
    onSave: (
        name: String,
        avatarKey: String,
        accentColorHex: String,
        isKids: Boolean,
        isAdmin: Boolean,
        pinInput: String?,
        preferredPlaylistId: Long?,
    ) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var selectedAvatar by remember(existing) { mutableStateOf(existing?.avatarKey ?: "cinema_red") }
    var selectedAccent by remember(existing) { mutableStateOf(existing?.accentColorHex ?: "#E50914") }
    var isKids by remember(existing) { mutableStateOf(existing?.isKids ?: false) }
    var isAdmin by remember(existing) { mutableStateOf(existing?.isAdmin ?: false) }
    var pinField by remember(existing) { mutableStateOf("") }
    var clearExistingPin by remember(existing) { mutableStateOf(false) }
    var preferredPlaylistId by remember(existing) { mutableStateOf(existing?.preferredPlaylistId) }
    var showPlaylistMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaSurface,
        title = {
            Text(
                text = if (existing == null) "Novo perfil" else "Editar perfil",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome do perfil") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("profile_name_input"),
                )

                Text("Escolha um avatar", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ProfileRepository.AVATAR_OPTIONS.forEach { opt ->
                        val active = selectedAvatar == opt.key
                        Box(
                            modifier =
                                Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (active) 2.5.dp else 1.dp,
                                        color = if (active) NetflixRed else CinemaBorder,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable {
                                        selectedAvatar = opt.key
                                        selectedAccent = opt.accentHex
                                    }
                                    .testTag("avatar_option_${opt.key}"),
                        ) {
                            ProfileAvatarArt(
                                avatarKey = opt.key,
                                accentColorHex = opt.accentHex,
                                name = name.ifBlank { opt.label },
                                size = 56.dp,
                            )
                        }
                    }
                }

                // Preferred single playlist binding
                Box {
                    val chosenName =
                        customPlaylists.firstOrNull { it.id == preferredPlaylistId }?.name
                            ?: "Automática (primeira playlist disponível)"
                    OutlinedButton(
                        onClick = { showPlaylistMenu = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text(
                            text = "Playlist padrão: $chosenName",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = TextPrimary,
                        )
                    }
                    DropdownMenu(
                        expanded = showPlaylistMenu,
                        onDismissRequest = { showPlaylistMenu = false },
                        modifier = Modifier.background(CinemaCard),
                    ) {
                        DropdownMenuItem(
                            text = { Text("Automática", color = TextPrimary) },
                            onClick = {
                                preferredPlaylistId = null
                                showPlaylistMenu = false
                            },
                        )
                        customPlaylists.forEach { pl ->
                            DropdownMenuItem(
                                text = { Text(pl.name, color = TextPrimary) },
                                onClick = {
                                    preferredPlaylistId = pl.id
                                    showPlaylistMenu = false
                                },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Perfil Infantil (Kids)", color = TextPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text("Bloqueia categorias adultas (+18) automaticamente", color = SilverMuted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = isKids,
                        onCheckedChange = {
                            isKids = it
                            if (it) isAdmin = false
                        },
                        modifier = Modifier.testTag("profile_kids_switch"),
                    )
                }

                if (!isKids) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Acesso ao Painel ADM", color = TextPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Permite importar listas, gerenciar servidores e playlists", color = SilverMuted, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = isAdmin,
                            onCheckedChange = { isAdmin = it },
                            modifier = Modifier.testTag("profile_admin_switch"),
                        )
                    }
                }

                OutlinedTextField(
                    value = pinField,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pinField = it },
                    label = {
                        Text(
                            if (existing?.hasPin == true) "Novo PIN de 4 dígitos (vazio mantém atual)"
                            else "PIN opcional (4 dígitos)"
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("profile_pin_input"),
                )

                if (existing?.hasPin == true) {
                    TextButton(
                        onClick = { clearExistingPin = !clearExistingPin },
                    ) {
                        Text(
                            text = if (clearExistingPin) "PIN será removido ao salvar" else "Remover PIN atual",
                            color = if (clearExistingPin) ElectricCyan else StatusOffline,
                        )
                    }
                }

                if (canDelete) {
                    OutlinedButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusOffline),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("delete_profile_button"),
                    ) {
                        Text("Excluir este perfil")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val pinArg: String? =
                        when {
                            pinField.isNotBlank() -> pinField
                            clearExistingPin -> ""
                            existing == null -> ""
                            else -> null
                        }
                    onSave(name, selectedAvatar, selectedAccent, isKids, isAdmin, pinArg, preferredPlaylistId)
                },
                enabled = name.isNotBlank() && (pinField.isEmpty() || pinField.length == 4),
                colors = ButtonDefaults.buttonColors(containerColor = NetflixRed),
                modifier = Modifier.testTag("save_profile_button"),
            ) {
                Text("Salvar", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = SilverMuted) }
        },
    )
}
