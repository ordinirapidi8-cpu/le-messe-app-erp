# Reglas por defecto. El modelo de datos (data/Models.kt) usa nombres de
# campo que deben sobrevivir a la ofuscación al serializar/deserializar
# con Firestore.
-keepclassmembers class com.ordinirapidi.pos.data.** {
  *;
}
