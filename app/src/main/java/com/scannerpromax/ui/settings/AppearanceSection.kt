package com.scannerpromax.ui.settings

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scannerpromax.data.AppSettings
import com.scannerpromax.ui.components.AppIcons
import com.scannerpromax.ui.components.InsetGroup
import com.scannerpromax.ui.components.SegmentedControl
import com.scannerpromax.ui.components.ToggleRow
import com.scannerpromax.ui.theme.AccentPalette
import com.scannerpromax.ui.theme.PillShape
import com.scannerpromax.ui.theme.SystemGray
import com.scannerpromax.ui.theme.ThemeMode
import com.scannerpromax.ui.theme.accentRolesFor
import com.scannerpromax.ui.theme.ui

/** Paletas visibles en este dispositivo: «Dinámico» solo en Android 12+. */
internal fun visiblePalettes(dynamicAvailable: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S): List<AccentPalette> =
    if (dynamicAvailable) AccentPalette.entries.toList() else AccentPalette.fixed

/** Texto del valor de la fila «Apariencia» en Ajustes: «Sistema · Azul». */
internal fun appearanceSummary(s: AppSettings): String = ThemeMode.of(s.darkTheme).label + " · " + s.accent.label

/**
 * Ajustes › Apariencia: vista previa en vivo, modo (segmentado Sistema | Claro | Oscuro), color de acento (muestras
 * circulares con ✓) y «Negro puro (AMOLED)». Todo se guarda al tocar y la app entera cambia al instante (MainActivity lee
 * los ajustes como estado y recompone el tema).
 */
@Composable
internal fun AppearanceContent(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    dynamicAvailable: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
) {
    InsetGroup(header = "Vista previa") {
        // Maqueta: TalkBack la anuncia como una sola cosa, no como documentos reales.
        item { ThemePreview(Modifier.padding(14.dp).clearAndSetSemantics { contentDescription = "Vista previa del tema" }) }
    }
    InsetGroup(
        header = "Modo",
        footer = "Sistema sigue el modo claro u oscuro del teléfono (y su horario, si lo tienes programado).",
    ) {
        item {
            val modes = ThemeMode.entries
            SegmentedControl(
                options = modes.map { it.label },
                selectedIndex = modes.indexOf(ThemeMode.of(settings.darkTheme)),
                onSelect = { i -> onUpdate { it.copy(darkTheme = modes[i].darkOrNull) } },
                modifier = Modifier.padding(12.dp),
            )
        }
    }
    InsetGroup(
        header = "Color de acento",
        footer = (if (dynamicAvailable) "Dinámico toma los colores de tu fondo de pantalla (Material You). " else "") +
            "Cada color tiene su versión clara y oscura, con el contraste de lectura asegurado. " +
            "La cámara y el visor siguen oscuros, con el acento elegido.",
    ) {
        item {
            AccentSwatches(
                palettes = visiblePalettes(dynamicAvailable),
                selected = settings.accent.takeIf { it != AccentPalette.DINAMICO || dynamicAvailable } ?: AccentPalette.DEFAULT,
                onSelect = { p -> onUpdate { it.copy(accent = p) } },
            )
        }
    }
    // Solo tiene efecto en oscuro: con el modo Claro fijo se desactiva (con Sistema puede tocar de noche).
    val lightOnly = settings.darkTheme == false
    InsetGroup(footer = "En modo oscuro, el fondo pasa a negro puro: ahorra batería en pantallas OLED/AMOLED.") {
        item {
            ToggleRow(
                "Negro puro (AMOLED)",
                icon = AppIcons.Moon,
                iconTint = SystemGray,
                checked = settings.pureBlack,
                enabled = !lightOnly,
                subtitle = if (lightOnly) "Solo en modo oscuro" else null,
                onCheckedChange = { v -> onUpdate { it.copy(pureBlack = v) } },
            )
        }
    }
}

/** Muestras circulares tocables (44 dp) con el nombre debajo; la elegida lleva ✓ y un aro. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccentSwatches(
    palettes: List<AccentPalette>,
    selected: AccentPalette,
    onSelect: (AccentPalette) -> Unit,
) {
    val ui = MaterialTheme.ui
    val context = LocalContext.current
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Start,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        palettes.forEach { p ->
            val roles = remember(p, ui.isDark, context) { accentRolesFor(p, ui.isDark, context) }
            val isSel = p == selected
            Column(
                Modifier
                    .width(76.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .selectable(selected = isSel, role = Role.RadioButton) { onSelect(p) }
                    .semantics { contentDescription = "Color ${p.label}" + if (isSel) ", elegido" else "" }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(50.dp)
                        .border(if (isSel) 2.5.dp else 0.dp, if (isSel) roles.primary else Color.Transparent, CircleShape)
                        .padding(4.dp)
                        .clip(CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (p == AccentPalette.DINAMICO) {
                        // tres tonos del fondo de pantalla en sectores
                        Canvas(Modifier.size(42.dp)) {
                            drawArc(roles.primary, 90f, 180f, true, Offset.Zero, Size(size.width, size.height))
                            drawArc(roles.tertiary, 270f, 90f, true, Offset.Zero, Size(size.width, size.height))
                            drawArc(roles.primaryContainer, 0f, 90f, true, Offset.Zero, Size(size.width, size.height))
                        }
                    } else {
                        Box(Modifier.size(42.dp).background(roles.primary))
                    }
                    if (isSel) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(roles.onPrimary.copy(alpha = 0.18f)))
                        Icon(AppIcons.Check, contentDescription = null, tint = roles.onPrimary, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (p == AccentPalette.DINAMICO) "Dinámico" else p.label,
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    color = if (isSel) ui.label else ui.secondaryLabel,
                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

/**
 * Maqueta mínima con el tema actual: barra con título y acción, chip elegido y sin elegir, tarjeta con texto principal y
 * secundario, interruptor y botón principal. Se recompone con el tema, así que refleja cada cambio al instante.
 */
@Composable
internal fun ThemePreview(modifier: Modifier = Modifier) {
    val ui = MaterialTheme.ui
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ui.groupedBackground)
            .border(0.5.dp, ui.separator, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Documentos", style = MaterialTheme.typography.titleMedium, color = ui.label, modifier = Modifier.weight(1f))
            Text("Ajustes", style = MaterialTheme.typography.bodyMedium, color = ui.accent)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PreviewChip("Todas", selected = true)
            PreviewChip("Facturas", selected = false)
            PreviewChip("Obra", selected = false)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(ui.card)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIcons.Document, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Contrato de obra", style = MaterialTheme.typography.titleSmall, color = ui.label)
                Text("3 páginas · hoy", style = MaterialTheme.typography.bodySmall, color = ui.secondaryLabel)
            }
            com.scannerpromax.ui.components.IosSwitch(checked = true, onCheckedChange = null)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(PillShape)
                .background(ui.accent),
            contentAlignment = Alignment.Center,
        ) {
            Text("Escanear", style = MaterialTheme.typography.labelLarge, color = ui.onAccent)
        }
    }
}

@Composable
private fun PreviewChip(text: String, selected: Boolean) {
    val ui = MaterialTheme.ui
    // Igual que las cápsulas reales de Inicio y la Bóveda (PillChip): elegida en el acento.
    Box(
        Modifier
            .clip(PillShape)
            .background(if (selected) ui.accent else ui.card)
            .then(if (selected) Modifier else Modifier.border(0.5.dp, ui.opaqueSeparator, PillShape))
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(text, fontSize = 13.sp, color = if (selected) ui.onAccent else ui.label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}
