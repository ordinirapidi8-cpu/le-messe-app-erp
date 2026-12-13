// Espejo de apps/android/.../ui/mesas/MesasScreen.kt + MesasViewModel.kt, fusionados acá en un
// solo Composable (Compose Desktop no tiene androidx.lifecycle.ViewModel — el estado de pantalla
// vive en "remember", que en una app de una sola ventana dura todo lo que dura la pantalla).
//
// Portado en esta primera pasada: zonas, grilla de mesas con color según tiempo abierta, tomar
// pedido (categorías + productos + carrito), enviar a cocina, agregar/eliminar mesa, alta/edición/
// borrado de productos del menú, administrar categorías (renombrar/borrar).
//
// Todavía NO portado acá (ver README.md "Próximos pasos"): combos (comboItems) y receta
// (recipe) en el formulario de producto -- se pueden seguir editando desde la web o Android
// mientras tanto, acá el formulario solo toca nombre/categoría/estación/precio/descripción;
// selector de foto del producto; fusionar mesas (la función ya existe en DesktopRepository,
// falta la UI); e imprimir la comanda/la cuenta en una tickera física (PrinterBridge.kt/
// ComandaPrinter.kt son específicos de Android) -- el pedido igual queda en Firestore, pero hay
// que mirar la pantalla de Cocina o imprimir a mano mientras tanto.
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ordinirapidi.pos.desktop.data.BcvRateProvider
import com.ordinirapidi.pos.desktop.data.ComboItem
import com.ordinirapidi.pos.desktop.data.DesktopRepository
import com.ordinirapidi.pos.desktop.data.MenuItem
import com.ordinirapidi.pos.desktop.data.OrderLine
import com.ordinirapidi.pos.desktop.data.RecipeLine
import com.ordinirapidi.pos.desktop.data.RestaurantTable
import com.ordinirapidi.pos.desktop.data.bsSubline
import com.ordinirapidi.pos.desktop.data.effectiveBcvRate
import com.ordinirapidi.pos.desktop.data.elapsedMinutes
import com.ordinirapidi.pos.desktop.ui.components.AdaptiveTwoPane
import com.ordinirapidi.pos.desktop.ui.components.CategoryTileGrid
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.Border
import com.ordinirapidi.pos.ui.theme.Crit
import com.ordinirapidi.pos.ui.theme.Light
import com.ordinirapidi.pos.ui.theme.Muted
import com.ordinirapidi.pos.ui.theme.Ok
import com.ordinirapidi.pos.ui.theme.Surface2
import com.ordinirapidi.pos.ui.theme.TableFresh
import com.ordinirapidi.pos.ui.theme.TableFreshBorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                DesktopRepository.sendOrderToKitchen(tableId, tableLabel, lines, menuByName)
            }
            result.onFailure { banner = it.message ?: "No se pudo enviar el pedido." }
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
                Row(Modifier.fillMaxSize()) {
                    // Igual que nativo: los productos van arriba y las categorías debajo (ver
                    // el mismo comentario en Android -- con la categoría ya elegida, lo que se
                    // toca todo el rato son los productos). El problema de antes NO era el
                    // orden: es que, en esta ventana, productos + categorías juntos no entran
                    // enteros sin scrollear -- y con un solo scroll compartido, si para tocar
                    // una categoría de más abajo había que bajarlo, se quedaba abajo después de
                    // elegirla y los productos (que están arriba de todo) quedaban fuera de
                    // vista. El arreglo de verdad es ESTE: scrollState propio, y cada vez que
                    // cambia la categoría elegida, lo manda de nuevo arriba del todo solo.
                    val menuScrollState = rememberScrollState()
                    LaunchedEffect(activeCategory) { menuScrollState.scrollTo(0) }
                    Column(
                        Modifier
                            .weight(1.3f)
                            .fillMaxHeight()
                            .verticalScroll(menuScrollState)
                    ) {
                        LazyVerticalGrid(
                            // Alto máximo fijo (no weight()), porque esta grilla vive adentro
                            // de la Column de afuera que ya scrollea -- necesita un límite para
                            // poder medirse. Para categorías con pocos productos (el caso de
                            // hoy) entra entera, sin scroll propio. Si algún día una categoría
                            // tuviera más productos de los que entran en ese alto, la grilla
                            // scrollea sola adentro de ese espacio (scroll anidado -- Compose lo
                            // resuelve solo, sin tener que desactivarle el scroll propio acá).
                            columns = GridCells.Adaptive(minSize = 150.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.heightIn(max = 460.dp)
                        ) {
                            items(menu.filter { it.category == activeCategory }, key = { it.id }) { item ->
                                ProductCard(
                                    item = item, isAdmin = isAdmin, bcvRate = bcvRate,
                                    onAdd = { addItem(item) },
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
            onSave = { name, category, station, price, description ->
                scope.launch {
                    DesktopRepository.saveMenuItem(
                        editingProduct?.id, name, category, station, price, description, editingProduct?.image,
                        recipe = editingProduct?.recipe ?: emptyList(),
                        isCombo = editingProduct?.isCombo ?: false,
                        comboItems = editingProduct?.comboItems ?: emptyList()
                    ).onFailure { banner = it.message }
                }
                showProductForm = false; editingProduct = null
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
                            "🧾 Dar la cuenta",
                            color = Light,
                            modifier = Modifier.fillMaxWidth().clickable {
                                cuentaFor = actionsFor; tableActionsFor = null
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

    // "Dar la cuenta" todavía no imprime (ver nota arriba de archivo) — muestra el monto a
    // pagar en pantalla, para que el mesero se lo diga al cliente mientras eso no esté portado.
    cuentaFor?.let { table ->
        var cuentaText by remember(table.id) { mutableStateOf<String?>(null) }
        LaunchedEffectOnce(table.id) {
            val o = DesktopRepository.getOrder(table.id)
            val items = o?.items.orEmpty()
            cuentaText = if (items.isEmpty()) {
                "Esta mesa todavía no tiene un pedido enviado."
            } else {
                val sub = items.sumOf { it.qty * it.price }
                val tx = sub * taxRate
                "Subtotal: ${money(sub)}\nIVA (${pct(taxRate)}%): ${money(tx)}\nTotal: ${money(sub + tx)}"
            }
        }
        AlertDialog(
            onDismissRequest = { cuentaFor = null },
            title = { Text("Cuenta — ${table.label}") },
            text = { Text(cuentaText ?: "Cargando…") },
            confirmButton = {
                Button(onClick = { cuentaFor = null }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Cerrar") }
            }
        )
    }
}

@Composable
private fun ProductCard(item: MenuItem, isAdmin: Boolean, bcvRate: Double?, onAdd: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var showMenu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable { onAdd() }) {
        Box {
            Column(Modifier.padding(10.dp)) {
                Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(money(item.price), color = Accent, style = MaterialTheme.typography.labelMedium)
                bsSubline(item.price, bcvRate)?.let { Text(it, color = Muted, style = MaterialTheme.typography.labelSmall) }
                if (item.description.isNotBlank()) {
                    Text(item.description, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (isAdmin) {
                Text(
                    "⋮", modifier = Modifier.align(Alignment.TopEnd).clickable { showMenu = true }.padding(6.dp),
                    style = MaterialTheme.typography.titleMedium
                )
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(text = { Text("Editar") }, onClick = { showMenu = false; onEdit() })
                    DropdownMenuItem(text = { Text("Eliminar") }, onClick = { showMenu = false; onDelete() })
                }
            }
        }
    }
}

@Composable
private fun ProductFormDialog(
    initial: MenuItem?,
    categories: List<String>,
    onSave: (name: String, category: String, station: String, price: Double, description: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: categories.firstOrNull() ?: "") }
    var station by remember { mutableStateOf(initial?.station ?: "Parrilla") }
    var priceText by remember { mutableStateOf(initial?.price?.toString() ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nuevo producto" else "Editar producto") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Categoría") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = station, onValueChange = { station = it }, label = { Text("Estación (cocina)") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = priceText, onValueChange = { priceText = it }, label = { Text("Precio (USD)") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Descripción") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val price = priceText.replace(",", ".").toDoubleOrNull() ?: 0.0
                    if (name.isNotBlank() && category.isNotBlank()) onSave(name.trim(), category.trim(), station.trim(), price, description.trim())
                },
                enabled = name.isNotBlank() && category.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Accent)
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun CategoryManageDialog(
    categories: List<String>,
    counts: Map<String, Int>,
    onRename: (old: String, new: String) -> Unit,
    onDelete: (category: String, moveTarget: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var renaming by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Categorías") },
        text = {
            Column(Modifier.heightIn(max = 400.dp)) {
                categories.forEach { cat ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("$cat (${counts[cat] ?: 0})", modifier = Modifier.weight(1f))
                        Text("✏️", modifier = Modifier.clickable { renaming = cat; renameText = cat }.padding(horizontal = 6.dp))
                        Text("🗑️", color = Crit, modifier = Modifier.clickable { deleting = cat }.padding(horizontal = 6.dp))
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) { Text("Cerrar") } }
    )

    renaming?.let { old ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Renombrar \"$old\"") },
            text = { OutlinedTextField(value = renameText, onValueChange = { renameText = it }, label = { Text("Nuevo nombre") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    if (renameText.isNotBlank()) onRename(old, renameText.trim())
                    renaming = null
                }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancelar") } }
        )
    }

    deleting?.let { cat ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Eliminar la categoría \"$cat\"?") },
            text = { Text("Los productos de esta categoría se eliminan también. Esta acción no se puede deshacer.") },
            confirmButton = {
                Button(onClick = { onDelete(cat, null); deleting = null }, colors = ButtonDefaults.buttonColors(containerColor = Crit)) { Text("Eliminar todo") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } }
        )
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
