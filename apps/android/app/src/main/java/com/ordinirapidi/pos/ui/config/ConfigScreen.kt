package com.ordinirapidi.pos.ui.config

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ordinirapidi.pos.MainActivity
import com.ordinirapidi.pos.data.InventoryItem
import com.ordinirapidi.pos.data.Printer
import com.ordinirapidi.pos.data.RestaurantTable
import com.ordinirapidi.pos.data.StaffMember
import com.ordinirapidi.pos.print.buildReportPdf
import com.ordinirapidi.pos.print.tryAutoPrintReporte
import com.ordinirapidi.pos.ui.cocina.allStationList
import com.ordinirapidi.pos.ui.theme.Accent
import com.ordinirapidi.pos.ui.theme.Border
import com.ordinirapidi.pos.ui.theme.Crit
import com.ordinirapidi.pos.ui.theme.Light
import com.ordinirapidi.pos.ui.theme.Muted
import com.ordinirapidi.pos.ui.theme.Ok
import com.ordinirapidi.pos.ui.theme.Surface
import com.ordinirapidi.pos.ui.theme.Surface2
import com.ordinirapidi.pos.ui.theme.catColor
import kotlinx.coroutines.launch
import java.util.Locale

private fun money(v: Double) = "$" + String.format(Locale.US, "%.2f", v)

// Igual que Number(x) en un valor de celda .xlsx (la web): sin ceros de relleno ni "." suelto
// si es entero — para que el CSV de exportación no muestre "10.00" cuando es "10".
private fun trimmedDecimal(v: Double): String =
    String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

private data class ConfigItem(
    val key: String,
    val icon: String,
    val title: String,
    val subtitle: String
)

// Mismo orden y textos que #config-menu en la web (docs/index.html → view-config).
private val CONFIG_ITEMS = listOf(
    ConfigItem("roles", "👥", "Roles de usuario", "Crear cuentas del equipo y asignar su rol"),
    ConfigItem("empresa", "🏢", "Empresa", "Nombre, RIF, dirección, teléfono y tasa BCV"),
    ConfigItem("impresoras", "🖨️", "Impresoras", "Tickeras de cocina, bar y caja"),
    ConfigItem("pin", "🔑", "PIN de cierre de mesas", "Código para cerrar una mesa sin cobrar"),
    ConfigItem("ventas", "📊", "Ventas", "Resumen de ventas por día, semana o mes"),
    ConfigItem("bar", "🍸", "Módulo de Bar", "Pestaña y tablero separados de Cocina para el bar"),
    ConfigItem("insumos", "📦", "Insumos y compras", "Inventario de ingredientes y registro de compras"),
    ConfigItem("reportes", "🧾", "Reportes", "Cierre de caja diario (Corte Z) para imprimir"),
    ConfigItem("licencia", "📄", "Licencia", "Plan, estado y vencimiento de tu suscripción"),
    ConfigItem("dispositivo", "📱", "Este dispositivo", "Restaurante conectado a esta tablet, o cambiarlo")
)

@Composable
fun ConfigScreen(currentStaff: StaffMember, vm: ConfigViewModel = viewModel()) {
    var section by remember { mutableStateOf<String?>(null) }

    when (section) {
        null -> ConfigMenu(onSelect = { section = it })
        "roles" -> RolesScreen(vm, currentStaff, onBack = { section = null })
        "empresa" -> EmpresaScreen(vm, onBack = { section = null })
        "impresoras" -> ImpresorasScreen(vm, onBack = { section = null })
        "pin" -> PinScreen(vm, onBack = { section = null })
        "ventas" -> VentasScreen(vm, onBack = { section = null })
        "bar" -> BarModuloScreen(vm, onBack = { section = null })
        "insumos" -> InsumosScreen(vm, currentStaff, onBack = { section = null })
        "reportes" -> ReportesScreen(vm, onBack = { section = null })
        "licencia" -> LicenciaScreen(vm, onBack = { section = null })
        "dispositivo" -> DispositivoScreen(onBack = { section = null })
    }
}

@Composable
private fun ConfigMenu(onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text("⚙️ Configuración", style = MaterialTheme.typography.titleMedium, color = Light)
        Spacer(Modifier.height(14.dp))
        LazyColumn {
            items(CONFIG_ITEMS) { item ->
                val color = catColor(CONFIG_ITEMS.indexOf(item))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Surface2)
                        .clickable { onSelect(item.key) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(color),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(item.icon, style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = Light, style = MaterialTheme.typography.titleSmall)
                        Text(item.subtitle, color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Muted)
                }
            }
        }
    }
}

