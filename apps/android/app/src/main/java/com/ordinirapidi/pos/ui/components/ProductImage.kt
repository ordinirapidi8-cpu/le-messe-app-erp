package com.ordinirapidi.pos.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ordinirapidi.pos.ui.theme.Surface2

/**
 * Igual que <img src="item.image"> en la web (docs/index.html → menu-card): menu.image en
 * Firestore puede ser una URL https o una "data URL" en base64 (foto subida directo desde el
 * celular/PC, sin pasar por un storage aparte). Coil no decodifica "data:" solo, así que acá
 * se separa a mano el base64 y se decodifica a Bitmap (soportado por Coil en cualquier
 * versión, a diferencia de pasarle el ByteArray crudo) — para una URL https normal, se le
 * pasa tal cual. Sin foto (o si algo falla al decodificar), un plato 🍽️ de relleno en vez de
 * dejar el espacio en blanco.
 */
@Composable
fun ProductImage(image: String?, modifier: Modifier = Modifier) {
    val bitmap = remember(image) {
        if (image != null && image.startsWith("data:")) {
            runCatching {
                val bytes = Base64.decode(image.substringAfter(",", ""), Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        } else null
    }
    val model: Any? = bitmap ?: image?.takeIf { !it.startsWith("data:") }

    if (model == null) {
        Box(modifier.background(Surface2), contentAlignment = Alignment.Center) {
            Text("🍽️", fontSize = 22.sp)
        }
    } else {
        AsyncImage(
            model = model,
            contentDescription = null,
            modifier = modifier.background(Surface2),
            contentScale = ContentScale.Crop
        )
    }
}
