package com.ordinirapidi.pos.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ordinirapidi.pos.ui.theme.catColor
import com.ordinirapidi.pos.ui.theme.catIcon

/**
 * Igual que .cat-grid/.cat-chip en la web (docs/index.html): bloques de color sólido de 3
 * columnas, cada uno con su ícono, nombre y conteo — no los FilterChip chicos que se usaban
 * antes acá, que no se parecían en nada a la web.
 */
@Composable
fun CategoryTileGrid(
    categories: List<String>,
    counts: Map<String, Int>,
    selected: String?,
    countLabel: (Int) -> String,
    onSelect: (String) -> Unit,
    // Por defecto (Mesas, sin tocar nada ahí): grilla de 3 columnas, cada tarjeta con
    // ícono/nombre/conteo apilados verticalmente. Con compact=true (pedido del usuario para
    // Venta directa, donde el carrito/pago necesitan más espacio): una sola columna, una
    // categoría abajo de la otra, cada una una barra angosta con ícono+nombre+conteo en UNA
    // sola fila en vez de una tarjeta alta.
    compact: Boolean = false
) {
    if (compact) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            categories.forEach { cat ->
                val color = catColor(categories.indexOf(cat))
                val isSelected = cat == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(color)
                        .then(
                            if (isSelected) Modifier.border(2.dp, Color.White, RoundedCornerShape(10.dp))
                            else Modifier
                        )
                        .clickable { onSelect(cat) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(catIcon(cat), color = Color.White, fontSize = 14.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        cat,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        countLabel(counts[cat] ?: 0),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 10.sp
                    )
                }
            }
        }
        return
    }
    Column {
        categories.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { cat ->
                    val color = catColor(categories.indexOf(cat))
                    val isSelected = cat == selected
                    Column(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(color)
                            .then(
                                if (isSelected) Modifier.border(2.dp, Color.White, RoundedCornerShape(12.dp))
                                else Modifier
                            )
                            .clickable { onSelect(cat) }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(catIcon(cat), color = Color.White, fontSize = 16.sp)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            cat,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 2
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            countLabel(counts[cat] ?: 0),
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 10.sp
                        )
                    }
                }
                // Si la última fila queda incompleta (ej. 8 categorías = 2 filas de 3 + 1
                // suelta), rellena con espacio vacío para que esa última tarjeta no se estire
                // sola a ocupar toda la fila.
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