// scrollable = true (por defecto): el contenido puede ser más largo que la pantalla (ej.
// Corte Z con muchas combinaciones de "método de pago", una por cada pago mixto distinto),
// y sin esto los botones de abajo quedaban fuera de la pantalla y SIN FORMA de llegar a
// ellos — ni un scroll los mostraba, porque esta Column no se desplazaba. scrollable = false
// lo usan las 3 pantallas que ya traen su propia lista con scroll (LazyColumn +
// Modifier.weight(1f, fill=false)): una Column que se desplaza Y además tiene un hijo con
// weight() no es válida en Compose (weight necesita que el padre le dé una altura acotada,
// y verticalScroll se la vuelve "infinita"), así que esas pantallas se quedan con el
// comportamiento de antes — su propia LazyColumn interna ya resuelve el scroll de su lista.
@Composable
private fun ConfigSubScreen(
    title: String,
    onBack: () -> Unit,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val base = Modifier.fillMaxWidth().padding(16.dp)
    Column(if (scrollable) base.verticalScroll(rememberScrollState()) else base) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Volver", tint = Light)
            }
            Spacer(Modifier.width(4.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = Light)
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

// ---------------- Roles de usuario ----------------
private val ROLES = listOf("admin", "mesero", "cocina", "bar", "caja")
private fun roleLabel(role: String) = when (role) {
    "admin" -> "🛡️ Administrador"
    "mesero" -> "🧑‍🍳 Mesero"
    "cocina" -> "🍳 Cocina"
    "bar" -> "🍸 Bar"
    "caja" -> "💳 Caja"
    else -> role
}

@Composable
private fun RolesScreen(vm: ConfigViewModel, currentStaff: StaffMember, onBack: () -> Unit) {
    val staff by vm.staff.collectAsState()
    // Admin principal (dueño del negocio): ver config/principalAdmin y las reglas de /staff
    // en firestore.rules, y renderRolesList()/principalAdminUid en docs/index.html.
    val principalAdminUid by vm.principalAdminUid.collectAsState()
    var showNew by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("mesero") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var editingUid by remember { mutableStateOf<String?>(null) }
    var showClaimConfirm by remember { mutableStateOf(false) }
    // Igual que isSelf en renderRolesList() de la web: quien inició sesión no puede
    // quitarse su propio acceso ni cambiarse el rol desde acá, para no quedar bloqueado
    // afuera por accidente (además de la protección del admin principal, que es aparte).
    var deleteConfirmUid by remember { mutableStateOf<String?>(null) }

    ConfigSubScreen("Roles de usuario", onBack, scrollable = false) {
        Text(
            "Crea una cuenta para cada persona del equipo y asígnale un rol. Cada rol solo ve y puede usar su propio módulo.",
            color = Muted, style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(staff, key = { it.uid }) { member ->
                val isPrincipal = principalAdminUid != null && member.uid == principalAdminUid
                val isSelf = member.uid == currentStaff.uid
                val locked = isPrincipal || isSelf
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(member.name.ifBlank { member.email }, color = Light)
                        Text(
                            member.email + (if (isPrincipal) " · 👑 Admin principal" else "") + (if (isSelf) " · (tú)" else ""),
                            color = Muted, style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (locked) {
                        Text(roleLabel(member.role), color = Muted, style = MaterialTheme.typography.labelMedium)
                    } else {
                        Box {
                            Text(
                                roleLabel(member.role),
                                color = Accent,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.clickable { editingUid = member.uid }
                            )
                            DropdownMenu(expanded = editingUid == member.uid, onDismissRequest = { editingUid = null }) {
                                ROLES.forEach { r ->
                                    DropdownMenuItem(
                                        text = { Text(roleLabel(r)) },
                                        onClick = {
                                            vm.changeStaffRole(member.uid, r)
                                            editingUid = null
                                        }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    // Igual que el botón 🗑️ en renderRolesList() de la web: quita el acceso,
                    // no borra la cuenta de correo/contraseña. Bloqueado para el admin
                    // principal y para la propia cuenta (locked), igual que el rol de arriba.
                    Text(
                        "🗑️",
                        color = if (locked) Muted.copy(alpha = .35f) else Crit,
                        modifier = if (locked) Modifier else Modifier.clickable { deleteConfirmUid = member.uid }
                    )
                }
                // Botón para que EL admin principal se marque a sí mismo la primera vez —
                // solo aparece mientras nadie lo haya reclamado todavía (restaurantes ya en
                // marcha, creados antes de que existiera esta protección); igual que el botón
                // equivalente en renderRolesList() de la web. Después de usarlo una vez,
                // Firestore rechaza cualquier otro intento (el doc ya existe).
                if (principalAdminUid == null && member.uid == currentStaff.uid && member.role == "admin") {
                    Button(
                        onClick = { showClaimConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Surface2),
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) { Text("👑 Marcarme como admin principal", style = MaterialTheme.typography.labelSmall) }
                }
                Divider()
            }
        }
        if (showClaimConfirm) {
            AlertDialog(
                onDismissRequest = { showClaimConfirm = false },
                title = { Text("¿Marcarte como admin principal?") },
                text = {
                    Text(
                        "Desde ahora tu cuenta ya no podrá perder el rol de admin ni ser borrada por nadie, " +
                            "ni siquiera por vos mismo. Esto no se puede deshacer desde la app."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showClaimConfirm = false
                            vm.claimPrincipalAdmin(currentStaff.uid) { err ->
                                if (err != null) error = "No se pudo marcar: ${err.message}"
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)
                    ) { Text("Sí, marcarme") }
                },
                dismissButton = {
                    Button(
                        onClick = { showClaimConfirm = false },
                        colors = ButtonDefaults.buttonColors(containerColor = Surface2)
                    ) { Text("Cancelar") }
                }
            )
        }
        deleteConfirmUid?.let { uid ->
            val target = staff.find { it.uid == uid }
            AlertDialog(
                onDismissRequest = { deleteConfirmUid = null },
                title = { Text("¿Quitar el acceso?") },
                text = {
                    Text(
                        "¿Quitar el acceso de \"${target?.name?.ifBlank { target.email } ?: target?.email ?: ""}\"? " +
                            "Ya no podrá iniciar sesión en la app (la cuenta de correo/contraseña no se borra, solo pierde el acceso)."
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            deleteConfirmUid = null
                            vm.deleteStaff(uid) { err ->
                                if (err != null) error = "No se pudo quitar el acceso: ${err.message}"
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Crit)
                    ) { Text("Quitar acceso") }
                },
                dismissButton = {
                    Button(
                        onClick = { deleteConfirmUid = null },
                        colors = ButtonDefaults.buttonColors(containerColor = Surface2)
                    ) { Text("Cancelar") }
                }
            )
        }
        Spacer(Modifier.height(10.dp))
        if (!showNew) {
            Button(onClick = { showNew = true }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                Text("+ Nueva cuenta")
            }
        } else {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Correo") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Contraseña") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ROLES.forEach { r ->
                    FilterChip(
                        selected = role == r,
                        onClick = { role = r },
                        label = { Text(r, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent, selectedLabelColor = Color.White,
                            containerColor = Surface2, labelColor = Muted
                        )
                    )
                }
            }
            if (error != null) {
                Spacer(Modifier.height(6.dp))
                Text(error!!, color = Crit, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !saving && email.isNotBlank() && password.length >= 6 && name.isNotBlank(),
                    onClick = {
                        saving = true; error = null
                        vm.createStaff(email.trim(), password, name.trim(), role) { err ->
                            saving = false
                            if (err == null) {
                                showNew = false; email = ""; password = ""; name = ""; role = "mesero"
                            } else {
                                error = "No se pudo crear la cuenta: ${err.message}"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                ) { Text(if (saving) "Creando…" else "Crear cuenta") }
                Button(onClick = { showNew = false }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                    Text("Cancelar")
                }
            }
        }
    }
}

// ---------------- Empresa ----------------
@Composable
private fun EmpresaScreen(vm: ConfigViewModel, onBack: () -> Unit) {
    val config by vm.restaurantConfig.collectAsState()
    var name by remember(config) { mutableStateOf(config?.name ?: "") }
    var rif by remember(config) { mutableStateOf(config?.rif ?: "") }
    var address by remember(config) { mutableStateOf(config?.address ?: "") }
    var phone by remember(config) { mutableStateOf(config?.phone ?: "") }
    var taxRate by remember(config) { mutableStateOf((((config?.taxRate ?: 0.16) * 100))) }
    var manualRate by remember(config) { mutableStateOf(config?.manualRate?.toString() ?: "") }
    var saved by remember { mutableStateOf(false) }
    var rateSaved by remember { mutableStateOf(false) }
    var rateError by remember { mutableStateOf<String?>(null) }

    ConfigSubScreen("Empresa", onBack) {
        OutlinedTextField(value = name, onValueChange = { name = it; saved = false }, label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = rif, onValueChange = { rif = it; saved = false }, label = { Text("RIF") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = address, onValueChange = { address = it; saved = false }, label = { Text("Dirección") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = phone, onValueChange = { phone = it; saved = false }, label = { Text("Teléfono") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = taxRate.toString(), onValueChange = { taxRate = it.toDoubleOrNull() ?: taxRate; saved = false },
            label = { Text("IVA (%)") }, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = { vm.saveCompany(name, rif, address, phone, taxRate); saved = true },
            colors = ButtonDefaults.buttonColors(containerColor = Accent)
        ) { Text("Guardar") }
        if (saved) {
            Spacer(Modifier.height(8.dp))
            Text("Guardado.", color = Ok, style = MaterialTheme.typography.bodySmall)
        }

        Divider(Modifier.padding(vertical = 16.dp))
        Text("Tasa BCV (manual)", style = MaterialTheme.typography.titleSmall, color = Light)
        Spacer(Modifier.height(4.dp))
        Text(
            "Los totales de Venta directa, Mesas, Caja y Reportes ya muestran su equivalente en bolívares (\"≈ Bs …\") usando una tasa de referencia pública que se actualiza sola, sin que haga falta cargar nada acá. Carga una tasa manual solo si querés fijar un valor propio en vez de esa tasa de referencia.",
            color = Muted, style = MaterialTheme.typography.bodySmall
        )
        config?.manualRateAt?.let { at ->
            Spacer(Modifier.height(4.dp))
            Text("Última actualización: $at", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = manualRate,
            onValueChange = { manualRate = it; rateSaved = false; rateError = null },
            label = { Text("Bs por US$ (ej: 58.30)") },
            modifier = Modifier.fillMaxWidth()
        )
        if (rateError != null) {
            Spacer(Modifier.height(6.dp))
            Text(rateError!!, color = Crit, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                val r = manualRate.replace(",", ".").toDoubleOrNull()
                if (r == null || r <= 0) {
                    rateError = "Ingresa una tasa válida (mayor a 0)."
                } else {
                    vm.saveManualRate(r); rateSaved = true
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = Accent)
        ) { Text("Guardar tasa") }
        if (rateSaved) {
            Spacer(Modifier.height(8.dp))
            Text("Tasa guardada.", color = Ok, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ---------------- Impresoras ----------------
@Composable
private fun ImpresorasScreen(vm: ConfigViewModel, onBack: () -> Unit) {
    val printers by vm.printers.collectAsState()
    var editing by remember { mutableStateOf<Printer?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Printer?>(null) }

    ConfigSubScreen("Impresoras", onBack, scrollable = false) {
        Text(
            "Identifica cada tickera física: cuál manda los pedidos a cocina/bar y cuál imprime la factura en caja.",
            color = Muted, style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(10.dp))
        if (printers.isEmpty()) {
            Text("Sin impresoras registradas.", color = Muted)
        }
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(printers, key = { it.id }) { p ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = Light)
                        Text(printerSubtitle(p), color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "✏️", modifier = Modifier.clickable { editing = p; showForm = true }.padding(6.dp)
                        )
                        Text(
                            "🗑️", color = Crit,
                            modifier = Modifier.clickable { deleting = p }.padding(6.dp)
                        )
                    }
                }
                Divider()
            }
        }
        Spacer(Modifier.height(10.dp))
        if (!showForm) {
            Button(
                onClick = { editing = null; showForm = true },
                colors = ButtonDefaults.buttonColors(containerColor = Accent)
            ) { Text("+ Agregar impresora") }
        } else {
            PrinterForm(
                initial = editing,
                onSave = { name, type, stations, ip, connType, port, mac ->
                    val id = editing?.id
                    if (id.isNullOrBlank()) {
                        vm.addPrinter(name, type, stations, ip, connType, port, mac)
                    } else {
                        vm.updatePrinter(id, name, type, stations, ip, connType, port, mac)
                    }
                    showForm = false; editing = null
                },
                onCancel = { showForm = false; editing = null }
            )
        }
    }

    val target = deleting
    if (target != null) {
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Eliminar impresora \"${target.name}\"?") },
            confirmButton = {
                Button(
                    onClick = { vm.deletePrinter(target.id); deleting = null },
                    colors = ButtonDefaults.buttonColors(containerColor = Crit)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                Button(onClick = { deleting = null }, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                    Text("Cancelar")
                }
            }
        )
    }
}

private fun printerSubtitle(p: Printer): String = buildString {
    append(if (p.type == "factura") "Facturas/reportes" else "Comandas")
    if (p.stations.contains("Bebidas")) append(" · 🍸 Bar")
    when (p.connType) {
        "ip" -> append(" · 🌐 ${p.ip ?: "?"}:${p.port ?: 9100}")
        "bluetooth" -> append(" · 📶 ${p.mac ?: "?"}")
        "usb" -> append(" · 🔌 USB")
    }
}

// Mismo formulario para "+ Agregar impresora" y para editar una existente (ver
// printers-overlay → "+ Agregar impresora" en la web, que usa los mismos campos).
@Composable
private fun PrinterForm(
    initial: Printer?,
    onSave: (name: String, type: String, stations: List<String>, ip: String?, connType: String?, port: Long?, mac: String?) -> Unit,
    onCancel: () -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var type by remember(initial) { mutableStateOf(initial?.type ?: "comanda") }
    var scope by remember(initial) { mutableStateOf(if (initial?.stations?.contains("Bebidas") == true) "bebidas" else "resto") }
    var ip by remember(initial) { mutableStateOf(initial?.ip ?: "") }
    var connType by remember(initial) { mutableStateOf(initial?.connType ?: "") }
    var port by remember(initial) { mutableStateOf(initial?.port?.toString() ?: "") }
    var mac by remember(initial) { mutableStateOf(initial?.mac ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    Column {
        Text(
            if (initial == null) "+ Agregar impresora" else "Editar impresora",
            style = MaterialTheme.typography.titleSmall, color = Light
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = name, onValueChange = { name = it },
            label = { Text("Nombre (ej: Cocina, Bar, Caja)") }, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        ChipRow(
            options = listOf("comanda" to "🍽️ Manda pedidos (comanda)", "factura" to "🧾 Imprime factura"),
            selected = type, onSelect = { type = it }
        )
        if (type == "comanda") {
            Spacer(Modifier.height(6.dp))
            Text(
                "Solo las bebidas van al Bar; todo lo demás va a la Cocina.",
                color = Muted, style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(4.dp))
            ChipRow(
                options = listOf("resto" to "🍽️ Cocina", "bebidas" to "🍹 Bar"),
                selected = scope, onSelect = { scope = it }
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = ip, onValueChange = { ip = it },
            label = { Text("IP de la impresora (opcional)") }, modifier = Modifier.fillMaxWidth()
        )
        Divider(Modifier.padding(vertical = 10.dp))
        Text(
            "Impresión automática (dentro de la app, sin esto sigue funcionando como antes con RawBT/PDF manual):",
            color = Muted, style = MaterialTheme.typography.labelSmall
        )
        Spacer(Modifier.height(6.dp))
        ChipRow(
            options = listOf(
                "" to "Sin conexión directa", "ip" to "🌐 Red / IP",
                "bluetooth" to "📶 Bluetooth", "usb" to "🔌 USB"
            ),
            selected = connType, onSelect = { connType = it }
        )
        if (connType == "ip") {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = port, onValueChange = { port = it },
                label = { Text("Puerto (por defecto 9100)") }, modifier = Modifier.fillMaxWidth()
            )
        }
        if (connType == "bluetooth") {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = mac, onValueChange = { mac = it },
                label = { Text("MAC Bluetooth (ej: 00:11:22:33:44:55)") }, modifier = Modifier.fillMaxWidth()
            )
        }
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            Text(error!!, color = Crit, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (name.isBlank()) {
                        error = "Escribe un nombre para la impresora."
                    } else {
                        onSave(
                            name.trim(), type,
                            if (type == "comanda" && scope == "bebidas") listOf("Bebidas") else emptyList(),
                            ip.trim().ifBlank { null },
                            connType.ifBlank { null },
                            port.toLongOrNull(),
                            mac.trim().ifBlank { null }
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Accent)
            ) { Text(if (initial == null) "➕ Agregar" else "Guardar") }
            Button(onClick = onCancel, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) {
                Text("Cancelar")
            }
        }
    }
}

// Fila de chips genérica (reemplaza los .method-chip de la web): usada por el formulario de
// impresoras y, más abajo, por el de productos del menú.
@Composable
private fun ChipRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Accent, selectedLabelColor = Color.White,
                    containerColor = Surface2, labelColor = Muted
                )
            )
        }
    }
}

// ---------------- PIN de cierre de mesas ----------------
@Composable
private fun PinScreen(vm: ConfigViewModel, onBack: () -> Unit) {
    val config by vm.restaurantConfig.collectAsState()
    var pin by remember(config) { mutableStateOf(config?.closePin ?: "") }
    var saved by remember { mutableStateOf(false) }
    ConfigSubScreen("PIN de cierre de mesas", onBack) {
        Text(
            "Se pide este código para cerrar una mesa sin cobrar (ej. un cliente que se va sin consumir).",
            color = Muted, style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(value = pin, onValueChange = { pin = it; saved = false }, label = { Text("PIN") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Button(onClick = { vm.savePin(pin); saved = true }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
            Text("Guardar")
        }
        if (saved) {
            Spacer(Modifier.height(8.dp))
            Text("Guardado.", color = Ok, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ---------------- Ventas ----------------
@Composable
private fun VentasScreen(vm: ConfigViewModel, onBack: () -> Unit) {
    var range by remember { mutableStateOf("Hoy") }
    val payments by vm.rangePayments.collectAsState()
    val tables by vm.tables.collectAsState()

    androidx.compose.runtime.LaunchedEffect(range) {
        val (from, to) = when (range) {
            "Semana" -> startOfWeek() to endOfToday()
            "Mes" -> startOfMonth() to endOfToday()
            else -> startOfToday() to endOfToday()
        }
        vm.loadRange(from, to)
    }

    ConfigSubScreen("Ventas", onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Hoy", "Semana", "Mes").forEach { r ->
                FilterChip(
                    selected = range == r,
                    onClick = { range = r },
                    label = { Text(r) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Accent, selectedLabelColor = Color.White,
                        containerColor = Surface2, labelColor = Muted
                    )
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        SalesSummaryBody(payments, tables)
    }
}

// Las 4 categorías fijas que distingue el Corte Z — igual que SALE_CHANNELS en la web: las 2
// zonas de mesa más los 2 canales sin mesa (Delivery y Venta Directa). El orden acá es el
// orden en que salen en el reporte.
private val SALE_CHANNELS = listOf("Comedor", "Patio", "Delivery", "Venta Directa")

// Igual que tableZone(tableId) en la web: la zona ACTUAL de la mesa (no la que tenía cuando
// se cobró), o "Comedor" si la mesa ya no existe.
private fun tableZone(tableId: String, tables: List<RestaurantTable>): String =
    tables.find { it.id == tableId }?.zone ?: "Comedor"

// Igual que paymentChannel(r) en la web: si el pago ya tiene channel, se usa ese (Caja,
// Dividir cuenta, Venta Directa y Delivery ya lo guardan desde que existe este campo); si no
// (pago de antes de agregarlo), se infiere igual que entonces — sin mesa era siempre Venta
// Directa (Delivery no existía todavía), y con mesa, la zona actual de esa mesa.
private fun paymentChannel(r: com.ordinirapidi.pos.data.Payment, tables: List<RestaurantTable>): String {
    if (!r.channel.isNullOrBlank()) return r.channel
    // OJO: Payment.tableId está tipado como String (no nulable), pero los pagos "sin mesa"
    // (Venta directa/Delivery, de antes de que existiera el campo channel) se guardaron en
    // Firestore con tableId: null literal — y Firestore lo deserializa como null real por
    // reflexión, saltándose el chequeo de nulidad de Kotlin en tiempo de compilación. Por eso
    // acá se trata como nullable a propósito (NullPointerException real si no: tableId.isEmpty()
    // revienta al llamar .length() sobre null) en vez de confiar en el tipo declarado.
    val tid: String? = r.tableId
    if (tid.isNullOrEmpty()) return "Venta Directa"
    return tableZone(tid, tables)
}

// Igual que paymentMethodBreakdown(rows) en la web: si el pago se cobró con Pago mixto,
// reparte su monto entre cada método que lo compuso (por su equivalente en USD); si no, todo
// el monto cae en su único método. Usado SOLO por la nueva sección "Ventas por canal" — el
// "Por método de pago" de arriba (byMethod en SalesSummaryBody/buildCorteZText) sigue
// agrupando por el string combinado tal cual, sin tocarlo, para no cambiarle el total a nadie
// que ya confíe en ese reporte.
private fun paymentMethodBreakdown(rows: List<com.ordinirapidi.pos.data.Payment>): Map<String, Double> {
    val out = mutableMapOf<String, Double>()
    rows.forEach { r ->
        val splits = r.splitPayments
        if (!splits.isNullOrEmpty()) {
            splits.forEach { s -> out[s.method] = (out[s.method] ?: 0.0) + s.usdEquivalent }
        } else {
            out[r.method] = (out[r.method] ?: 0.0) + r.amount
        }
    }
    return out
}

private data class ChannelSummary(val count: Int, val total: Double, val byMethod: Map<String, Double>)

// Igual que salesByChannel(rows) en la web: para cada uno de los 4 canales, cuántas ventas,
// el total y el desglose por método de pago (con la descomposición de paymentMethodBreakdown
// de arriba) — lo que pidió el usuario para el Corte Z.
private fun salesByChannel(rows: List<com.ordinirapidi.pos.data.Payment>, tables: List<RestaurantTable>): Map<String, ChannelSummary> {
    val byChannel = mutableMapOf<String, MutableList<com.ordinirapidi.pos.data.Payment>>()
    SALE_CHANNELS.forEach { byChannel[it] = mutableListOf() }
    rows.forEach { r ->
        val ch = paymentChannel(r, tables)
        byChannel.getOrPut(ch) { mutableListOf() }.add(r)
    }
    return byChannel.mapValues { (_, list) ->
        ChannelSummary(
            count = list.size,
            total = list.sumOf { it.amount },
            byMethod = paymentMethodBreakdown(list)
        )
    }
}

@Composable
private fun SalesSummaryBody(payments: List<com.ordinirapidi.pos.data.Payment>, tables: List<RestaurantTable> = emptyList()) {
    val subtotal = payments.sumOf { it.subtotal }
    val tax = payments.sumOf { it.tax }
    val total = payments.sumOf { it.amount }
    val byMethod = payments.groupBy { it.method }.mapValues { (_, v) -> v.sumOf { it.amount } }
        .entries.sortedByDescending { it.value }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Cantidad de ventas", color = Muted); Text("${payments.size}", color = Light)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Subtotal", color = Muted); Text(money(subtotal), color = Light)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("IVA", color = Muted); Text(money(tax), color = Light)
    }
    Divider(Modifier.padding(vertical = 8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("TOTAL", style = MaterialTheme.typography.titleMedium, color = Light)
        Text(money(total), style = MaterialTheme.typography.titleMedium, color = Accent)
    }
    Spacer(Modifier.height(14.dp))
    Text("Por método de pago", color = Muted, style = MaterialTheme.typography.labelMedium)
    Spacer(Modifier.height(6.dp))
    if (byMethod.isEmpty()) {
        Text("Sin ventas registradas.", color = Muted, style = MaterialTheme.typography.bodySmall)
    } else {
        byMethod.forEach { (m, v) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(m, color = Light); Text(money(v), color = Light)
            }
        }
    }
    // Lo que pidió el usuario: que el Corte Z especifique las ventas de Comedor/Patio/
    // Delivery/Venta Directa — igual que la sección "Ventas por canal" nueva en la web. Las
    // 4 categorías siempre salen, aunque alguna tenga $0 ese día, para que se vea de un
    // vistazo que no hubo ventas de ese canal en vez de que la sección no aparezca.
    Spacer(Modifier.height(14.dp))
    Text("Ventas por canal", color = Muted, style = MaterialTheme.typography.labelMedium)
    Spacer(Modifier.height(6.dp))
    val byChannel = salesByChannel(payments, tables)
    SALE_CHANNELS.forEach { ch ->
        val c = byChannel[ch] ?: ChannelSummary(0, 0.0, emptyMap())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$ch (${c.count})", color = Light, style = MaterialTheme.typography.bodyMedium)
            Text(money(c.total), color = Light, style = MaterialTheme.typography.bodyMedium)
        }
        if (c.byMethod.isEmpty()) {
            Text("  · Sin ventas", color = Muted, style = MaterialTheme.typography.labelSmall)
        } else {
            c.byMethod.entries.sortedByDescending { it.value }.forEach { (m, v) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("  · $m", color = Muted, style = MaterialTheme.typography.labelSmall)
                    Text(money(v), color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

// ---------------- Módulo de Bar ----------------
@Composable
private fun BarModuloScreen(vm: ConfigViewModel, onBack: () -> Unit) {
    val config by vm.restaurantConfig.collectAsState()
    val menu by vm.menu.collectAsState()
    var enabled by remember(config) { mutableStateOf(config?.barEnabled ?: false) }
    var selected by remember(config) { mutableStateOf((config?.barStations?.takeIf { it.isNotEmpty() } ?: listOf("Bebidas")).toSet()) }

    ConfigSubScreen("Módulo de Bar", onBack) {
        Text(
            "Cuando está encendido, el bar prepara sus pedidos aparte de la cocina, en su propia pestaña. Apagado, sus pedidos se ven junto con los de cocina en \"Pedidos\".",
            color = Muted, style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = enabled, onCheckedChange = { enabled = it },
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Accent)
            )
            Spacer(Modifier.width(8.dp))
            Text(if (enabled) "Habilitado" else "Apagado", color = Light)
        }
        if (enabled) {
            Spacer(Modifier.height(14.dp))
            Text("Estaciones que son del Bar (el resto queda en Cocina)", color = Muted, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(6.dp))
            allStationList(menu).forEach { station ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        selected = if (station in selected) selected - station else selected + station
                    },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = station in selected,
                        onCheckedChange = { checked -> selected = if (checked) selected + station else selected - station },
                        colors = CheckboxDefaults.colors(checkedColor = Accent)
                    )
                    Text(station, color = Light)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = { vm.saveBarModule(enabled, selected.toList()) },
            colors = ButtonDefaults.buttonColors(containerColor = Accent)
        ) { Text("Guardar") }
    }
}

// ---------------- Insumos y compras ----------------
@Composable
private fun InsumosScreen(vm: ConfigViewModel, currentStaff: StaffMember, onBack: () -> Unit) {
    val inventory by vm.inventory.collectAsState()
    var purchaseTarget by remember { mutableStateOf<InventoryItem?>(null) }
    var showNew by remember { mutableStateOf(false) }

    // ---------------- "📦 Compra del distribuidor" (import aditivo, CSV) ----------------
    // Igual en espíritu a la función homónima de docs/index.html, pero SOLO con CSV (no
    // .xlsx/.xls como la web): ver PurchaseImportCsv.kt para la explicación de por qué.
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var purchaseImportRows by remember {
        mutableStateOf<List<com.ordinirapidi.pos.data.PendingPurchaseImportRow>>(emptyList())
    }
    var purchaseImportError by remember { mutableStateOf<String?>(null) }
    var showPurchaseImport by remember { mutableStateOf(false) }

    // Igual que "📤 Excel" (stock) y "📤 Excel" (historial de compras) en la web, pero a CSV
    // (ver CsvExport.kt). El historial no tiene pantalla propia en nativo todavía — se carga
    // en segundo plano al abrir Insumos, solo para tener algo que exportar.
    val purchaseHistory by vm.purchaseHistory.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.loadPurchaseHistory() }

    val purchaseImportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                }
                val csvRows = com.ordinirapidi.pos.data.parseCsv(text)
                val maps = com.ordinirapidi.pos.data.csvRowsToMaps(csvRows)
                val (cols, pending) = com.ordinirapidi.pos.data.buildPurchaseImportRows(maps, inventory)
                when {
                    cols.name == null ->
                        purchaseImportError = "No encontré una columna de nombre del producto en el archivo."
                    cols.quantity == null ->
                        purchaseImportError = "No encontré una columna de cantidad en el archivo."
                    pending.isEmpty() ->
                        purchaseImportError = "No encontré filas válidas (necesitan nombre y una cantidad mayor a 0)."
                    else -> {
                        purchaseImportError = null
                        purchaseImportRows = pending
                        showPurchaseImport = true
                    }
                }
            } catch (e: Exception) {
                purchaseImportError = "No se pudo leer el archivo: ${e.message}"
            }
        }
    }

    ConfigSubScreen("Insumos y compras", onBack, scrollable = false) {
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(inventory, key = { it.id }) { item ->
                val low = item.stock <= item.min
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(item.name, color = Light)
                        Text(
                            "${item.stock} ${item.unit} · mínimo ${item.min}",
                            color = if (low) Crit else Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Button(
                        onClick = { purchaseTarget = item },
                        colors = ButtonDefaults.buttonColors(containerColor = Surface2)
                    ) { Text("+ Compra", color = Accent) }
                }
                Divider()
            }
        }
        Spacer(Modifier.height(10.dp))
        if (purchaseImportError != null) {
            Text(purchaseImportError!!, color = Crit, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!showNew) {
                Button(onClick = { showNew = true }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                    Text("+ Nuevo insumo")
                }
            }
            Button(
                onClick = {
                    purchaseImportError = null
                    purchaseImportLauncher.launch("*/*")
                },
                colors = ButtonDefaults.buttonColors(containerColor = Surface2)
            ) { Text("📦 Compra del distribuidor (CSV)", color = Accent, style = MaterialTheme.typography.bodySmall) }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val sorted = inventory.sortedWith(
                        compareBy({ it.category }, { it.name })
                    )
                    val rows = sorted.map { item ->
                        listOf(
                            item.name, item.category, item.unit,
                            trimmedDecimal(item.stock), trimmedDecimal(item.min),
                            if (item.stock <= item.min) "Bajo mínimo" else "OK"
                        )
                    }
                    val dateStr = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
                    val uri = com.ordinirapidi.pos.print.buildCsvFile(
                        context, "inventario_$dateStr",
                        listOf("Nombre", "Categoría", "Unidad", "Stock actual", "Mínimo", "Estado"),
                        rows
                    )
                    val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(android.content.Intent.createChooser(sendIntent, "Exportar inventario"))
                },
                colors = ButtonDefaults.buttonColors(containerColor = Surface2)
            ) { Text("📤 Exportar stock (CSV)", color = Light, style = MaterialTheme.typography.bodySmall) }
            Button(
                onClick = {
                    val rows = purchaseHistory.map { r ->
                        val when_ = r.createdAt?.toDate()
                        val whenStr = when_?.let {
                            java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "VE")).format(it)
                        } ?: ""
                        listOf(
                            whenStr, r.itemName, trimmedDecimal(r.quantity), r.unit,
                            trimmedDecimal(r.totalCost), r.supplier ?: "", r.createdBy
                        )
                    }
                    val dateStr = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
                    val uri = com.ordinirapidi.pos.print.buildCsvFile(
                        context, "compras_$dateStr",
                        listOf("Fecha", "Insumo", "Cantidad", "Unidad", "Costo total (US$)", "Proveedor", "Registrado por"),
                        rows
                    )
                    val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(android.content.Intent.createChooser(sendIntent, "Exportar compras"))
                },
                colors = ButtonDefaults.buttonColors(containerColor = Surface2)
            ) { Text("📤 Exportar compras (CSV)", color = Light, style = MaterialTheme.typography.bodySmall) }
        }
        if (showNew) {
            Spacer(Modifier.height(10.dp))
            NewInventoryItemForm(vm) { showNew = false }
        }
    }

    val target = purchaseTarget
    if (target != null) {
        PurchaseDialog(
            item = target,
            createdBy = currentStaff.name.ifBlank { currentStaff.email },
            onDismiss = { purchaseTarget = null },
            onSave = { qty, cost, supplier ->
                vm.registerPurchase(target, qty, cost, supplier, currentStaff.name.ifBlank { currentStaff.email })
                purchaseTarget = null
            }
        )
    }

    if (showPurchaseImport) {
        PurchaseImportDialog(
            rows = purchaseImportRows,
            createdBy = currentStaff.name.ifBlank { currentStaff.email },
            onDismiss = {
                showPurchaseImport = false
                purchaseImportRows = emptyList()
            },
            onConfirm = { costMode, supplier, onResult ->
                vm.registerPurchaseImportBatch(
                    purchaseImportRows, costMode, supplier,
                    currentStaff.name.ifBlank { currentStaff.email }
                ) { err ->
                    onResult(err)
                    if (err == null) {
                        showPurchaseImport = false
                        purchaseImportRows = emptyList()
                    }
                }
            }
        )
    }
}

@Composable
private fun NewInventoryItemForm(vm: ConfigViewModel, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var min by remember { mutableStateOf("") }
    var stock by remember { mutableStateOf("") }
    Column {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Categoría") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unidad (kg, L, unidad…)") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = stock, onValueChange = { stock = it }, label = { Text("Stock inicial") }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = min, onValueChange = { min = it }, label = { Text("Mínimo") }, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    vm.addInventoryItem(name.trim(), category.trim(), unit.trim(), min.toDoubleOrNull() ?: 0.0, stock.toDoubleOrNull() ?: 0.0)
                    onDone()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Accent)
            ) { Text("Guardar") }
            Button(onClick = onDone, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) { Text("Cancelar") }
        }
    }
}

@Composable
private fun PurchaseDialog(
    item: InventoryItem,
    createdBy: String,
    onDismiss: () -> Unit,
    onSave: (Double, Double, String?) -> Unit
) {
    var qty by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var supplier by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface).padding(16.dp)
    ) {
        Column {
            Text("Registrar compra: ${item.name}", style = MaterialTheme.typography.titleSmall, color = Light)
            Text("Stock actual: ${item.stock} ${item.unit}", color = Muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("Cantidad comprada") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = cost, onValueChange = { cost = it }, label = { Text("Costo total (US$)") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = supplier, onValueChange = { supplier = it }, label = { Text("Proveedor (opcional)") }, modifier = Modifier.fillMaxWidth())
            if (error != null) {
                Spacer(Modifier.height(6.dp))
                Text(error!!, color = Crit, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val q = qty.toDoubleOrNull(); val c = cost.toDoubleOrNull()
                        if (q == null || q <= 0 || c == null || c < 0) {
                            error = "Ingresa una cantidad válida y un costo."
                        } else {
                            onSave(q, c, supplier.trim().ifBlank { null })
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                ) { Text("Guardar") }
                Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Surface2)) { Text("Cancelar") }
            }
        }
    }
}

