package com.ordinirapidi.pos.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.Muted
import com.ordinirapidi.pos.ui.theme.Surface2

/**
 * Dos secciones que van lado a lado (tablet/celular en horizontal, como la web en
 * pantalla ancha) o, en celular vertical, según se pidan "firstLabel"/"secondLabel":
 * - si se pasan los dos: un selector tipo .module-switch de la web ("🗺️ Mesas"/"📋 Menú")
 *   que muestra UNA sola sección a la vez a pantalla completa (igual que switch-floor-btn/
 *   switch-order-btn en docs/index.html). Así cada sección tiene todo el alto disponible
 *   en vez de repartirse un porcentaje fijo entre las dos — que es lo que dejaba la grilla
 *   de productos del Menú con alto cero (invisible) en Mesas, apenas el resto del contenido
 *   (categorías, barra de admin) ya ocupaba más que su parte del reparto.
 * - si no se pasan (compatibilidad con pantallas que sí quieren ver ambas apiladas, como
 *   Caja): se apilan una encima de la otra repartiendo el alto según los "weight".
 */
@Composable
fun AdaptiveTwoPane(
    modifier: Modifier = Modifier,
    breakpoint: Dp = 560.dp,
    firstWeight: Float = 1f,
    secondWeight: Float = 1f,
    firstLabel: String? = null,
    secondLabel: String? = null,
    first: @Composable ColumnScope.() -> Unit,
    second: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth >= breakpoint) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(firstWeight).fillMaxHeight()) { first() }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(secondWeight).fillMaxHeight()) { second() }
            }
        } else if (firstLabel != null && secondLabel != null) {
            var showFirst by remember { mutableStateOf(true) }
            Column(Modifier.fillMaxSize()) {
                Row {
                    FilterChip(
                        selected = showFirst,
                        onClick = { showFirst = true },
                        label = { androidx.compose.material3.Text(firstLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent,
                            selectedLabelColor = Color.White,
                            containerColor = Surface2,
                            labelColor = Muted
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = !showFirst,
                        onClick = { showFirst = false },
                        label = { androidx.compose.material3.Text(secondLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent,
                            selectedLabelColor = Color.White,
                            containerColor = Surface2,
                            labelColor = Muted
                        )
                    )
                }
                Spacer(Modifier.height(10.dp))
                Column(Modifier.weight(1f).fillMaxWidth()) {
                    if (showFirst) first() else second()
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.weight(firstWeight).fillMaxWidth()) { first() }
                Spacer(Modifier.height(16.dp))
                Column(Modifier.weight(secondWeight).fillMaxWidth()) { second() }
            }
        }
    }
}
