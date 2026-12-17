// Espejo de apps/android/.../ui/mesas/MesasScreen.kt + MesasViewModel.kt, fusionados acá en un
// solo Composable (Compose Desktop no tiene androidx.lifecycle.ViewModel — el estado de pantalla
// vive en "remember", que en una app de una sola ventana dura todo lo que dura la pantalla).
//
// Portado acá, a paridad con nativo: zonas, grilla de mesas con color según tiempo abierta, tomar
// pedido (categorías + productos + carrito), enviar a cocina (con impresión real de comanda en
// tickeras de red), dar la cuenta (con impresión real de la cuenta), agregar/eliminar/mover/
// fusionar mesa, alta/edición/borrado de productos del menú (con receta, combo y foto),
// administrar categorías (renombrar/mover productos/borrar).
//
// Única diferencia real frente a Android (ver print/Printing.kt): acá solo imprime de verdad una
// tickera conectada por IP/red (connType "ip") — Bluetooth y USB son APIs específicas de Android,
// no existen en un JVM de escritorio puro. El pedido/la cuenta igual quedan guardados en
// Firestore aunque la tickera configurada no sea de red o falle al imprimir.
package com.ordinirapidi.pos.desktop.ui.mesas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ordinirapidi.pos.desktop.data.BcvRateProvider
import com.ordinirapidi.pos.desktop.data.ComboItem
import com.ordinirapidi.pos.desktop.data.DesktopImageUtil
import com.ordinirapidi.pos.desktop.data.DesktopRepository
import com.ordinirapidi.pos.desktop.data.InventoryItem
import com.ordinirapidi.pos.desktop.data.MenuItem
import com.ordinirapidi.pos.desktop.data.OrderLine
import com.ordinirapidi.pos.desktop.data.RecipeLine
import com.ordinirapidi.pos.desktop.data.RestaurantTable
import com.ordinirapidi.pos.desktop.data.bsSubline
import com.ordinirapidi.pos.desktop.data.effectiveBcvRate
import com.ordinirapidi.pos.desktop.data.elapsedMinutes
import com.ordinirapidi.pos.desktop.print.buildComandaText
import com.ordinirapidi.pos.desktop.print.buildCuentaText
import com.ordinirapidi.pos.desktop.print.groupOrderForPrinters
import com.ordinirapidi.pos.desktop.print.tryAutoPrintComanda
import com.ordinirapidi.pos.desktop.print.tryAutoPrintFactura
import com.ordinirapidi.pos.desktop.ui.components.AdaptiveTwoPane
import com.ordinirapidi.pos.desktop.ui.components.CategoryTileGrid
import com.ordinirapidi.pos.desktop.ui.components.ProductImage
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.Border
import com.ordinirapidi.pos.ui.theme.Crit
import com.ordinirapidi.pos.ui.theme.Light
import com.ordinirapidi.pos.ui.theme.Muted
import com.ordinirapidi.pos.ui.theme.Ok
import com.ordinirapidi.pos.ui.theme.Surface
import com.ordinirapidi.pos.ui.theme.Surface2
import com.ordinirapidi.pos.ui.theme.TableFresh
import com.ordinirapidi.pos.ui.theme.TableFreshBorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ZONES = listOf("Comedor", "Patio")

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)
private fun pct(rate: Double): String {
    val p = rate * 100
    return if (p == p.toInt().toDouble()) "${p.toInt()}" else String.format(Locale.US, "%.1f", p)
}

private data class TableStyle(val bg: Color, val border: Color, val text: Color, val label: String)

private fun tableStyle(table: RestaurantTable): TableStyle {
    if (table.status == "cuenta") return TableStyle(Ok, Ok, Color.White, "pedir cuenta")
    if (table.status != "ocupada") return TableStyle(Surface2, Border, Muted, "libre")
    val min = elapsedMinutes(table)
    val label = when {
        min == null -> table.status
        min < 60 -> "$min min"
        else -> "${min / 60}:${(min % 60).toString().padStart(2, '0')}"
    }
    return when {
        min == null || min < 15 -> TableStyle(TableFresh, TableFreshBorder, Color.White, label)
        min < 40 -> TableStyle(Accent, Accent, Color.White, label)
        else -> TableStyle(Crit, Crit, Color.White, label)
    }
}

