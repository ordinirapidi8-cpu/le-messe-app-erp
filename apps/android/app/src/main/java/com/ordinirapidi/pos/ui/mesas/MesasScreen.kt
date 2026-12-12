package com.ordinirapidi.pos.ui.mesas

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ordinirapidi.pos.data.ComboItem
import com.ordinirapidi.pos.data.ImageUtil
import com.ordinirapidi.pos.data.InventoryItem
import com.ordinirapidi.pos.data.MenuItem
import com.ordinirapidi.pos.data.RecipeLine
import com.ordinirapidi.pos.data.RestaurantTable
import com.ordinirapidi.pos.data.BcvRateProvider
import com.ordinirapidi.pos.data.bsSubline
import com.ordinirapidi.pos.data.effectiveBcvRate
import com.ordinirapidi.pos.ui.components.AdaptiveTwoPane
import com.ordinirapidi.pos.ui.components.CategoryTileGrid
import com.ordinirapidi.pos.ui.components.ProductImage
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

// Igual que ZONES=["Comedor","Patio"] en la web (docs/index.html).
private val ZONES = listOf("Comedor", "Patio")

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)
private fun pct(rate: Double): String {
    val p = rate * 100
    return if (p == p.toInt().toDouble()) "${p.toInt()}" else String.format(Locale.US, "%.1f", p)
}

