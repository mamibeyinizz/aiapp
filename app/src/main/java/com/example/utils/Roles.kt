package com.example.utils

/**
 * Uygulamanın tanıdığı roller. firestore.rules ile birebir aynıdır:
 * kurallar yalnızca users/{uid}.rol alanını okur ve tam eşleşme arar
 * ('admin' | 'mudur' | 'garson'). Eski/alternatif yazımlar (yonetici, manager,
 * "Admin", 'role' alanı vb.) TANINMAZ; bunları tools/migrate-roles ile düzeltin.
 */
object Roles {
    const val ADMIN = "admin"
    const val MUDUR = "mudur"
    const val GARSON = "garson"

    val ALL: Set<String> = setOf(ADMIN, MUDUR, GARSON)

    /** Geçerli rolü döndürür; tanınmayan her değer için "" (yetkisiz). Kırpma/küçültme yapılmaz. */
    fun normalize(raw: String?): String = if (raw != null && raw in ALL) raw else ""

    /** Duyurunun "Yönetim" (admin) kaynaklı sayılıp sayılmadığı. */
    fun isManagementAnnouncement(senderRole: String?, targetType: String?, branchId: String?): Boolean {
        val role = normalize(senderRole)
        return role == ADMIN ||
            targetType == "all_staff" ||
            (branchId == "all" && role != MUDUR)
    }
}
