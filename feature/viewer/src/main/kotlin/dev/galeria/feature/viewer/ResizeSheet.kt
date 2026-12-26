package dev.galeria.feature.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.galeria.core.designsystem.Symbols
import dev.galeria.core.model.MediaEntry
import dev.galeria.core.model.image.ExportFormat
import dev.galeria.core.model.image.FitMode
import dev.galeria.core.model.image.ScaleTarget
import dev.galeria.core.model.image.Verdict
import dev.galeria.core.model.image.VerdictReason
import dev.galeria.media.image.ScaleQuality
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResizeSheet(item: MediaEntry, viewModel: ResizeViewModel, onDismiss: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(item.uri) { viewModel.open(item) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Text(if (viewModel.convert) "Cambiar formato" else "Reescalar", style = MaterialTheme.typography.titleLarge)
            state.source?.let { Text("Original: ${it.width} × ${it.height}", style = MaterialTheme.typography.bodyMedium) }
            if (viewModel.convert) FormatOptions(state, viewModel) else SizeOptions(state, viewModel)
            EstimateCard(state)
            // Al reescalar no se elige formato, salvo que el original no pueda con ese tamaño.
            if (!viewModel.convert && state.format != ExportFormat.PNG && state.estimate?.reason in setOf(VerdictReason.RAM, VerdictReason.DIMENSIONS))
                OutlinedButton({ viewModel.change { it.copy(format = ExportFormat.PNG) } }, Modifier.fillMaxWidth()) { Text("Guardar en PNG") }
            state.message?.let { Text(it) }
            val progress = state.progress
            if (progress == null) {
                Button(viewModel::export, Modifier.fillMaxWidth(), enabled = state.estimate.let { it != null && it.verdict != Verdict.BLOCKED }) {
                    Text("Guardar copia")
                }
            } else {
                LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
                OutlinedButton(viewModel::cancel, Modifier.fillMaxWidth()) { Text("Cancelar (${(progress * 100).toInt()} %)") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SizeOptions(state: ResizeState, vm: ResizeViewModel) {
    val enabled = state.progress == null
    @Composable
    fun chip(label: String, selected: Boolean, change: (ResizeState) -> ResizeState) =
        FilterChip(selected, { vm.change(change) }, { Text(label) }, enabled = enabled)

    @Composable
    fun chips(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }

    chips {
        state.settings.presets.forEach { p ->
            val t = ScaleTarget.Preset(p.shortSide)
            chip(p.name, state.target == t) { it.copy(target = t) }
        }
        state.settings.factors.forEach { f ->
            val t = ScaleTarget.Factor(f)
            chip("${f.toString().removeSuffix(".0")}x", state.target == t) { it.copy(target = t) }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
        OutlinedTextField(state.widthText, vm::setWidth, Modifier.weight(1f), enabled, label = { Text("Ancho") }, singleLine = true, keyboardOptions = keyboard)
        IconToggleButton(state.lockAspect, { on -> vm.change { it.copy(lockAspect = on) } }, enabled = enabled) {
            Icon(if (state.lockAspect) Symbols.Lock else Symbols.LockOpen, "Mantener proporción")
        }
        OutlinedTextField(state.heightText, vm::setHeight, Modifier.weight(1f), enabled, label = { Text("Alto") }, singleLine = true, keyboardOptions = keyboard)
    }
    if (!state.lockAspect) chips {
        chip("Ajustar", state.fit == FitMode.FIT) { it.copy(fit = FitMode.FIT) }
        chip("Recortar", state.fit == FitMode.CROP) { it.copy(fit = FitMode.CROP) }
        chip("Estirar", state.fit == FitMode.STRETCH) { it.copy(fit = FitMode.STRETCH) }
    }
    chips {
        chip("Rápido", state.quality == ScaleQuality.FAST) { it.copy(quality = ScaleQuality.FAST) }
        chip("Nítido", state.quality == ScaleQuality.SHARP) { it.copy(quality = ScaleQuality.SHARP) }
    }
}

@Composable
private fun FormatOptions(state: ResizeState, vm: ResizeViewModel) {
    val enabled = state.progress == null
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ExportFormat.entries.forEach { f ->
            FilterChip(state.format == f, { vm.change { it.copy(format = f) } }, { Text(f.label()) }, enabled = enabled && f.mimeType != state.sourceMime)
        }
    }
    if (state.format.needsFullBitmap) {
        Text("Calidad: ${state.settings.quality} %", style = MaterialTheme.typography.bodyMedium)
        Slider(state.settings.quality.toFloat(), { q -> vm.change { it.copy(settings = it.settings.copy(quality = q.toInt())) } }, enabled = enabled, valueRange = 10f..100f)
    }
    val note = when {
        state.sourceMime == "image/gif" -> "Se guarda solo el primer fotograma de la animación."
        state.format == ExportFormat.JPEG && state.sourceMime in setOf("image/png", "image/webp") -> "JPG no admite transparencia: esas zonas quedarán en blanco."
        else -> null
    }
    note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}

private fun ExportFormat.label() = if (this == ExportFormat.JPEG) "JPG" else name

@Composable
private fun EstimateCard(state: ResizeState) {
    val plan = state.plan
    val estimate = state.estimate
    val (color, title) = when (estimate?.verdict) {
        Verdict.SAFE -> Color(0xFF2E7D32) to "Seguro"
        Verdict.WARNING -> Color(0xFFB26A00) to "Con precaución"
        Verdict.BLOCKED -> Color(0xFFB3261E) to "Bloqueado"
        null -> if (state.source == null) return else Color(0xFFB3261E) to "Medida no válida"
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = color, contentColor = Color.White)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (plan != null && estimate != null) {
                Text("${plan.output.width} × ${plan.output.height} px  ·  ${state.format.label()}")
                Text("Archivo: ≈ ${megabytes(estimate.fileBytes)}  ·  RAM: ≈ ${megabytes(estimate.ramBytes)}")
                advice(estimate.verdict, estimate.reason, state.format)?.let { Text(it) }
            }
        }
    }
}

private fun advice(verdict: Verdict, reason: VerdictReason?, format: ExportFormat): String? = when (reason) {
    null -> null
    VerdictReason.DIMENSIONS -> "${format.name} no admite lados tan grandes. Prueba con PNG."
    VerdictReason.MEGAPIXELS -> "Supera el límite de megapíxeles configurado."
    VerdictReason.RAM -> when {
        verdict == Verdict.WARNING -> "Usará buena parte de la memoria libre. Cierra otras apps si falla."
        format.needsFullBitmap -> "No cabe en la memoria libre. PNG se escribe por franjas y sí puede funcionar."
        else -> "No cabe en la memoria libre."
    }
    VerdictReason.STORAGE -> if (verdict == Verdict.WARNING) "El archivo resultante será muy pesado." else "No hay espacio suficiente en el dispositivo."
}

private fun megabytes(bytes: Long): String {
    val mb = bytes / 1_048_576.0
    return String.format(Locale.getDefault(), if (mb < 10) "%.1f MB" else "%.0f MB", mb)
}