// Mismo umbral que elapsedMinutes()/tableColorClass() en docs/index.html: una mesa
// "ocupada" cambia de color según cuánto lleva abierta (recién abierta / un rato /
// bastante tiempo, hay que atenderla), y "cuenta" (pidieron la cuenta) siempre es verde,
// sin importar el tiempo.
private fun elapsedMinutes(table: RestaurantTable): Long? {
    val openedAt = table.openedAt ?: return null
    val diffMs = System.currentTimeMillis() - openedAt.toDate().time
    return (diffMs / 60000L).coerceAtLeast(0)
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
fun MesasScreen(role: String = "admin", vm: MesasViewModel = viewModel()) {
    val context = LocalContext.current
    val tables by vm.tables.collectAsState()
    val menu by vm.menu.collectAsState()
    val inventory by vm.inventory.collectAsState()
    val drafts by vm.draftOrders.collectAsState()
    val lastSent by vm.lastSent.collectAsState()
    val config by vm.restaurantConfig.collectAsState()
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    val selectedZone = vm.selectedZone
    val zoneTables = tables.filter { (it.zone.ifBlank { "Comedor" }) == selectedZone }
    val selectedId = vm.selectedTableId
    val selectedTable = tables.find { it.id == selectedId }
    val categories = menu.map { it.category }.distinct()
    val activeCategory = selectedCategory ?: categories.firstOrNull()
    val isAdmin = role == "admin"
    var editingProduct by remember { mutableStateOf<MenuItem?>(null) }
    var showProductForm by remember { mutableStateOf(false) }
    var showCategoryManage by remember { mutableStateOf(false) }
    var deletingProduct by remember { mutableStateOf<MenuItem?>(null) }
    // Igual que el menú de acciones por mesa en la web (del-pill "✕" eliminar, move-pill "🔀"
    // mover/fusionar): la app nativa no tenía ninguna de las dos todavía, solo "+ Mesa".
    var tableActionsFor by remember { mutableStateOf<RestaurantTable?>(null) }
    var mergingTable by remember { mutableStateOf<RestaurantTable?>(null) }
    var deletingTable by remember { mutableStateOf<RestaurantTable?>(null) }
    // Igual que openTableOrder()/openTableActionModal() en la web: tocar una mesa libre manda
    // derecho al Menú a pedir; tocar una ocupada pregunta primero si se quiere seguir
    // pidiendo (antes acá tocar cualquier mesa solo la "seleccionaba" sin cambiar de pestaña,
    // así que había que tocar "📋 Menú" aparte para llegar al pedido).
    var showMenuPane by remember { mutableStateOf(false) }
    var continuingOrderFor by remember { mutableStateOf<RestaurantTable?>(null) }
    val order = drafts[selectedId].orEmpty()
    val taxRate = config?.taxRate ?: 0.16
    val subtotal = order.sumOf { it.qty * it.price }
    val tax = subtotal * taxRate
    val total = subtotal + tax
    val apiBcvRate by BcvRateProvider.apiRate.collectAsState()
    val bcvRate = effectiveBcvRate(config, apiBcvRate)

    AdaptiveTwoPane(
        modifier = Modifier.padding(16.dp),
        // En la web, #mesas-layout es siempre .mode-floor O .mode-order (nunca los dos a la
        // vez, ni en PC/tablet: no hay media query que cambie eso) — el selector
        // switch-floor-btn/switch-order-btn manda a cualquier ancho. Por eso acá el
        // breakpoint del modo "lado a lado" se deja fuera de rango a propósito: siempre que
        // haya firstLabel/secondLabel se usa el selector tipo pestaña, nunca el Row.
        breakpoint = 100000.dp,
        firstWeight = 2f,
        secondWeight = 1.3f,
        firstLabel = "🗺️ Mesas",
        secondLabel = "📋 Menú",
        showFirst = !showMenuPane,
        onShowFirstChange = { showMenuPane = !it },
        first = {
            // Igual que .zone-tab en la web: el salón se divide en Comedor/Patio, con la
            // cantidad de mesas de cada uno junto al nombre; "+ Mesa" solo para admin
            // (igual que add-table-btn, que la web solo muestra si isAdminNow).
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZONES.forEach { zone ->
                        val count = tables.count { (it.zone.ifBlank { "Comedor" }) == zone }
                        FilterChip(
                            selected = zone == selectedZone,
                            onClick = { vm.selectZone(zone) },
                            label = { Text("$zone ($count)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Accent,
                                selectedLabelColor = Color.White,
                                containerColor = Surface2,
                                labelColor = Muted
                            )
                        )
                    }
                }
                if (role == "admin") {
                    FilledIconButton(onClick = { vm.addTable() }) {
                        Icon(Icons.Filled.Add, contentDescription = "Agregar mesa")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 76.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(zoneTables, key = { it.id }) { table ->
                    val isSelected = table.id == selectedId
                    val style = tableStyle(table)
                    Box(Modifier.aspectRatio(1f)) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .background(style.bg)
                                .border(
                                    if (isSelected) 3.dp else 2.dp,
                                    if (isSelected) Light else style.border,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    if (table.status == "libre") {
                                        vm.selectTable(table.id)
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
                        // Igual que el del-pill/move-pill de la web: acciones de la mesa
                        // (dar la cuenta, mover/fusionar, eliminar — admin) sin tener que
                        // entrar primero al pedido. Antes la única acción posible acá era
                        // "+ Mesa" para crear; no había forma de borrar, fusionar ni dar la
                        // cuenta desde la app nativa.
                        if (isAdmin || table.status != "libre") {
                            Text(
                                "⋮",
                                color = style.text,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .clickable { tableActionsFor = table }
                                    .padding(4.dp)
                            )
                        }
                    }
                }
            }
        },
        second = {
            // Pedido de la mesa seleccionada (encabezado común, igual que #pedido-title).
            Text(
                "Pedido — ${selectedTable?.label ?: selectedId}",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(10.dp))
            // Igual que .pedido-body en la web: en PC/tablet horizontal (≥860px allá, 860dp
            // acá) categorías+productos van a la izquierda y la cuenta queda fija a la
            // derecha con su propio scroll (#order-lines) — así el total y "Hacer pedido"
            // siempre se ven, sin importar cuántos ítems tenga el pedido. En celular (angosto)
            // todo se apila en una sola columna con scroll propio, como antes.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                if (maxWidth >= 860.dp) {
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.weight(1.3f).fillMaxHeight()) {
                            if (isAdmin) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { editingProduct = null; showProductForm = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                                    ) { Text("➕ Nuevo producto", style = MaterialTheme.typography.labelMedium) }
                                    Button(
                                        onClick = { showCategoryManage = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = Surface2)
                                    ) { Text("🗂️ Categorías", color = Light, style = MaterialTheme.typography.labelMedium) }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                            // Las tarjetas de producto van arriba y las categorías debajo (antes
                            // era al revés): con la categoría ya elegida, lo que el mesero toca
                            // a cada rato son los productos, así que quedan en la parte de la
                            // pantalla más cómoda de alcanzar; cambiar de categoría es algo que
                            // se hace una vez cada tanto.
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 150.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(menu.filter { it.category == activeCategory }, key = { it.id }) { item: MenuItem ->
                                    ProductCard(
                                        item = item,
                                        isAdmin = isAdmin,
                                        bcvRate = bcvRate,
                                        categories = categories,
                                        onAdd = { vm.addItem(item) },
                                        onPhotoPicked = { dataUrl -> vm.updateMenuItemImage(item.id, dataUrl) },
                                        onMoveCategory = { newCat ->
                                            vm.saveMenuItem(
                                                item.id, item.name, newCat, item.station, item.price, item.description, item.image,
                                                recipe = item.recipe, isCombo = item.isCombo, comboItems = item.comboItems
                                            )
                                        },
                                        onEdit = { editingProduct = item; showProductForm = true },
                                        onDelete = { deletingProduct = item }
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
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
                                        Text(
                                            "Sin ítems todavía.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Muted
                                        )
                                        Spacer(Modifier.weight(1f))
                                    } else {
                                        LazyColumn(Modifier.weight(1f)) {
                                            items(order.size) { index ->
                                                val line = order[index]
                                                Column(Modifier.padding(vertical = 4.dp)) {
                                                    Row(
                                                        Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text("${line.qty}× ${line.name}")
                                                        Row {
                                                            Text(money(line.qty * line.price))
                                                            Spacer(Modifier.width(8.dp))
                                                            // Igual que .dec/.rm en la web: "−" quita una unidad
                                                            // (y la línea entera si llega a 0), "✕" quita todo.
                                                            Text(
                                                                "−",
                                                                color = Muted,
                                                                modifier = Modifier.clickable { vm.decrementLine(index) }
                                                            )
                                                            Spacer(Modifier.width(8.dp))
                                                            Text(
                                                                "✕",
                                                                color = Crit,
                                                                modifier = Modifier.clickable { vm.removeLine(index) }
                                                            )
                                                        }
                                                    }
                                                    if (line.description.isNotBlank()) {
                                                        Text(
                                                            line.description,
                                                            color = Muted,
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Divider(Modifier.padding(vertical = 8.dp))
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Subtotal"); Text(money(subtotal))
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("IVA (${pct(taxRate)}%)"); Text(money(tax))
                                    }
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
                                        onClick = { vm.sendToKitchen(selectedTable?.label ?: selectedId, context) },
                                        enabled = order.isNotEmpty(),
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                                    ) {
                                        Text("Hacer pedido →")
                                    }
                                    if (lastSent != null) {
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            "Pedido de $lastSent enviado a cocina.",
                                            color = Ok,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Celular: todo apilado en una sola columna con scroll propio — antes la
                    // grilla de productos pedía "weight(1f)" contra un alto ya repartido con
                    // la grilla de mesas, así que apenas el resto del contenido (barra de
                    // admin, categorías) ocupaba más que su parte, la grilla quedaba con alto
                    // cero (invisible, como si las categorías "no abrieran"). Con scroll
                    // propio, el Menú siempre se ve completo.
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        if (isAdmin) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { editingProduct = null; showProductForm = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                                ) { Text("➕ Nuevo producto", style = MaterialTheme.typography.labelMedium) }
                                Button(
                                    onClick = { showCategoryManage = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = Surface2)
                                ) { Text("🗂️ Categorías", color = Light, style = MaterialTheme.typography.labelMedium) }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        // Igual que arriba (layout ancho): las tarjetas de producto van antes
                        // que las categorías, no después.
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 118.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.heightIn(max = 460.dp)
                        ) {
                            items(menu.filter { it.category == activeCategory }, key = { it.id }) { item: MenuItem ->
                                ProductCard(
                                    item = item,
                                    isAdmin = isAdmin,
                                    bcvRate = bcvRate,
                                    categories = categories,
                                    onAdd = { vm.addItem(item) },
                                    onPhotoPicked = { dataUrl -> vm.updateMenuItemImage(item.id, dataUrl) },
                                    onMoveCategory = { newCat ->
                                        vm.saveMenuItem(
                                                item.id, item.name, newCat, item.station, item.price, item.description, item.image,
                                                recipe = item.recipe, isCombo = item.isCombo, comboItems = item.comboItems
                                            )
                                    },
                                    onEdit = { editingProduct = item; showProductForm = true },
                                    onDelete = { deletingProduct = item }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        CategoryTileGrid(
                            categories = categories,
                            counts = categories.associateWith { c -> menu.count { it.category == c } },
                            selected = activeCategory,
                            countLabel = { "$it artículo${if (it == 1) "" else "s"}" },
                            onSelect = { selectedCategory = it }
                        )
                        Spacer(Modifier.height(8.dp))
                        Card {
                            Column(Modifier.padding(12.dp)) {
                                if (order.isEmpty()) {
                                    Text(
                                        "Sin ítems todavía.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted
                                    )
                                } else {
                                    order.forEachIndexed { index, line ->
                                        Column(Modifier.padding(vertical = 2.dp)) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("${line.qty}× ${line.name}")
                                                Row {
                                                    Text(money(line.qty * line.price))
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        "−",
                                                        color = Muted,
                                                        modifier = Modifier.clickable { vm.decrementLine(index) }
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        "✕",
                                                        color = Crit,
                                                        modifier = Modifier.clickable { vm.removeLine(index) }
                                                    )
                                                }
                                            }
                                            if (line.description.isNotBlank()) {
                                                Text(
                                                    line.description,
                                                    color = Muted,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        }
                                    }
                                }
                                Divider(Modifier.padding(vertical = 8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Subtotal"); Text(money(subtotal))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("IVA (${pct(taxRate)}%)"); Text(money(tax))
                                }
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
                                    onClick = { vm.sendToKitchen(selectedTable?.label ?: selectedId, context) },
                                    enabled = order.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                                ) {
                                    Text("Hacer pedido →")
                                }
                                if (lastSent != null) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "Pedido de $lastSent enviado a cocina.",
                                        color = Ok,
                                        style = MaterialTheme.typography.bodySmall
                                    )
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
                vm.saveMenuItem(
                    editingProduct?.id, name, category, station, price, description, editingProduct?.image,
                    recipe = recipe,
                    isCombo = isCombo,
                    comboItems = comboItems
                )
                showProductForm = false; editingProduct = null
            },
            onImagePicked = { dataUrl -> editingProduct?.id?.let { vm.updateMenuItemImage(it, dataUrl) } },
            onDismiss = { showProductForm = false; editingProduct = null }
        )
    }

    if (showCategoryManage) {
        CategoryManageDialog(
            categories = categories,
            counts = categories.associateWith { c -> menu.count { it.category == c } },
            onRename = { old, new -> vm.renameCategory(old, new) },
            onDelete = { cat, moveTarget -> vm.deleteCategory(cat, moveTarget) },
            onDismiss = { showCategoryManage = false }
        )
    }

    val toDelete = deletingProduct
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingProduct = null },
            title = { Text("¿Eliminar \"${toDelete.name}\" del menú?") },
            text = { Text("Esta acción no se puede deshacer.") },
            confirmButton = {
                Button(
                    onClick = { vm.deleteMenuItem(toDelete.id); deletingProduct = null },
                    colors = ButtonDefaults.buttonColors(containerColor = Crit)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                Button(onClick = { deletingProduct = null }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Igual que table-action-overlay en la web, pero con las acciones que faltaban acá:
    // dar la cuenta, mover/fusionar y (admin) eliminar la mesa.
    val actionsFor = tableActionsFor
    if (actionsFor != null) {
        AlertDialog(
            onDismissRequest = { tableActionsFor = null },
            title = { Text("Mesa: ${actionsFor.label}") },
            text = {
                Column {
                    if (actionsFor.status != "libre") {
                        Text(
                            "🧾 Dar la cuenta (imprimir)",
                            color = Light,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    vm.darLaCuenta(actionsFor.id, actionsFor.label, context)
                                    tableActionsFor = null
                                }
                                .padding(vertical = 10.dp)
                        )
                        Text(
                            "🔀 Mover / fusionar mesa",
                            color = Light,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    mergingTable = actionsFor
                                    tableActionsFor = null
                                }
                                .padding(vertical = 10.dp)
                        )
                    }
                    if (isAdmin) {
                        Text(
                            "🗑️ Eliminar mesa",
                            color = Crit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    deletingTable = actionsFor
                                    tableActionsFor = null
                                }
                                .padding(vertical = 10.dp)
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                Button(onClick = { tableActionsFor = null }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                    Text("Cancelar")
                }
            }
        )
    }

    val toDeleteTable = deletingTable
    if (toDeleteTable != null) {
        AlertDialog(
            onDismissRequest = { deletingTable = null },
            title = { Text("¿Eliminar ${toDeleteTable.label}?") },
            text = { Text("Esta acción no se puede deshacer.") },
            confirmButton = {
                Button(
                    onClick = { vm.deleteTable(toDeleteTable.id); deletingTable = null },
                    colors = ButtonDefaults.buttonColors(containerColor = Crit)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                Button(onClick = { deletingTable = null }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                    Text("Cancelar")
                }
            }
        )
    }

    val toMerge = mergingTable
    if (toMerge != null) {
        MergeTableDialog(
            fromTable = toMerge,
            allTables = tables,
            onConfirm = { targetIds -> vm.mergeTables(targetIds.first(), listOf(toMerge.id) + targetIds.drop(1)); mergingTable = null },
            onDismiss = { mergingTable = null }
        )
    }

    // Igual que table-action-overlay en la web para una mesa ocupada: antes de poder agregar
    // más ítems hay que confirmar "Seguir pidiendo" (tocar la mesa ya no selecciona en
    // silencio, pregunta primero).
    val toContinue = continuingOrderFor
    if (toContinue != null) {
        AlertDialog(
            onDismissRequest = { continuingOrderFor = null },
            title = { Text("Mesa: ${toContinue.label}") },
            text = {
                Text(
                    if (toContinue.status == "cuenta") "Esta mesa pidió la cuenta. ¿Quieres seguir pidiendo?"
                    else "Esta mesa ya tiene un pedido abierto. ¿Quieres agregar más?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.selectTable(toContinue.id)
                        showMenuPane = true
                        continuingOrderFor = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                ) { Text("➕ Seguir pidiendo") }
            },
            dismissButton = {
                Button(onClick = { continuingOrderFor = null }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                    Text("Cancelar")
                }
            }
        )
    }
}

// Igual que openMoveTableModal()/renderMoveTableList() en la web: lista de las demás mesas con
// checkbox, en el orden en que se van marcando — la primera marcada es la que se queda con la
// cuenta final; marcar más de una fusiona varias a la vez (ej. se juntaron dos mesas de una
// familia grande).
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
                // Alto acotado directo (no weight()): este Column no es fillMaxSize, así que
                // weight() acá le daría a LazyColumn una altura "infinita" para medir — el
                // mismo problema que tenía el botón "Cobrar" de Caja (ver nota en CajaScreen).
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
                            androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = {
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

// Igual que .menu-card/.menu-card-admin en la web: alto fijo, foto arriba (con 📷/🗑️ propios
// para admin, aparte del formulario de edición), nombre/descripción recortados a 2 líneas,
// precio + "≈ Bs", y para admin un selector para mover de categoría + Editar/Borrar.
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val dataUrl = withContext(Dispatchers.IO) {
                    runCatching { ImageUtil.compressToDataUrl(context, uri) }.getOrNull()
                }
                if (dataUrl != null) onPhotoPicked(dataUrl)
            }
        }
    }
    var catMenuExpanded by remember { mutableStateOf(false) }

    // La web usa un alto fijo acá (.menu-card-admin, 268px) porque en un <div> de CSS Grid
    // calcular el alto de cada fila A PARTIR del contenido podía fallar distinto según el
    // zoom/tamaño de fuente y encimar una tarjeta con la de la fila siguiente (ver el
    // comentario de esa clase en docs/index.html) — un problema específico de ese layout.
    // LazyVerticalGrid no mide así: cada tarjeta ya se mide según su propio contenido, sin
    // ese riesgo. Copiar el mismo truco acá no evitaba nada y además dejaba un margen vacío
    // grande en las tarjetas sin descripción (no todas necesitan el mismo alto), así que acá
    // la tarjeta simplemente crece según lo que tenga adentro.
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
                        .clickable { photoLauncher.launch("image/*") },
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
            // La tarjeta tiene alto fijo (igual que .menu-card-admin en la web, que a
            // propósito no se calcula a partir del contenido — ver el comentario de esa
            // clase), así que acá cada Text necesita su propio lineHeight: sin eso,
            // Compose hereda el lineHeight por defecto del tema (~24sp, pensado para texto
            // de cuerpo normal) aunque el fontSize sea chico, y entre varios Text eso
            // sumaba más alto del que cabía en la tarjeta — por eso "✏️ Editar"/"🗑️ Borrar"
            // quedaban recortados (invisibles) en vez de solo verse apretados.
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

// Igual que #combo-rows en la web: productos (no-combo) que arma este combo, con su
// cantidad — ver buildComboRow()/addComboRow() allá.
private data class ComboRowState(val selectedName: String, val qty: String)

private fun MenuItem.toComboRows(): List<ComboRowState> =
    comboItems.map { ComboRowState(it.name, it.qty.toString()) }

// Igual que product-modal-overlay en la web: nombre, categoría, estación, precio,
// descripción, receta, combo y, acá además, la foto en el mismo paso (en la web va aparte,
// con un botón 📷 en cada tarjeta ya creada).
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var category by remember(initial) { mutableStateOf(initial?.category ?: categories.firstOrNull() ?: "") }
    var station by remember(initial) { mutableStateOf(initial?.station ?: "") }
    var price by remember(initial) { mutableStateOf(if (initial != null) String.format(Locale.US, "%.2f", initial.price) else "") }
    var description by remember(initial) { mutableStateOf(initial?.description ?: "") }
    // Igual que #recipe-rows en la web: insumos del inventario que se descuentan al vender 1
    // unidad de este producto (ver aggregateIngredientUsage() allá, y el mismo descuento
    // acá en sendOrderToKitchen()/directSale()). Antes el formulario nativo no tenía esto.
    var recipeRows by remember(initial) { mutableStateOf(initial?.toRecipeRows() ?: emptyList()) }
    // Igual que np-is-combo/#combo-rows en la web: un combo son 2+ productos del menú (no
    // combos entre sí) que se venden juntos bajo este nombre/precio — ver sendOrderToKitchen()
    // (reparte cada componente a su propia estación) y buildComboRow() allá.
    var isCombo by remember(initial) { mutableStateOf(initial?.isCombo ?: false) }
    var comboRows by remember(initial) { mutableStateOf(initial?.toComboRows() ?: emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            try {
                val dataUrl = withContext(Dispatchers.IO) {
                    ImageUtil.compressToDataUrl(context, uri)
                }
                onImagePicked(dataUrl)
            } catch (e: Exception) {
                error = e.message ?: "No se pudo procesar la foto."
            } finally {
                uploading = false
            }
        }
    }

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

                    // Igual que el botón 📷 "Cambiar foto" de la web, pero acá dentro del
                    // mismo formulario (más cómodo en celular que crear el producto y recién
                    // después buscarlo en la grilla para agregarle la foto).
                    if (initial != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProductImage(
                                image = initial.image,
                                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Button(
                                onClick = { imagePicker.launch("image/*") },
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
                        "Opcional. Se descuenta al enviar el pedido a cocina (o al cobrar en Venta directa).",
                        color = Muted, style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(12.dp))
                    // Igual que np-is-combo/#combo-builder en la web: un combo junta 2+
                    // productos del menú (no combos entre sí) bajo este nombre/precio; cada
                    // componente se manda a su propia estación de cocina (ver
                    // FirestoreRepository.sendOrderToKitchen()/ComandaPrinter).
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
                        androidx.compose.material3.Checkbox(checked = isCombo, onCheckedChange = comboToggle)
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
                                        val comboItems = if (isCombo) {
                                            comboRows.mapNotNull { row ->
                                                val comp = menuByName[row.selectedName] ?: return@mapNotNull null
                                                val qty = row.qty.toLongOrNull()?.coerceAtLeast(1) ?: 1L
                                                ComboItem(comp.name, qty, comp.station.ifBlank { "Parrilla" })
                                            }
                                        } else emptyList()
                                        if (isCombo && comboItems.size < 2) {
                                            error = "Un combo necesita al menos 2 productos (ej: plato + bebida)."
                                        } else {
                                            val finalDescription = if (isCombo && description.isBlank()) {
                                                comboItems.joinToString(", ") { it.name }
                                            } else description.trim()
                                            val recipe = recipeRows.mapNotNull { row ->
                                                val qty = row.qty.toDoubleOrNull()
                                                if (row.inventoryId.isNotBlank() && qty != null && qty > 0) {
                                                    RecipeLine(row.inventoryId, qty)
                                                } else null
                                            }
                                            onSave(
                                                name.trim(), category.trim(), station.trim(), p, finalDescription,
                                                recipe, isCombo, comboItems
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

// Igual que category-modal-overlay en la web: renombrar, mover sus productos a otra
// categoría o borrarla (con o sin sus productos).
@Composable
private fun CategoryManageDialog(
    categories: List<String>,
    counts: Map<String, Int>,
    onRename: (old: String, new: String) -> Unit,
    onDelete: (category: String, moveTarget: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var confirming by remember { mutableStateOf<Pair<String, String?>?>(null) } // (categoría, moveTarget)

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
                LazyColumn(Modifier.weight(1f, fill = false)) {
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
                Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                    Text("Cerrar")
                }
            }
        }
    }

    val toConfirm = confirming
    if (toConfirm != null) {
        val (cat, moveTarget) = toConfirm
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
                Button(
                    onClick = { onDelete(cat, moveTarget); confirming = null },
                    colors = ButtonDefaults.buttonColors(containerColor = Crit)
                ) { Text("Continuar") }
            },
            dismissButton = {
                Button(onClick = { confirming = null }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                    Text("Cancelar")
                }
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
