@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.scannerpromax.ui.geo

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.scannerpromax.geo.AjusteFecha
import com.scannerpromax.geo.FechaEdit
import com.scannerpromax.geo.GeoPhotoMeta
import com.scannerpromax.geo.StampRenderer
import com.scannerpromax.ui.theme.ui
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Milisegundos UTC a medianoche del día (lo que usa el DatePicker de Material3) ↔ fecha. */
internal fun pickerMillis(d: LocalDate): Long = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
internal fun pickerDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()

/** Fecha y hora LOCALES que muestra la foto (su zona). */
internal fun localDateTimeOf(m: GeoPhotoMeta): LocalDateTime =
    Instant.ofEpochMilli(m.captureTimeMs).atZone(runCatching { ZoneId.of(m.timeZoneId) }.getOrDefault(ZoneId.systemDefault())).toLocalDateTime()

/** Texto del indicador «fecha editada» de la ficha: la fecha de captura real. */
internal fun fechaRealTexto(m: GeoPhotoMeta): String = "Fecha real de la toma: " + StampRenderer.dateTimeText(m.capturaRealMs, m.capturaRealZona)

/**
 * «Editar fecha y hora» de UNA foto: DatePicker y luego TimePicker de Material3 (zona horaria del dispositivo), con la
 * vista previa «antes → después» del sello. [onSave] recibe la fecha y hora elegidas.
 */
@Composable
internal fun EditarFechaDialog(m: GeoPhotoMeta, onDismiss: () -> Unit, onSave: (LocalDateTime) -> Unit) {
    val ini = remember(m.id) { localDateTimeOf(m) }
    var paso by rememberSaveable { mutableStateOf(0) }
    var dia by rememberSaveable { mutableStateOf(ini.toLocalDate().toEpochDay()) }
    val dateState = rememberDatePickerState(initialSelectedDateMillis = pickerMillis(ini.toLocalDate()))
    val timeState = rememberTimePickerState(initialHour = ini.hour, initialMinute = ini.minute, is24Hour = true)
    if (paso == 0) {
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                TextButton(enabled = dateState.selectedDateMillis != null, onClick = {
                    dia = pickerDate(dateState.selectedDateMillis ?: return@TextButton).toEpochDay(); paso = 1
                }) { Text("Siguiente: hora") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
        ) {
            DatePicker(dateState, title = { Text("Fecha de la foto ${m.codigo}", modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) })
        }
    } else {
        val elegida = LocalDateTime.of(LocalDate.ofEpochDay(dia), LocalTime.of(timeState.hour, timeState.minute))
        val (antes, despues) = FechaEdit.vistaPrevia(m, AjusteFecha.Fijar(elegida))
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Hora de la foto ${m.codigo}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    TimePicker(timeState)
                    AntesDespues(antes, despues)
                    NotaTransparencia()
                }
            },
            confirmButton = { TextButton(onClick = { onSave(elegida) }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { paso = 0 }) { Text("Atrás") } },
        )
    }
}

@Composable
private fun AntesDespues(antes: String, despues: String, codigo: String? = null) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text((codigo?.let { "$it · " } ?: "") + "Sello antes → después", color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.labelMedium)
        Text(antes, color = MaterialTheme.ui.secondaryLabel)
        Text("→ $despues", fontWeight = FontWeight.SemiBold, color = MaterialTheme.ui.label)
    }
}

@Composable
private fun NotaTransparencia() = Text(
    "El sello y la fecha de la foto exportada mostrarán la fecha elegida. El original no cambia y la fecha real de la toma " +
        "se guarda en los metadatos (XMP) y en el manifiesto del ZIP. Se puede restaurar cuando quieras.",
    color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall,
)

/** Desplazamiento escrito por el usuario: signo y cantidades (vacío = 0). null si algún número no es válido. */
internal fun desplazamiento(atrasar: Boolean, dias: String, horas: String, minutos: String): AjusteFecha.Desplazar? {
    fun n(s: String): Long? = if (s.isBlank()) 0L else s.trim().toLongOrNull()?.takeIf { it in 0..36_500 }
    val d = n(dias) ?: return null; val h = n(horas) ?: return null; val m = n(minutos) ?: return null
    val k = if (atrasar) -1 else 1
    return AjusteFecha.Desplazar(k * d, k * h, k * m)
}

