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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
    onSelect: (String) -> Unit
) {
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
