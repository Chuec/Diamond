package dev.galeria.feature.gallery

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.galeria.core.model.library.DateFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal fun DateFilter.label(): String = when (this) {
    DateFilter.Any -> "Fecha"
    is DateFilter.LastDays -> when (days) { 1 -> "Hoy"; 365 -> "Último año"; else -> "Últimos $days días" }
    is DateFilter.Range -> {
        val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
        if (from == to) from.format(format) else "${from.format(format)} – ${to.format(format)}"
    }
}

// El selector de Material trabaja siempre en UTC; convertir con la zona del móvil desplazaría un día.
private fun LocalDate.toPickerMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.toPickerDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RangeDialog(initial: DateFilter.Range?, onDismiss: () -> Unit, onPick: (DateFilter.Range) -> Unit) {
    val state = rememberDateRangePickerState(initial?.from?.toPickerMillis(), initial?.to?.toPickerMillis())
    val from = state.selectedStartDateMillis?.toPickerDate()
    DatePickerDialog(
        onDismiss,
        confirmButton = {
            // Con un solo día marcado, el rango es ese día.
            TextButton({ from?.let { onPick(DateFilter.Range(it, state.selectedEndDateMillis?.toPickerDate() ?: it)) } }, enabled = from != null) { Text("Aplicar") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    ) {
        DateRangePicker(
            state, Modifier.weight(1f),
            title = { Text("Elige el primer y el último día", Modifier.padding(start = 24.dp, top = 16.dp), style = MaterialTheme.typography.labelLarge) },
        )
    }
}
