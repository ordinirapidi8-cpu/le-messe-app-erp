// Copia exacta de apps/android/.../ui/components/Adaptive.kt — 100% portable tal cual (no usa
// ninguna API de Android), solo cambia el paquete.
package com.ordinirapidi.pos.desktop.ui.components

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

@Composable
fun AdaptiveTwoPane(
    modifier: Modifier = Modifier,
    breakpoint: Dp = 560.dp,
    firstWeight: Float = 1f,
    secondWeight: Float = 1f,
    firstLabel: String? = null,
    secondLabel: String? = null,
    showFirst: Boolean? = null,
    onShowFirstChange: ((Boolean) -> Unit)? = null,
    firstWrapsContent: Boolean = false,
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
