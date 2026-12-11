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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
    // Para que quien llama pueda mandar a la segunda pestaña desde afuera (ej. tocar una
    // mesa en Mesas y que eso mande directo a "📋 Menú", igual que openTableOrder()/
    // goToOrder() en la web) en vez de que el selector de pestañas sea 100% interno. Si no
    // se pasa [showFirst], el componente sigue manejando su propio estado como antes.
    showFirst: Boolean? = null,
    onShowFirstChange: ((Boolean) -> Unit)? = null,
    // Solo afecta el modo apilado (celular en vertical, sin firstLabel/secondLabel): por
    // defecto "first" y "second" se reparten el alto disponible según firstWeight/
    // secondWeight, aunque "first" tenga poco contenido (ej. 1 sola mesa en Cuentas por
    // cobrar) — eso dejaba un cajón con mucho espacio vacío. Con firstWrapsContent=true,
    // "first" se ajusta a su propio contenido (y ya no se encoge/estira con weight — por
    // eso debe manejar su propio límite de alto máximo con Modifier.heightIn si puede
    // crecer mucho, en vez de depender de este weight) y "second" se queda con TODO el
    // alto restante.
    firstWrapsContent: Boolean = false,
    // También solo afecta el modo apilado: en vez de repartir el alto disponible entre
    // "first" y "second" (cada uno con su propio scroll interno, a ciegas de cuánto
    // contenido tiene el otro — en Venta directa eso dejaba categorías y métodos de pago
    // cortados a la mitad, sin forma obvia de notar que había que scrollear cada mitad por
    // separado), con stackedScrollTogether=true "first" y "second" van uno debajo del otro
    // en UN solo scroll compartido, cada uno a su alto natural. Quien llama con esto en true
    // no debe poner su propio verticalScroll()/weight() dentro de first/second (ya scrollea
    // el conjunto), solo heightIn(max=...) en listas largas si hace falta un tope interno.
    stackedScrollTogether: Boolean = false,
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
            var internalShowFirst by remember { mutableStateOf(true) }
            val currentShowFirst = showFirst ?: internalShowFirst
            fun setShowFirst(v: Boolean) {
                internalShowFirst = v
                onShowFirstChange?.invoke(v)
            }
            Column(Modifier.fillMaxSize()) {
                Row {
                    FilterChip(
                        selected = currentShowFirst,
                        onClick = { setShowFirst(true) },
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
                        selected = !currentShowFirst,
                        onClick = { setShowFirst(false) },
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
                    if (currentShowFirst) first() else second()
                }
            }
        } else if (stackedScrollTogether) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                first()
                Spacer(Modifier.height(16.dp))
                second()
            }
        } else if (firstWrapsContent) {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxWidth()) { first() }
                Spacer(Modifier.height(16.dp))
                Column(Modifier.weight(1f).fillMaxWidth()) { second() }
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
