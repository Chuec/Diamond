package dev.galeria.feature.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.galeria.core.designsystem.ChipRow
import dev.galeria.core.designsystem.ColorRow
import dev.galeria.core.designsystem.LabeledSlider
import dev.galeria.core.designsystem.SectionCard
import dev.galeria.core.designsystem.SubtitleStyleEditor
import dev.galeria.core.designsystem.SwitchRow
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.designsystem.accentPalette
import dev.galeria.core.designsystem.hexColor
import dev.galeria.core.designsystem.percent
import dev.galeria.core.model.settings.AppSettings
import dev.galeria.core.model.settings.ThemeMode
import dev.galeria.core.model.settings.UiProfile
import dev.galeria.core.model.settings.isHexColor
import dev.galeria.core.settings.SettingsRepository
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {
    fun update(transform: (AppSettings) -> AppSettings) { viewModelScope.launch { repository.update(transform) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: AppSettings, viewModel: SettingsViewModel, onBack: () -> Unit) {
    var editing by remember { mutableStateOf<UiProfile?>(null) }
    Scaffold(topBar = {
        TopAppBar({ Text("Ajustes") }, navigationIcon = { IconButton(onBack) { Icon(Symbols.ArrowBack, "Volver") } }, colors = TopAppBarDefaults.topAppBarColors(MaterialTheme.colorScheme.background))
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).wrapContentWidth().widthIn(max = 720.dp).padding(16.dp), Arrangement.spacedBy(14.dp)) {
            SectionCard("Tema", Symbols.Palette) {
                ChipRow(
                    listOf(ThemeMode.SYSTEM to "Sistema", ThemeMode.LIGHT to "Claro", ThemeMode.DARK to "Oscuro", ThemeMode.OLED to "OLED"),
                    settings.theme.mode,
                ) { mode -> viewModel.update { it.copy(theme = it.theme.copy(mode = mode)) } }
                if (Build.VERSION.SDK_INT >= 31) SwitchRow(
                    "Colores del fondo de pantalla", "Sustituyen al color del perfil", settings.theme.useDynamicColor,
                ) { on -> viewModel.update { it.copy(theme = it.theme.copy(useDynamicColor = on)) } }
            }
            SectionCard("Perfil de interfaz", Symbols.GridView) {
                settings.profiles.forEach { p ->
                    ProfileRow(p, p.id == settings.activeProfile.id, { viewModel.update { it.copy(activeProfileId = p.id) } }, { editing = p })
                }
                TextButton({
                    editing = settings.activeProfile.copy(id = UUID.randomUUID().toString(), name = "${settings.activeProfile.name} (copia)")
                }) { Icon(Symbols.Add, null); Text("Nuevo perfil a partir del actual") }
            }
            SectionCard("Reproductor", Symbols.PlayCircle) {
                Text("Salto con doble toque", style = MaterialTheme.typography.bodyMedium)
                ChipRow(listOf(5, 10, 15, 30, 60).map { it to "$it s" }, settings.player.doubleTapSeconds) { s ->
                    viewModel.update { it.copy(player = it.player.copy(doubleTapSeconds = s)) }
                }
            }
            SectionCard("Subtítulos", Symbols.Subtitles) {
                SubtitleStyleEditor(settings.player.subtitles) { style -> viewModel.update { it.copy(player = it.player.copy(subtitles = style)) } }
            }
            SectionCard("Exportar imágenes", Symbols.PhotoSizeSelectLarge) {
                LabeledSlider("Calidad JPG y WebP", settings.export.quality.toFloat(), 50f..100f, 1f, { "${it.roundToInt()}" }) { q ->
                    viewModel.update { it.copy(export = it.export.copy(quality = q.roundToInt())) }
                }
                LabeledSlider("Límite de tamaño", settings.export.maxMegapixels.toFloat(), 50f..400f, 10f, { "${it.roundToInt()} megapíxeles" }) { m ->
                    viewModel.update { it.copy(export = it.export.copy(maxMegapixels = m.roundToInt())) }
                }
            }
        }
    }
    editing?.let { profile ->
        ProfileSheet(
            profile, isNew = settings.profiles.none { it.id == profile.id }, onDismiss = { editing = null },
            onSave = { p, isNew ->
                viewModel.update { s -> s.saveProfile(p).let { if (isNew) it.copy(activeProfileId = p.id) else it } }
                editing = null
            },
            onDelete = { viewModel.update { it.deleteProfile(profile.id) }; editing = null },
            onReset = { viewModel.update { it.resetProfile(profile.id) }; editing = null },
        )
    }
}

@Composable
private fun ProfileRow(profile: UiProfile, active: Boolean, onSelect: () -> Unit, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(active, role = Role.RadioButton, onClick = onSelect), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        RadioButton(active, null)
        Box(Modifier.size(28.dp).background(hexColor(profile.accent, MaterialTheme.colorScheme.primary), CircleShape))
        Column(Modifier.weight(1f)) {
            Text(profile.name)
            val columns = if (profile.gridColumns == 1) "1 columna" else "${profile.gridColumns} columnas"
            Text("$columns", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onEdit) { Icon(Symbols.Edit, "Editar ${profile.name}") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileSheet(
    profile: UiProfile, isNew: Boolean,
    onDismiss: () -> Unit, onSave: (UiProfile, Boolean) -> Unit, onDelete: () -> Unit, onReset: () -> Unit,
) {
    var draft by remember(profile) { mutableStateOf(profile) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(draft.name, { draft = draft.copy(name = it.take(40)) }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true)
            Text("Color de acento", style = MaterialTheme.typography.bodyMedium)
            ColorRow(accentPalette, draft.accent) { draft = draft.copy(accent = it) }
            OutlinedTextField(
                draft.accent, { draft = draft.copy(accent = it.trim().take(7)) }, Modifier.fillMaxWidth(),
                label = { Text("Color exacto") }, isError = !isHexColor(draft.accent), singleLine = true,
                supportingText = { if (!isHexColor(draft.accent)) Text("Escríbelo como #RRGGBB") },
            )
            LabeledSlider("Columnas", draft.gridColumns.toFloat(), UiProfile.MIN_COLUMNS.toFloat()..UiProfile.MAX_COLUMNS.toFloat(), 1f, { "${it.roundToInt()}" }) {
                draft = draft.copy(gridColumns = it.roundToInt())
            }
            LabeledSlider("Oscuridad de los controles del video", draft.hudOpacity, 0f..1f, 0.05f, ::percent) { draft = draft.copy(hudOpacity = it) }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                when {
                    isNew -> TextButton(onDismiss) { Text("Cancelar") }
                    UiProfile.isBuiltIn(profile.id) -> TextButton(onReset) { Text("Restablecer") }
                    else -> TextButton(onDelete) { Text("Borrar perfil") }
                }
                Button({ onSave(draft, isNew) }, enabled = isHexColor(draft.accent)) { Text("Guardar") }
            }
        }
    }
}
