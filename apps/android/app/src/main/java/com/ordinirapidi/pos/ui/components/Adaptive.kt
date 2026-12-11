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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Dos secciones que van lado a lado (tablet/celular en horizontal, como la web en
 * pantalla ancha) o apiladas una encima de la otra (celular en vertical), según el ancho
 * disponible. Antes estas pantallas usaban un Row fijo que asumía siempre una tablet en
 * horizontal, y en un celular en vertical la grilla de mesas quedaba demasiado angosta.
 */
@Composable
fun AdaptiveTwoPane(
    modifier: Modifier = Modifier,
    breakpoint: Dp = 560.dp,
    firstWeight: Float = 1f,
    secondWeight: Float = 1f,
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
        } else {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.weight(firstWeight).fillMaxWidth()) { first() }
                Spacer(Modifier.height(16.dp))
                Column(Modifier.weight(secondWeight).fillMaxWidth()) { second() }
            }
        }
    }
}
