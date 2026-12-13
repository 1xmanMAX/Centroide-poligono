package com.scannerpromax.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.scannerpromax.ui.theme.ui

/** Área táctil mínima (Material / WCAG): 48 dp aunque el elemento se vea más pequeño. */
val MinTouchTarget: Dp = 48.dp

/**
 * Cápsula de filtro (carpetas de Inicio, categorías de la Bóveda): se ve de ~34 dp de alto, pero el área táctil llega a
 * 48 dp (relleno vertical transparente). Selección única: [Role.Tab] con estado «seleccionado» para TalkBack.
 */
@Composable
fun PillChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ui = MaterialTheme.ui
    Box(
        modifier
            .heightIn(min = MinTouchTarget)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick, indication = null, interactionSource = null),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) ui.onAccent else ui.label,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (selected) ui.accent else ui.card)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

/**
 * Botón «•••» discreto (tarjetas): círculo visual de [visualSize] y área táctil de 48 dp. Con [MoreMenu] dentro del
 * mismo Box, el menú se ancla aquí.
 */
@Composable
fun CompactMoreButton(contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier, visualSize: Dp = 32.dp) {
    val ui = MaterialTheme.ui
    Box(
        modifier
            .size(MinTouchTarget)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(visualSize).clip(CircleShape).background(Color.Transparent), contentAlignment = Alignment.Center) {
            Icon(AppIcons.More, contentDescription = null, tint = ui.secondaryLabel, modifier = Modifier.size(18.dp))
        }
    }
}

/** Botón de texto (enlace) con área táctil de 48 dp: «Copiar», «Usar la clave de recuperación»… */
@Composable
fun TextLinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.ui.accent,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    androidx.compose.foundation.layout.Row(
        modifier
            .heightIn(min = MinTouchTarget)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
        }
        Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
    }
}