/**
 * «Ajustar fecha y hora» de VARIAS fotos (lote o selección): (a) la misma fecha para todas conservando sus horas, o
 * (b) desplazarlas ±días/horas/minutos (reloj del teléfono mal puesto). Vista previa «antes → después» de la primera.
 * [onRestore] (si alguna tiene la fecha editada) vuelve todas a su fecha real.
 */
@Composable
internal fun AjustarFechaDialog(fotos: List<GeoPhotoMeta>, onDismiss: () -> Unit, onApply: (AjusteFecha) -> Unit, onRestore: (() -> Unit)? = null) {
    if (fotos.isEmpty()) return
    val primera = fotos.minWith(compareBy<GeoPhotoMeta> { it.captureTimeMs }.thenBy { it.numero })
    var misma by rememberSaveable { mutableStateOf(true) }
    var dia by rememberSaveable { mutableStateOf(localDateTimeOf(primera).toLocalDate().toEpochDay()) }
    var eligiendoDia by remember { mutableStateOf(false) }
    var atrasar by rememberSaveable { mutableStateOf(false) }
    var dias by rememberSaveable { mutableStateOf("") }
    var horas by rememberSaveable { mutableStateOf("") }
    var minutos by rememberSaveable { mutableStateOf("") }
    val ajuste: AjusteFecha? = if (misma) AjusteFecha.MismaFecha(LocalDate.ofEpochDay(dia))
    else desplazamiento(atrasar, dias, horas, minutos)?.takeUnless { it.vacio }
    val editadas = fotos.count { it.fechaEditada }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajustar fecha y hora (${fotos.size})") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(misma, { misma = true }, { Text("Misma fecha") })
                    FilterChip(!misma, { misma = false }, { Text("Desplazar") })
                }
                if (misma) {
                    Text("Todas pasan a este día; cada una conserva su hora.", color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(LocalDate.ofEpochDay(dia).let { "%02d/%02d/%04d".format(it.dayOfMonth, it.monthValue, it.year) }, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { eligiendoDia = true }) { Text("Cambiar día") }
                    }
                } else {
                    Text("Útil si el reloj del teléfono estaba mal: se suma o resta lo mismo a todas.", color = MaterialTheme.ui.secondaryLabel, style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(!atrasar, { atrasar = false }, { Text("+ Adelantar") })
                        FilterChip(atrasar, { atrasar = true }, { Text("− Atrasar") })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val num = KeyboardOptions(keyboardType = KeyboardType.Number)
                        OutlinedTextField(dias, { dias = it.filter(Char::isDigit).take(5) }, label = { Text("Días") }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                        OutlinedTextField(horas, { horas = it.filter(Char::isDigit).take(5) }, label = { Text("Horas") }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                        OutlinedTextField(minutos, { minutos = it.filter(Char::isDigit).take(6) }, label = { Text("Min") }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
                    }
                }
                if (ajuste != null) {
                    val (antes, despues) = FechaEdit.vistaPrevia(primera, ajuste)
                    AntesDespues(antes, despues, primera.codigo)
                } else Text("Escribe cuánto desplazar.", color = MaterialTheme.ui.secondaryLabel)
                NotaTransparencia()
                if (onRestore != null && editadas > 0) TextButton(onClick = onRestore) { Text("Restaurar fecha original ($editadas)") }
            }
        },
        confirmButton = { TextButton(enabled = ajuste != null, onClick = { ajuste?.let(onApply) }) { Text("Aplicar a ${fotos.size}") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
    if (eligiendoDia) {
        val st = rememberDatePickerState(initialSelectedDateMillis = pickerMillis(LocalDate.ofEpochDay(dia)))
        DatePickerDialog(
            onDismissRequest = { eligiendoDia = false },
            confirmButton = { TextButton(onClick = { st.selectedDateMillis?.let { dia = pickerDate(it).toEpochDay() }; eligiendoDia = false }) { Text("Aceptar") } },
            dismissButton = { TextButton(onClick = { eligiendoDia = false }) { Text("Cancelar") } },
        ) { DatePicker(st) }
    }
}