/** Vista previa + confirmación de "📦 Compra del distribuidor" — ver PurchaseImportCsv.kt y
 * el modal #inv-purchase-import-preview-overlay en docs/index.html (misma idea: SUMA la
 * cantidad al stock de cada fila y registra el costo/proveedor en purchaseOrders). */
@Composable
private fun PurchaseImportDialog(
    rows: List<com.ordinirapidi.pos.data.PendingPurchaseImportRow>,
    createdBy: String,
    onDismiss: () -> Unit,
    onConfirm: (com.ordinirapidi.pos.data.PurchaseCostMode, String?, (Throwable?) -> Unit) -> Unit
) {
    var costMode by remember { mutableStateOf(com.ordinirapidi.pos.data.PurchaseCostMode.TOTAL) }
    var supplier by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val nNew = rows.count { it.existingId == null }
    val totalCost = rows.sumOf { it.totalCost(costMode) }

    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface).padding(16.dp)
    ) {
        Column {
            Text("📦 Compra del distribuidor", style = MaterialTheme.typography.titleSmall, color = Light)
            Spacer(Modifier.height(4.dp))
            Text(
                "${rows.size} fila(s): $nNew insumo(s) nuevo(s). Costo total: ${money(totalCost)}.",
                color = Muted, style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = supplier, onValueChange = { supplier = it },
                label = { Text("Proveedor (se aplica a filas sin uno propio)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("La columna de costo es:", color = Muted, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { costMode = com.ordinirapidi.pos.data.PurchaseCostMode.TOTAL },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (costMode == com.ordinirapidi.pos.data.PurchaseCostMode.TOTAL) Accent else Surface2
                    )
                ) { Text("Total de la fila", style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = { costMode = com.ordinirapidi.pos.data.PurchaseCostMode.UNIT },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (costMode == com.ordinirapidi.pos.data.PurchaseCostMode.UNIT) Accent else Surface2
                    )
                ) { Text("Precio unitario", style = MaterialTheme.typography.bodySmall) }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(Modifier.heightIn(max = 280.dp)) {
                items(rows) { r ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name, color = Light, style = MaterialTheme.typography.bodySmall)
                            val sub = buildString {
                                append("+${r.quantity} ${r.unit}")
                                append(" · ${money(r.totalCost(costMode))}")
                                if (r.supplier.isNotBlank()) append(" · ${r.supplier}")
                            }
                            Text(sub, color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (r.existingId != null) {
                            val prev = r.prevStock ?: 0.0
                            Text(
                                String.format(Locale.US, "%.0f → %.0f", prev, prev + r.quantity),
                                color = Ok, style = MaterialTheme.typography.bodySmall
                            )
                        } else {
                            Text("Nuevo insumo", color = Accent, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Divider()
                }
            }
            if (error != null) {
                Spacer(Modifier.height(6.dp))
                Text(error!!, color = Crit, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !saving,
                    onClick = {
                        saving = true
                        error = null
                        onConfirm(costMode, supplier.trim().ifBlank { null }) { err ->
                            saving = false
                            if (err != null) error = "No se pudo registrar la compra: ${err.message}"
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                ) { Text(if (saving) "Guardando…" else "Confirmar compra") }
                Button(
                    enabled = !saving,
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Surface2)
                ) { Text("Cancelar") }
            }
        }
    }
}

// ---------------- Reportes (Corte Z) ----------------
@Composable
private fun ReportesScreen(vm: ConfigViewModel, onBack: () -> Unit) {
    val payments by vm.rangePayments.collectAsState()
    val tables by vm.tables.collectAsState()
    val config by vm.restaurantConfig.collectAsState()
    val printers by vm.printers.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedDay by remember { mutableStateOf(java.util.Calendar.getInstance()) }
    // Para el botón "🖨️ Imprimir reporte": null = no se ha intentado todavía, true/false =
    // resultado del último intento (ver nota debajo del botón, igual que el note de la web).
    var printing by remember { mutableStateOf(false) }
    var printResult by remember { mutableStateOf<Boolean?>(null) }

    androidx.compose.runtime.LaunchedEffect(selectedDay.timeInMillis) {
        val from = (selectedDay.clone() as java.util.Calendar).apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.time
        val to = (selectedDay.clone() as java.util.Calendar).apply {
            set(java.util.Calendar.HOUR_OF_DAY, 23); set(java.util.Calendar.MINUTE, 59)
            set(java.util.Calendar.SECOND, 59); set(java.util.Calendar.MILLISECOND, 999)
        }.time
        vm.loadRange(from, to)
        printResult = null
    }

    val dayLabel = java.text.SimpleDateFormat("EEEE d 'de' MMMM, yyyy", Locale("es", "VE"))
        .format(selectedDay.time).replaceFirstChar { it.uppercase() }

    ConfigSubScreen("Cierre de caja diario · Corte Z", onBack) {
        Text(
            "Resumen de un día específico, listo para compartir o imprimir. No es una factura fiscal autorizada por el SENIAT.",
            color = Muted, style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = { selectedDay = java.util.Calendar.getInstance() },
                colors = ButtonDefaults.buttonColors(containerColor = Surface2)
            ) { Text("Hoy", color = Light) }
            Button(
                onClick = { selectedDay = (java.util.Calendar.getInstance()).apply { add(java.util.Calendar.DAY_OF_MONTH, -1) } },
                colors = ButtonDefaults.buttonColors(containerColor = Surface2)
            ) { Text("Ayer", color = Light) }
            Button(
                onClick = {
                    val c = selectedDay
                    android.app.DatePickerDialog(
                        context,
                        { _, year, month, day ->
                            selectedDay = (java.util.Calendar.getInstance()).apply { set(year, month, day) }
                        },
                        c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH)
                    ).show()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Surface2)
            ) { Text("📅 Elegir fecha", color = Light) }
        }
        Spacer(Modifier.height(10.dp))
        Text(dayLabel, color = Muted, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(12.dp))
        SalesSummaryBody(payments, tables)
        Spacer(Modifier.height(16.dp))
        // Igual que tryAutoPrint(reportPrinterDoc, lastReportText) en docs/index.html (botón
        // "🖨️ Imprimir reporte"): manda el Corte Z directo a la tickera de tipo "factura"
        // configurada (red/Bluetooth/USB), sin pasar por el panel de Compartir de Android.
        Button(
            enabled = !printing,
            onClick = {
                printing = true; printResult = null
                val text = buildCorteZText(config, dayLabel, payments, tables)
                val printer = printers.firstOrNull { it.type == "factura" }
                scope.launch {
                    printResult = tryAutoPrintReporte(context, printer, text)
                    printing = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Accent)
        ) { Text(if (printing) "Imprimiendo…" else "🖨️ Imprimir reporte") }
        printResult?.let { ok ->
            Spacer(Modifier.height(4.dp))
            Text(
                if (ok) "✅ Reporte enviado a imprimir."
                else "⚠️ No se pudo imprimir directo (revisa la tickera en Configuración → Impresoras). Usa \"Guardar / Compartir PDF\" como respaldo.",
                color = if (ok) Ok else Crit,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.height(10.dp))
        // Igual que buildReportPdf(): un PDF de verdad (no el diálogo "Imprimir a PDF" de la
        // web, acá no hay uno) que se puede guardar en Drive/Descargas o compartir, aparte de
        // la impresión directa de arriba.
        Button(
            onClick = {
                val text = buildCorteZText(config, dayLabel, payments, tables)
                val fileLabel = "CorteZ_" + java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(selectedDay.time)
                val uri = buildReportPdf(context, fileLabel, "Cierre de caja diario · Corte Z — $dayLabel", text)
                val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(android.content.Intent.createChooser(sendIntent, "Guardar o compartir PDF"))
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Surface2)
        ) { Text("📄 Guardar / Compartir PDF", color = Light) }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val text = buildCorteZText(config, dayLabel, payments, tables)
                val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_SUBJECT, "Corte Z — $dayLabel")
                    putExtra(android.content.Intent.EXTRA_TEXT, text)
                }
                context.startActivity(android.content.Intent.createChooser(sendIntent, "Compartir Corte Z"))
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Surface2)
        ) { Text("📤 Compartir texto (RawBT, WhatsApp, etc.)", color = Light) }
    }
}

