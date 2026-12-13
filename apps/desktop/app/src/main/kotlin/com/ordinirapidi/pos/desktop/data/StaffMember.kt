// Mismos 4 campos que StaffMember en apps/android/.../data/Models.kt (el documento
// staff/{uid} en Firestore) — leído acá a mano con FirestoreRestClient en vez de con el SDK.
package com.ordinirapidi.pos.desktop.data

data class StaffMember(
    val uid: String,
    val email: String,
    val name: String,
    val role: String // admin | mesero | cocina | bar | caja
)
