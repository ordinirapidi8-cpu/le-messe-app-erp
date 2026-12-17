// Espejo de ui/components/ProductImage.kt de Android -- acá menu.image solo puede ser una
// "data URL" en base64 (la única forma en que esta app sube fotos, ver DesktopImageUtil.kt),
// así que no hace falta Coil/carga de imágenes de red: se decodifica el base64 directo con
// Skia (org.jetbrains.skia.Image, parte de lo que Compose Desktop ya trae) en vez del
// Bitmap/BitmapFactory de Android. Sin foto (o si algo falla al decodificar), un plato 🍽️ de
// relleno, igual que Android.
package com.ordinirapidi.pos.desktop.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import com.ordinirapidi.pos.ui.theme.Surface2
import java.util.Base64

@Composable
fun ProductImage(image: String?, modifier: Modifier = Modifier) {
    val bitmap: ImageBitmap? = remember(image) {
        if (image != null && image.startsWith("data:")) {
            runCatching {
                val bytes = Base64.getDecoder().decode(image.substringAfter(",", ""))
                org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
            }.getOrNull()
        } else null
    }
    if (bitmap == null) {
        Box(modifier.background(Surface2), contentAlignment = Alignment.Center) {
            Text("🍽️", fontSize = 22.sp)
        }
    } else {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = modifier.background(Surface2),
            contentScale = ContentScale.Crop
        )
    }
}