@Composable
fun MesasScreen(role: String) {
    val scope = rememberCoroutineScope()
    val tables by DesktopRepository.tables.collectAsState()
    val menu by DesktopRepository.menu.collectAsState()
    val inventory by DesktopRepository.inventory.collectAsState()
    val config by DesktopRepository.restaurantConfig.collectAsState()
    val printers by DesktopRepository.printers.collectAsState()
    val apiBcvRate by BcvRateProvider.apiRate.collectAsState()
    val bcvRate = effectiveBcvRate(config, apiBcvRate)
    val isAdmin = role == "admin"

    var selectedZone by remember { mutableStateOf("Comedor") }
    var selectedTableId by remember { mutableStateOf("") }
    val draftOrders = remember { mutableStateMapOf<String, List<OrderLine>>() }
    var lastSent by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var showMenuPane by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }

    var editingProduct by remember { mutableStateOf<MenuItem?>(null) }
    var showProductForm by remember { mutableStateOf(false) }
    var showCategoryManage by remember { mutableStateOf(false) }
    var deletingProduct by remember { mutableStateOf<MenuItem?>(null) }
    var tableActionsFor by remember { mutableStateOf<RestaurantTable?>(null) }
    var deletingTable by remember { mutableStateOf<RestaurantTable?>(null) }
    var continuingOrderFor by remember { mutableStateOf<RestaurantTable?>(null) }
    var cuentaFor by remember { mutableStateOf<RestaurantTable?>(null) }
    var mergingTable by remember { mutableStateOf<RestaurantTable?>(null) }

    LaunchedEffectBanner(banner) { banner = null }

    val zoneTables = tables.filter { it.zone.ifBlank { "Comedor" } == selectedZone }
    val selectedTable = tables.find { it.id == selectedTableId }
    val categories = menu.map { it.category }.distinct()
    val activeCategory = selectedCategory ?: categories.firstOrNull()
    val order = draftOrders[selectedTableId].orEmpty()
    val taxRate = config?.taxRate ?: 0.16
    val subtotal = order.sumOf { it.qty * it.price }
    val tax = subtotal * taxRate
    val total = subtotal + tax

    fun addItem(item: MenuItem) {
        val lines = draftOrders[selectedTableId]?.toMutableList() ?: mutableListOf()
        val idx = lines.indexOfFirst { it.name == item.name }
        if (idx >= 0) lines[idx] = lines[idx].copy(qty = lines[idx].qty + 1)
        else lines.add(OrderLine(name = item.name, qty = 1, price = item.price, description = item.description))
        draftOrders[selectedTableId] = lines
    }

    fun decrementLine(index: Int) {
        val lines = draftOrders[selectedTableId]?.toMutableList() ?: return
        if (index !in lines.indices) return
        val line = lines[index]
        if (line.qty > 1) lines[index] = line.copy(qty = line.qty - 1) else lines.removeAt(index)
        draftOrders[selectedTableId] = lines
    }

    fun removeLine(index: Int) {
        val lines = draftOrders[selectedTableId]?.toMutableList() ?: return
        if (index in lines.indices) lines.removeAt(index)
        draftOrders[selectedTableId] = lines
    }

    fun sendToKitchen() {
        val lines = draftOrders[selectedTableId].orEmpty()
        if (lines.isEmpty()) return
        val tableLabel = selectedTable?.label ?: selectedTableId
        val menuByName = menu.associateBy { it.name }
        val tableId = selectedTableId
        val printersNow = printers
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                DesktopRepository.sendOrderToKitchen(tableId, tableLabel, lines, menuByName)
            }
            result.onFailure { banner = it.message ?: "No se pudo enviar el pedido." }
            // Igual que en Android: apenas se confirma el envío, se imprime la comanda directo
            // en la tickera de Cocina y/o Bar que corresponda. Un fallo de impresión (tickera
            // no configurada, apagada o Bluetooth/USB sin soportar acá) nunca bloquea el envío:
            // el pedido ya quedó guardado en kitchenTickets de todas formas.
            if (result.isSuccess) {
                withContext(Dispatchers.IO) {
                    val groups = groupOrderForPrinters(lines, menuByName, printersNow)
                    groups.forEach { group ->
                        if (group.printer != null) {
                            tryAutoPrintComanda(group.printer, buildComandaText(tableLabel, group.items))
                        }
                    }
                }
            }
        }
        draftOrders[tableId] = emptyList()
        lastSent = tableLabel
    }

    AdaptiveTwoPane(
        modifier = Modifier.padding(16.dp),
        // Igual que en Android: el modo "lado a lado" se deja fuera de rango a propósito, el
        // selector tipo pestaña ("🗺️ Mesas"/"📋 Menú") se usa siempre.
        breakpoint = 100000.dp,
        firstWeight = 2f,
        secondWeight = 1.3f,
        firstLabel = "🗺️ Mesas",
        secondLabel = "📋 Menú",
        showFirst = !showMenuPane,
        onShowFirstChange = { showMenuPane = !it },
        first = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZONES.forEach { zone ->
                        val count = tables.count { it.zone.ifBlank { "Comedor" } == zone }
                        FilterChip(
                            selected = zone == selectedZone,
                            onClick = { selectedZone = zone },
                            label = { Text("$zone ($count)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Accent, selectedLabelColor = Color.White,
                                containerColor = Surface2, labelColor = Muted
                            )
                        )
                    }
                }
                if (isAdmin) {
                    FilledIconButton(onClick = {
                        scope.launch {
                            DesktopRepository.addTable(selectedZone).onFailure { banner = it.message }
                        }
                    }) { Icon(Icons.Filled.Add, contentDescription = "Agregar mesa") }
                }
            }
            Spacer(Modifier.height(12.dp))
            banner?.let {
                Text(it, color = Crit, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(zoneTables, key = { it.id }) { table ->
                    val isSelected = table.id == selectedTableId
                    val style = tableStyle(table)
                    Box(Modifier.aspectRatio(1f)) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(style.bg)
                                .border(if (isSelected) 3.dp else 2.dp, if (isSelected) Light else style.border, RoundedCornerShape(14.dp))
                                .clickable {
                                    if (table.status == "libre") {
                                        selectedTableId = table.id
                                        showMenuPane = true
                                    } else {
                                        continuingOrderFor = table
                                    }
                                }
                                .padding(10.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(table.label, color = style.text, style = MaterialTheme.typography.titleSmall)
                            Text(style.label, color = style.text, style = MaterialTheme.typography.labelSmall)
                        }
                        if (isAdmin || table.status != "libre") {
                            Text(
                                "⋮", color = style.text, style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.align(Alignment.TopEnd).clickable { tableActionsFor = table }.padding(4.dp)
                            )
                        }
                    }
                }
            }
        },
        second = {
            Text("Pedido — ${selectedTable?.label ?: selectedTableId.ifBlank { "(elegí una mesa)" }}", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            if (isAdmin) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { editingProduct = null; showProductForm = true }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                        Text("➕ Nuevo producto", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(onClick = { showCategoryManage = true }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                        Text("🗂️ Categorías", color = Light, style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // Cuántas columnas entran en el ancho real de este panel (el mismo cálculo que
                // GridCells.Adaptive(minSize = 150.dp) hacía, pero a mano): se necesita un número
                // fijo de columnas porque la grilla de productos ya NO es un LazyVerticalGrid
                // propio (ver nota abajo del porqué) — ahora son Row/Column normales, que no
                // calculan columnas solas como sí hace GridCells.Adaptive.
                val cartWidth = 360.dp
                val gutterWidth = 16.dp
                // El ancho real de la columna de menú es "todo lo que sobra" en este Row después
                // del carrito de ancho fijo y el espaciador (el único hermano con weight() se
                // queda con el 100% de lo que sobra).
                val realMenuWidth = (maxWidth - cartWidth - gutterWidth).coerceAtLeast(150.dp)
                val columns = (realMenuWidth / 150.dp).toInt().coerceAtLeast(1)
                Row(Modifier.fillMaxSize()) {
                    // Antes acá había un LazyVerticalGrid (productos) ANIDADO dentro de este
                    // Column con verticalScroll (categorías debajo). Es la misma estructura que
                    // ya usa Android (ver el mismo comentario en su MesasScreen.kt, layout de
                    // celular) y ahí anda bien porque el touch SÍ hace scroll-chaining entre un
                    // scrollable anidado y su padre. En Compose Desktop, el scroll con la RUEDA
                    // del mouse no siempre encadena igual de bien entre un LazyVerticalGrid y el
                    // Column que lo contiene (verificado: con pocos productos, que no necesitan
                    // scroll propio, la rueda del mouse se quedaba "atrapada" ahí y nunca bajaba
                    // a ver las categorías de más abajo). El arreglo: que haya un solo scrollable
                    // en todo el panel — los productos se arman a mano en filas (Row/Column, el
                    // mismo truco que ya usa CategoryTileGrid más abajo) en vez de un
                    // LazyVerticalGrid propio, así la rueda del mouse siempre mueve el único
                    // scroll que existe, sin nada anidado con quien competir.
                    val menuScrollState = rememberScrollState()
                    LaunchedEffect(activeCategory) { menuScrollState.scrollTo(0) }
                    Column(
                        Modifier
                            .weight(1.3f)
                            .fillMaxHeight()
                            .verticalScroll(menuScrollState)
                    ) {
                        menu.filter { it.category == activeCategory }.chunked(columns).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { item ->
                                    Box(Modifier.weight(1f)) {
                                        ProductCard(
                                            item = item, isAdmin = isAdmin, bcvRate = bcvRate, categories = categories,
                                            onAdd = { addItem(item) },
                                            onPhotoPicked = { dataUrl ->
                                                scope.launch {
                                                    DesktopRepository.updateMenuItemImage(item.id, dataUrl).onFailure { banner = it.message }
                                                }
                                            },
                                            onMoveCategory = { newCat ->
                                                scope.launch {
                                                    DesktopRepository.saveMenuItem(
                                                        item.id, item.name, newCat, item.station, item.price, item.description, item.image,
                                                        recipe = item.recipe, isCombo = item.isCombo, comboItems = item.comboItems
                                                    ).onFailure { banner = it.message }
                                                }
                                            },
                                            onEdit = { editingProduct = item; showProductForm = true },
                                            onDelete = { deletingProduct = item }
                                        )
                                    }
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        CategoryTileGrid(
                            categories = categories,
                            counts = categories.associateWith { c -> menu.count { it.category == c } },
                            selected = activeCategory,
                            countLabel = { "$it artículo${if (it == 1) "" else "s"}" },
                            onSelect = { selectedCategory = it }
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.width(360.dp).fillMaxHeight()) {
                        Card(Modifier.fillMaxHeight()) {
                            Column(Modifier.padding(12.dp).fillMaxHeight()) {
                                if (order.isEmpty()) {
                                    Text("Sin ítems todavía.", style = MaterialTheme.typography.bodySmall, color = Muted)
                                    Spacer(Modifier.weight(1f))
                                } else {
                                    LazyColumn(Modifier.weight(1f)) {
                                        items(order.size) { index ->
                                            val line = order[index]
                                            Column(Modifier.padding(vertical = 4.dp)) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text("${line.qty}× ${line.name}")
                                                    Row {
                                                        Text(money(line.qty * line.price))
                                                        Spacer(Modifier.width(8.dp))
                                                        Text("−", color = Muted, modifier = Modifier.clickable { decrementLine(index) })
                                                        Spacer(Modifier.width(8.dp))
                                                        Text("✕", color = Crit, modifier = Modifier.clickable { removeLine(index) })
                                                    }
                                                }
                                                if (line.description.isNotBlank()) {
                                                    Text(line.description, color = Muted, style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                        }
                                    }
                                }
                                Divider(Modifier.padding(vertical = 8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Subtotal"); Text(money(subtotal)) }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("IVA (${pct(taxRate)}%)"); Text(money(tax)) }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Total", style = MaterialTheme.typography.titleSmall)
                                    Text(money(total), style = MaterialTheme.typography.titleSmall)
                                }
                                bsSubline(total, bcvRate)?.let { bs ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        Text(bs, color = Muted, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = { sendToKitchen() },
                                    enabled = order.isNotEmpty() && selectedTableId.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                                ) { Text("Hacer pedido →") }
                                if (lastSent != null) {
                                    Spacer(Modifier.height(8.dp))
                                    Text("Pedido de $lastSent enviado a cocina.", color = Ok, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    )

    if (showProductForm) {
        ProductFormDialog(
            initial = editingProduct,
            categories = categories,
            inventory = inventory,
            menu = menu,
            onSave = { name, category, station, price, description, recipe, isCombo, comboItems ->
                scope.launch {
                    DesktopRepository.saveMenuItem(
                        editingProduct?.id, name, category, station, price, description, editingProduct?.image,
                        recipe = recipe, isCombo = isCombo, comboItems = comboItems
                    ).onFailure { banner = it.message }
                }
                showProductForm = false; editingProduct = null
            },
            onImagePicked = { dataUrl ->
                editingProduct?.let { ep ->
                    scope.launch { DesktopRepository.updateMenuItemImage(ep.id, dataUrl).onFailure { banner = it.message } }
                }
            },
            onDismiss = { showProductForm = false; editingProduct = null }
        )
    }

    if (showCategoryManage) {
        CategoryManageDialog(
            categories = categories,
            counts = categories.associateWith { c -> menu.count { it.category == c } },
            onRename = { old, new -> scope.launch { DesktopRepository.renameCategory(old, new) } },
            onDelete = { cat, moveTarget -> scope.launch { DesktopRepository.deleteCategory(cat, moveTarget) } },
            onDismiss = { showCategoryManage = false }
        )
    }

    deletingProduct?.let { toDelete ->
        AlertDialog(
            onDismissRequest = { deletingProduct = null },
            title = { Text("¿Eliminar \"${toDelete.name}\" del menú?") },
            text = { Text("Esta acción no se puede deshacer.") },
            confirmButton = {
                Button(
                    onClick = { scope.launch { DesktopRepository.deleteMenuItem(toDelete.id) }; deletingProduct = null },
                    colors = ButtonDefaults.buttonColors(containerColor = Crit)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                Button(onClick = { deletingProduct = null }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) { Text("Cancelar") }
            }
        )
    }

    continuingOrderFor?.let { table ->
        AlertDialog(
            onDismissRequest = { continuingOrderFor = null },
            title = { Text("Mesa ${table.label}") },
            text = { Text("Esta mesa ya tiene un pedido en curso. ¿Seguir agregando a su cuenta?") },
            confirmButton = {
                Button(onClick = {
                    selectedTableId = table.id; showMenuPane = true; continuingOrderFor = null
                }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Seguir pidiendo") }
            },
            dismissButton = {
                Button(onClick = { continuingOrderFor = null }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) { Text("Cancelar") }
            }
        )
    }

    tableActionsFor?.let { actionsFor ->
        AlertDialog(
            onDismissRequest = { tableActionsFor = null },
            title = { Text("Mesa: ${actionsFor.label}") },
            text = {
                Column {
                    if (actionsFor.status != "libre") {
                        Text(
                            "🧾 Dar la cuenta (imprimir)",
                            color = Light,
                            modifier = Modifier.fillMaxWidth().clickable {
                                cuentaFor = actionsFor; tableActionsFor = null
                            }.padding(vertical = 10.dp)
                        )
                        Text(
                            "🔀 Mover / fusionar mesa",
                            color = Light,
                            modifier = Modifier.fillMaxWidth().clickable {
                                mergingTable = actionsFor; tableActionsFor = null
                            }.padding(vertical = 10.dp)
                        )
                    }
                    if (isAdmin) {
                        Text(
                            "🗑️ Eliminar mesa",
                            color = Crit,
                            modifier = Modifier.fillMaxWidth().clickable {
                                deletingTable = actionsFor; tableActionsFor = null
                            }.padding(vertical = 10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { tableActionsFor = null }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) { Text("Cerrar") }
            }
        )
    }

    deletingTable?.let { table ->
        AlertDialog(
            onDismissRequest = { deletingTable = null },
            title = { Text("¿Eliminar la mesa ${table.label}?") },
            text = { Text("Esta acción no se puede deshacer. Si la mesa tiene una cuenta abierta, se pierde.") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch { DesktopRepository.deleteTable(table.id) }
                        if (selectedTableId == table.id) selectedTableId = ""
                        deletingTable = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Crit)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                Button(onClick = { deletingTable = null }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) { Text("Cancelar") }
            }
        )
    }

    mergingTable?.let { toMerge ->
        MergeTableDialog(
            fromTable = toMerge,
            allTables = tables,
            onConfirm = { targetIds ->
                val primaryId = targetIds.first()
                val sourceIds = listOf(toMerge.id) + targetIds.drop(1)
                scope.launch { DesktopRepository.mergeTables(primaryId, sourceIds).onFailure { banner = it.message } }
                if (sourceIds.contains(selectedTableId)) selectedTableId = primaryId
                mergingTable = null
            },
            onDismiss = { mergingTable = null }
        )
    }

    // "Dar la cuenta": muestra el monto a pagar en pantalla (como respaldo, sobre todo útil
    // mientras no haya tickera configurada en el entorno de pruebas) Y, en paralelo, intenta
    // imprimir la cuenta de verdad en la tickera configurada como type="factura" — igual que
    // darLaCuenta() en Android.
    cuentaFor?.let { table ->
        var cuentaText by remember(table.id) { mutableStateOf<String?>(null) }
        var printMsg by remember(table.id) { mutableStateOf<String?>(null) }
        LaunchedEffectOnce(table.id) {
            val o = DesktopRepository.getOrder(table.id)
            val items = o?.items.orEmpty()
            if (items.isEmpty()) {
                cuentaText = "Esta mesa todavía no tiene un pedido enviado."
            } else {
                val sub = items.sumOf { it.qty * it.price }
                val tx = sub * taxRate
                val tot = sub + tx
                cuentaText = "Subtotal: ${money(sub)}\nIVA (${pct(taxRate)}%): ${money(tx)}\nTotal: ${money(tot)}"
                withContext(Dispatchers.IO) {
                    val dateStr = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale("es", "VE")).format(Date())
                    val text = buildCuentaText(
                        restaurantName = config?.name?.ifBlank { null } ?: "Restaurant ERP",
                        tableLabel = table.label, dateStr = dateStr, items = items,
                        subtotal = sub, tax = tx, total = tot, bcvRate = bcvRate
                    )
                    val printer = printers.firstOrNull { it.type == "factura" }
                    val ok = tryAutoPrintFactura(printer, text)
                    printMsg = if (ok) {
                        "🧾 Cuenta enviada a imprimir."
                    } else {
                        "No se pudo imprimir la cuenta automáticamente (revisa la tickera configurada en Config → Impresoras)."
                    }
                }
            }
        }
        AlertDialog(
            onDismissRequest = { cuentaFor = null },
            title = { Text("Cuenta — ${table.label}") },
            text = {
                Column {
                    Text(cuentaText ?: "Cargando…")
                    printMsg?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = if (it.startsWith("🧾")) Ok else Crit, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { cuentaFor = null }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Cerrar") }
            }
        )
    }
}

// Igual que .menu-card/.menu-card-admin en la web y ProductCard() en Android: foto arriba (con
// 📷/🗑️ propios para admin, aparte del formulario de edición), nombre/descripción recortados a 2
// líneas, precio + "≈ Bs", y para admin un selector para mover de categoría + Editar/Borrar.
@Composable
private fun ProductCard(
    item: MenuItem,
    isAdmin: Boolean,
    bcvRate: Double?,
    categories: List<String>,
    onAdd: () -> Unit,
    onPhotoPicked: (String?) -> Unit,
    onMoveCategory: (String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var catMenuExpanded by remember { mutableStateOf(false) }

    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Surface)
            .border(1.dp, Border, RoundedCornerShape(14.dp))
            .clickable { onAdd() }
    ) {
        Box(Modifier.fillMaxWidth().height(100.dp)) {
            ProductImage(image = item.image, modifier = Modifier.fillMaxSize())
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(26.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Accent),
                contentAlignment = Alignment.Center
            ) { Text("+", color = Color.White, fontWeight = FontWeight.Bold) }
            if (isAdmin) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(26.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Surface2)
                        .clickable {
                            scope.launch {
                                val file = withContext(Dispatchers.IO) { DesktopImageUtil.pickImageFile() }
                                if (file != null) {
                                    val dataUrl = withContext(Dispatchers.IO) {
                                        runCatching { DesktopImageUtil.compressToDataUrl(file) }.getOrNull()
                                    }
                                    if (dataUrl != null) onPhotoPicked(dataUrl)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) { Text("📷", fontSize = 13.sp) }
                if (!item.image.isNullOrBlank()) {
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .size(26.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Crit)
                            .clickable { onPhotoPicked(null) },
                        contentAlignment = Alignment.Center
                    ) { Text("🗑️", fontSize = 13.sp, color = Color.White) }
                }
            }
        }
        Column(Modifier.padding(horizontal = 9.dp, vertical = 8.dp)) {
            Text(
                item.name,
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                lineHeight = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.description.isNotBlank()) {
                Text(
                    item.description,
                    color = Muted,
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
            Text(
                money(item.price),
                color = Accent,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
            bsSubline(item.price, bcvRate)?.let { bs ->
                Text(bs, color = Muted, fontSize = 10.sp, lineHeight = 12.sp)
            }
            if (isAdmin) {
                Spacer(Modifier.height(6.dp))
                Box {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Surface2)
                            .border(1.dp, Border, RoundedCornerShape(6.dp))
                            .clickable { catMenuExpanded = true }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Text(item.category, color = Light, fontSize = 10.5.sp, lineHeight = 13.sp)
                    }
                    DropdownMenu(expanded = catMenuExpanded, onDismissRequest = { catMenuExpanded = false }) {
                        categories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat) },
                                onClick = { catMenuExpanded = false; onMoveCategory(cat) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Surface2)
                            .border(1.dp, Border, RoundedCornerShape(6.dp))
                            .clickable { onEdit() }
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) { Text("✏️ Editar", color = Light, fontSize = 10.5.sp, lineHeight = 13.sp) }
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Crit)
                            .clickable { onDelete() }
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) { Text("🗑️ Borrar", color = Color.White, fontSize = 10.5.sp, lineHeight = 13.sp) }
                }
            }
        }
    }
}

private data class RecipeRowState(val inventoryId: String, val qty: String)

private fun MenuItem.toRecipeRows(): List<RecipeRowState> =
    recipe.map { RecipeRowState(it.inventoryId, if (it.qty > 0) String.format(Locale.US, "%.2f", it.qty).trimEnd('0').trimEnd('.') else "") }

// Igual que #combo-rows en la web: productos (no-combo) que arma este combo, con su cantidad.
private data class ComboRowState(val selectedName: String, val qty: String)

private fun MenuItem.toComboRows(): List<ComboRowState> =
    comboItems.map { ComboRowState(it.name, it.qty.toString()) }

// Igual que product-modal-overlay en la web / ProductFormDialog() en Android: nombre, categoría,
// estación, precio, descripción, receta, combo y foto en el mismo paso.
@Composable
private fun ProductFormDialog(
    initial: MenuItem?,
    categories: List<String>,
    inventory: List<InventoryItem>,
    menu: List<MenuItem>,
    onSave: (
        name: String, category: String, station: String, price: Double, description: String,
        recipe: List<RecipeLine>, isCombo: Boolean, comboItems: List<ComboItem>
    ) -> Unit,
    onImagePicked: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var category by remember(initial) { mutableStateOf(initial?.category ?: categories.firstOrNull() ?: "") }
    var station by remember(initial) { mutableStateOf(initial?.station ?: "") }
    var price by remember(initial) { mutableStateOf(if (initial != null) String.format(Locale.US, "%.2f", initial.price) else "") }
    var description by remember(initial) { mutableStateOf(initial?.description ?: "") }
    var recipeRows by remember(initial) { mutableStateOf(initial?.toRecipeRows() ?: emptyList()) }
    var isCombo by remember(initial) { mutableStateOf(initial?.isCombo ?: false) }
    var comboRows by remember(initial) { mutableStateOf(initial?.toComboRows() ?: emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Surface)
                .padding(16.dp)
        ) {
            LazyColumn {
                item {
                    Text(
                        if (initial == null) "Nuevo producto" else "Editar producto",
                        style = MaterialTheme.typography.titleMedium, color = Light
                    )
                    Spacer(Modifier.height(10.dp))

                    if (initial != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProductImage(
                                image = initial.image,
                                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Button(
                                onClick = {
                                    uploading = true
                                    scope.launch {
                                        val file = withContext(Dispatchers.IO) { DesktopImageUtil.pickImageFile() }
                                        if (file != null) {
                                            val dataUrl = withContext(Dispatchers.IO) {
                                                runCatching { DesktopImageUtil.compressToDataUrl(file) }
                                            }
                                            dataUrl.onSuccess { onImagePicked(it) }
                                            dataUrl.onFailure { error = it.message ?: "No se pudo procesar la foto." }
                                        }
                                        uploading = false
                                    }
                                },
                                enabled = !uploading,
                                colors = ButtonDefaults.buttonColors(containerColor = Surface2)
                            ) { Text(if (uploading) "Subiendo…" else "📷 Cambiar foto", color = Accent) }
                            if (initial.image != null) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "🗑️", color = Crit,
                                    modifier = Modifier.clickable { onImagePicked(null) }.padding(6.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    } else {
                        Text(
                            "La foto se puede agregar después de crear el producto, editándolo.",
                            color = Muted, style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(10.dp))
                    }

                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = category, onValueChange = { category = it },
                        label = { Text("Categoría / submenú") }, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = station, onValueChange = { station = it },
                        label = { Text("Estación de cocina (vacío = usa la categoría)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = price, onValueChange = { price = it },
                        label = { Text("Precio") }, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = description, onValueChange = { description = it },
                        label = { Text("Descripción (qué trae)") }, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Receta (insumos que descuenta del inventario al vender 1 unidad)",
                        color = Light, style = MaterialTheme.typography.labelMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    val sortedInventory = remember(inventory) { inventory.sortedBy { it.name } }
                    recipeRows.forEachIndexed { idx, row ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            var invExpanded by remember { mutableStateOf(false) }
                            val selectedInv = sortedInventory.find { it.id == row.inventoryId }
                            Box(Modifier.weight(1.4f)) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Surface2)
                                        .clickable { invExpanded = true }
                                        .padding(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        selectedInv?.name ?: "— elegir insumo —",
                                        color = Light, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                DropdownMenu(expanded = invExpanded, onDismissRequest = { invExpanded = false }) {
                                    if (sortedInventory.isEmpty()) {
                                        DropdownMenuItem(text = { Text("— sin insumos cargados —") }, onClick = { invExpanded = false })
                                    }
                                    sortedInventory.forEach { inv ->
                                        DropdownMenuItem(text = { Text(inv.name) }, onClick = {
                                            recipeRows = recipeRows.toMutableList().also { it[idx] = row.copy(inventoryId = inv.id) }
                                            invExpanded = false
                                        })
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = row.qty,
                                onValueChange = { v ->
                                    val cleaned = v.replace(",", ".").filter { it.isDigit() || it == '.' }
                                    recipeRows = recipeRows.toMutableList().also { it[idx] = row.copy(qty = cleaned) }
                                },
                                modifier = Modifier.width(80.dp),
                                singleLine = true,
                                placeholder = { Text("Cant.") },
                                textStyle = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                selectedInv?.unit ?: "",
                                color = Muted, style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.width(28.dp)
                            )
                            Text(
                                "✕", color = Crit,
                                modifier = Modifier.clickable {
                                    recipeRows = recipeRows.toMutableList().also { it.removeAt(idx) }
                                }
                            )
                        }
                    }
                    TextButton(onClick = {
                        val firstFree = sortedInventory.firstOrNull { inv -> recipeRows.none { it.inventoryId == inv.id } }
                        recipeRows = recipeRows + RecipeRowState(firstFree?.id ?: "", "")
                    }) {
                        Text("➕ Agregar insumo a la receta", style = MaterialTheme.typography.labelSmall)
                    }
                    Text(
                        "Opcional. Se descuenta al enviar el pedido a cocina.",
                        color = Muted, style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(12.dp))
                    val comboToggle: (Boolean) -> Unit = { checked ->
                        isCombo = checked
                        if (checked && comboRows.isEmpty()) {
                            val firstOpt = menu.firstOrNull { !it.isCombo }?.name ?: ""
                            comboRows = listOf(ComboRowState(firstOpt, "1"), ComboRowState(firstOpt, "1"))
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { comboToggle(!isCombo) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = isCombo, onCheckedChange = comboToggle)
                        Text(
                            "Es un combo (incluye varios productos)",
                            color = Light, style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (isCombo) {
                        Spacer(Modifier.height(6.dp))
                        val comboOptions = remember(menu) { menu.filter { !it.isCombo } }
                        comboRows.forEachIndexed { idx, row ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                var comboExpanded by remember { mutableStateOf(false) }
                                val selectedCombo = comboOptions.find { it.name == row.selectedName }
                                Box(Modifier.weight(1.4f)) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Surface2)
                                            .clickable { comboExpanded = true }
                                            .padding(horizontal = 8.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            selectedCombo?.let { "${it.name} (${it.category})" } ?: "— elegir producto —",
                                            color = Light, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    DropdownMenu(expanded = comboExpanded, onDismissRequest = { comboExpanded = false }) {
                                        if (comboOptions.isEmpty()) {
                                            DropdownMenuItem(text = { Text("— no hay otros productos —") }, onClick = { comboExpanded = false })
                                        }
                                        comboOptions.forEach { opt ->
                                            DropdownMenuItem(text = { Text("${opt.name} (${opt.category})") }, onClick = {
                                                comboRows = comboRows.toMutableList().also { it[idx] = row.copy(selectedName = opt.name) }
                                                comboExpanded = false
                                            })
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = row.qty,
                                    onValueChange = { v ->
                                        val cleaned = v.filter { it.isDigit() }
                                        comboRows = comboRows.toMutableList().also { it[idx] = row.copy(qty = cleaned) }
                                    },
                                    modifier = Modifier.width(70.dp),
                                    singleLine = true,
                                    placeholder = { Text("Cant.") },
                                    textStyle = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "✕", color = Crit,
                                    modifier = Modifier.clickable {
                                        comboRows = comboRows.toMutableList().also { it.removeAt(idx) }
                                    }
                                )
                            }
                        }
                        TextButton(onClick = {
                            val firstOpt = comboOptions.firstOrNull()?.name ?: ""
                            comboRows = comboRows + ComboRowState(firstOpt, "1")
                        }) {
                            Text("➕ Agregar producto al combo", style = MaterialTheme.typography.labelSmall)
                        }
                        Text(
                            "Cada producto del combo se enviará a su propia estación de cocina.",
                            color = Muted, style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (error != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(error!!, color = Crit, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val p = price.replace(",", ".").toDoubleOrNull()
                                when {
                                    name.isBlank() -> error = "Escribe un nombre."
                                    category.isBlank() -> error = "Escribe una categoría."
                                    p == null || p < 0 -> error = "Escribe un precio válido."
                                    else -> {
                                        val menuByName = menu.associateBy { it.name }
                                        val comboItemsBuilt = if (isCombo) {
                                            comboRows.mapNotNull { row ->
                                                val comp = menuByName[row.selectedName] ?: return@mapNotNull null
                                                val qty = row.qty.toLongOrNull()?.coerceAtLeast(1) ?: 1L
                                                ComboItem(comp.name, qty, comp.station.ifBlank { "Parrilla" })
                                            }
                                        } else emptyList()
                                        if (isCombo && comboItemsBuilt.size < 2) {
                                            error = "Un combo necesita al menos 2 productos (ej: plato + bebida)."
                                        } else {
                                            val finalDescription = if (isCombo && description.isBlank()) {
                                                comboItemsBuilt.joinToString(", ") { it.name }
                                            } else description.trim()
                                            val recipeBuilt = recipeRows.mapNotNull { row ->
                                                val qty = row.qty.toDoubleOrNull()
                                                if (row.inventoryId.isNotBlank() && qty != null && qty > 0) RecipeLine(row.inventoryId, qty) else null
                                            }
                                            onSave(
                                                name.trim(), category.trim(), station.trim(), p, finalDescription,
                                                recipeBuilt, isCombo, comboItemsBuilt
                                            )
                                        }
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Accent)
                        ) { Text("Guardar") }
                        Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                            Text("Cancelar")
                        }
                    }
                }
            }
        }
    }
}

// Igual que category-modal-overlay en la web / CategoryManageDialog() en Android: renombrar,
// mover sus productos a otra categoría o borrarla (con o sin sus productos).
@Composable
private fun CategoryManageDialog(
    categories: List<String>,
    counts: Map<String, Int>,
    onRename: (old: String, new: String) -> Unit,
    onDelete: (category: String, moveTarget: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var confirming by remember { mutableStateOf<Pair<String, String?>?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Surface)
                .padding(16.dp)
        ) {
            Column {
                Text("Categorías del menú", style = MaterialTheme.typography.titleMedium, color = Light)
                Text(
                    "Cambia el nombre, mueve sus productos a otra categoría o bórrala.",
                    color = Muted, style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                if (categories.isEmpty()) {
                    Text("No hay categorías todavía.", color = Muted)
                }
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(categories) { cat ->
                        CategoryManageRow(
                            category = cat,
                            count = counts[cat] ?: 0,
                            otherCategories = categories.filter { it != cat },
                            onRename = { newName -> onRename(cat, newName) },
                            onRequestDelete = { moveTarget -> confirming = cat to moveTarget }
                        )
                        Divider()
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) { Text("Cerrar") }
            }
        }
    }

    confirming?.let { (cat, moveTarget) ->
        val count = counts[cat] ?: 0
        val msg = when {
            count == 0 -> "¿Eliminar la categoría \"$cat\"?"
            moveTarget == null -> "Esto eliminará los $count producto(s) de \"$cat\". ¿Continuar?"
            else -> "Esto moverá los $count producto(s) de \"$cat\" a \"$moveTarget\". ¿Continuar?"
        }
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text(msg) },
            confirmButton = {
                Button(onClick = { onDelete(cat, moveTarget); confirming = null }, colors = ButtonDefaults.buttonColors(containerColor = Crit)) {
                    Text("Continuar")
                }
            },
            dismissButton = {
                Button(onClick = { confirming = null }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun CategoryManageRow(
    category: String,
    count: Int,
    otherCategories: List<String>,
    onRename: (String) -> Unit,
    onRequestDelete: (moveTarget: String?) -> Unit
) {
    var name by remember(category) { mutableStateOf(category) }
    var moveMenuOpen by remember { mutableStateOf(false) }

    Column(Modifier.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.bodyMedium
            )
            Text(
                "💾", modifier = Modifier.clickable {
                    val newName = name.trim()
                    if (newName.isNotBlank() && newName != category) onRename(newName)
                }.padding(8.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$count prod.", color = Muted, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.width(10.dp))
            Box {
                Text(
                    "🗑️ Eliminar categoría", color = Crit, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.clickable {
                        if (otherCategories.isEmpty()) onRequestDelete(null) else moveMenuOpen = true
                    }
                )
                DropdownMenu(expanded = moveMenuOpen, onDismissRequest = { moveMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("🗑️ Eliminar productos") },
                        onClick = { moveMenuOpen = false; onRequestDelete(null) }
                    )
                    otherCategories.forEach { other ->
                        DropdownMenuItem(
                            text = { Text("Mover a: $other") },
                            onClick = { moveMenuOpen = false; onRequestDelete(other) }
                        )
                    }
                }
            }
        }
    }
}

// Igual que openMoveTableModal()/renderMoveTableList() en la web y MergeTableDialog() en Android:
// lista de las demás mesas con checkbox, en el orden en que se van marcando — la primera marcada
// es la que se queda con la cuenta final; marcar más de una fusiona varias a la vez.
@Composable
private fun MergeTableDialog(
    fromTable: RestaurantTable,
    allTables: List<RestaurantTable>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var selection by remember { mutableStateOf(listOf<String>()) }
    val others = allTables.filter { it.id != fromTable.id }
    Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Surface)
                .padding(16.dp)
        ) {
            Column {
                Text(
                    "¿Con cuál mesa se junta/muda lo que hay en ${fromTable.label}?",
                    style = MaterialTheme.typography.titleSmall, color = Light
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(others, key = { it.id }) { t ->
                        val checked = selection.contains(t.id)
                        val order = selection.indexOf(t.id)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selection = if (checked) selection - t.id else selection + t.id
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Checkbox(checked = checked, onCheckedChange = {
                                selection = if (checked) selection - t.id else selection + t.id
                            })
                            Column {
                                Text(
                                    t.label + if (checked) " (${order + 1})" else "",
                                    color = Light,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    if (t.status == "libre") "Libre" else "Ocupada",
                                    color = Muted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                    if (others.isEmpty()) {
                        item { Text("No hay otra mesa a la cual mover.", color = Muted) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                val btnLabel = when {
                    selection.isEmpty() -> "Selecciona al menos una mesa"
                    selection.size == 1 -> {
                        val t = others.find { it.id == selection.first() }
                        if (t != null && t.status == "libre") "Mover a ${t.label}" else "Fusionar con ${t?.label ?: ""}"
                    }
                    else -> "Fusionar ${selection.size + 1} mesas"
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onConfirm(selection) },
                        enabled = selection.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) { Text(btnLabel) }
                    Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                        Text("Cancelar")
                    }
                }
            }
        }
    }
}

@Composable
private fun LaunchedEffectBanner(banner: String?, onClear: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(banner) {
        if (banner != null) {
            delay(4000)
            onClear()
        }
    }
}

@Composable
private fun LaunchedEffectOnce(key: Any?, block: suspend () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(key) { block() }
}