// Igual que buildReportTextVersion() en la web: mismo formato de texto plano, para mandarlo
// por el panel de Compartir de Android a una app puente de impresión (ej. RawBT) o a
// cualquier otro destino (WhatsApp, correo, Guardar como PDF desde el propio selector).
private fun buildCorteZText(
    config: com.ordinirapidi.pos.data.RestaurantConfig?,
    dayLabel: String,
    payments: List<com.ordinirapidi.pos.data.Payment>,
    tables: List<RestaurantTable> = emptyList()
): String {
    val name = config?.name?.ifBlank { null } ?: "Restaurant ERP"
    val genAt = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "VE")).format(java.util.Date())
    val subtotal = payments.sumOf { it.subtotal }
    val tax = payments.sumOf { it.tax }
    val total = payments.sumOf { it.amount }
    val byMethod = payments.groupBy { it.method }.mapValues { (_, v) -> v.sumOf { it.amount } }
        .entries.sortedByDescending { it.value }
    val sep = "--------------------------------"
    return buildString {
        appendLine(name)
        config?.rif?.ifBlank { null }?.let { appendLine("RIF: $it") }
        config?.address?.ifBlank { null }?.let { appendLine(it) }
        appendLine(sep)
        appendLine("CIERRE DE CAJA · CORTE Z")
        appendLine("Día: $dayLabel")
        appendLine("Generado: $genAt")
        appendLine(sep)
        appendLine("Cantidad de ventas: ${payments.size}")
        appendLine("Subtotal: ${money(subtotal)}")
        appendLine("IVA: ${money(tax)}")
        appendLine("TOTAL DEL DÍA: ${money(total)}")
        appendLine(sep)
        appendLine("Por método de pago:")
        if (byMethod.isEmpty()) {
            appendLine("Sin ventas registradas")
        } else {
            appendLine(byMethod.joinToString("\n") { (m, v) -> "$m: ${money(v)}" })
        }
        appendLine(sep)
        appendLine("Ventas por canal:")
        val byChannel = salesByChannel(payments, tables)
        append(SALE_CHANNELS.joinToString("\n") { ch ->
            val c = byChannel[ch] ?: ChannelSummary(0, 0.0, emptyMap())
            val methodLines = c.byMethod.entries.sortedByDescending { it.value }
                .joinToString("\n") { (m, v) -> "  · $m: ${money(v)}" }
                .ifEmpty { "  · Sin ventas" }
            "${ch} (${c.count}): ${money(c.total)}\n$methodLines"
        })
    }
}

// ---------------- Licencia ----------------
@Composable
private fun LicenciaScreen(vm: ConfigViewModel, onBack: () -> Unit) {
    val license by vm.license.collectAsState()
    ConfigSubScreen("Licencia", onBack) {
        if (license == null) {
            Text("Sin información de licencia.", color = Muted)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Plan", color = Muted); Text(license?.plan ?: "-", color = Light)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Estado", color = Muted)
                Text(license?.status ?: "-", color = if (license?.status == "activa") Ok else Crit)
            }
            license?.expiresAt?.toDate()?.let { exp ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Vence", color = Muted)
                    Text(java.text.SimpleDateFormat("dd/MM/yyyy", Locale("es", "VE")).format(exp), color = Light)
                }
            }
            license?.notes?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** A qué restaurante está conectada ESTA tablet (ver data/ProjectConfig.kt), y la opción de
 * cambiarla — por ejemplo si se reasigna a otro restaurante, o para una tablet de repuesto
 * que se va rotando entre clientes. Vacía (flavor demo, Emulador) → no hay nada que mostrar
 * acá, esta pantalla ni se ofrece en ese caso porque nunca pasa por ProjectSetupScreen. */
@Composable
private fun DispositivoScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val config = remember { com.ordinirapidi.pos.data.ProjectConfigPrefs.load(context) }
    var showConfirm by remember { mutableStateOf(false) }

    ConfigSubScreen("Este dispositivo", onBack) {
        if (config == null) {
            Text("Esta variante (demo) no usa un restaurante configurable.", color = Muted)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Restaurante", color = Muted)
                Text(config.label.ifBlank { "(sin nombre)" }, color = Light)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Proyecto Firebase", color = Muted)
                Text(config.projectId, color = Light)
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = { showConfirm = true },
                colors = ButtonDefaults.buttonColors(containerColor = Crit)
            ) { Text("Reconfigurar / cambiar de restaurante") }
            Text(
                "Cierra la sesión de este restaurante en esta tablet y pide de nuevo el " +
                    "google-services.json del que corresponda — para cambiar a cuál restaurante " +
                    "conecta esta tablet, no para el restaurante en sí.",
                color = Muted,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("¿Reconfigurar este dispositivo?") },
            text = {
                Text(
                    "Se cierra la sesión actual y se borra el restaurante guardado en ESTA " +
                        "tablet. Vas a necesitar el google-services.json del restaurante al que " +
                        "la quieras conectar para volver a usarla. Esto no afecta a otras " +
                        "tablets ni borra nada en Firestore."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirm = false
                        com.ordinirapidi.pos.data.ProjectConfigPrefs.clear(context)
                        com.ordinirapidi.pos.data.SessionPrefs.clearBlocking(context)
                        // Reinicia la app entera (no solo la sesión): así Firebase se vuelve a
                        // inicializar desde cero con el próximo google-services.json que se
                        // ingrese, sin listeners viejos del restaurante anterior colgando en
                        // memoria. Intent explícito a MainActivity (no getLaunchIntentForPackage,
                        // que puede devolver null) + Process.killProcess (no Runtime.exit, que
                        // corre hooks de cierre de la JVM que pueden demorar o no completarse
                        // antes de que el proceso muera) — es el patrón que de verdad funciona
                        // para "reiniciar la app" en Android.
                        val intent = android.content.Intent(context, MainActivity::class.java).apply {
                            flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                                android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
                        }
                        context.startActivity(intent)
                        android.os.Process.killProcess(android.os.Process.myPid())
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Crit)
                ) { Text("Sí, reconfigurar") }
            },
            dismissButton = {
                Button(
                    onClick = { showConfirm = false },
                    colors = ButtonDefaults.buttonColors(containerColor = Surface2)
                ) { Text("Cancelar") }
            }
        )
    }
}
