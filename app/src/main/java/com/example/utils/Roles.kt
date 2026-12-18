package com.example.utils

/**
 * Uygulamanın tanıdığı roller. firestore.rules ile birebir aynıdır:
 * kurallar yalnızca users/{uid}.rol alanını okur ve tam eşleşme arar
 * ('admin' | 'mudur' | 'garson' | 'mutfak' | 'bar' | 'komi'). Eski/alternatif yazımlar (yonetici, manager,
 * "Admin", 'role' alanı vb.) TANINMAZ; bunları tools/migrate-roles ile düzeltin.
 */
object Roles {
    const val ADMIN = "admin"
    const val MUDUR = "mudur"
    const val GARSON = "garson"
    const val MUTFAK = "mutfak"
    const val BAR = "bar"
    const val KOMI = "komi"

    val ALL: Set<String> = setOf(ADMIN, MUDUR, GARSON, MUTFAK, BAR, KOMI)

    /** Vardiya ve mola kullanan roller (mevcut shifts/breaks akışı, aynı ekran). */
    val SHIFT_ROLES: Set<String> = setOf(GARSON, MUTFAK, BAR, KOMI)

    /** Garson dışındaki saha personeli: şimdilik "Yakında" ekranı + vardiya/mola/profil. */
    val STATION_ROLES: Set<String> = setOf(MUTFAK, BAR, KOMI)

    /** Müdürün kendi şubesinde oluşturabildiği roller (müdür/admin oluşturamaz). */
    val MANAGER_CREATABLE: List<String> = listOf(GARSON, MUTFAK, BAR, KOMI)

    /** Admin'in oluşturabildiği roller (sırayla seçicide gösterilir). */
    val ADMIN_CREATABLE: List<String> = listOf(MUDUR) + MANAGER_CREATABLE

    /** Cloud Functions'a (createStaffUser) gönderilebilen roller; eski WP akışı yalnızca mudur/garson bilir. */
    val LEGACY_CREATABLE: Set<String> = setOf(MUDUR, GARSON)

    fun isShiftRole(role: String?): Boolean = role != null && role in SHIFT_ROLES

    /** Türkçe etiket. Bilinmeyen/boş rol için "Personel". */
    fun label(role: String?): String = when (role) {
        ADMIN -> "Yönetici"
        MUDUR -> "Müdür"
        GARSON -> "Garson"
        MUTFAK -> "Mutfak"
        BAR -> "Bar"
        KOMI -> "Komi"
        else -> "Personel"
    }

    /** Hesap başlığı etiketi (ör. "Müdür Hesabı"). */
    fun accountLabel(role: String?): String = "${label(role)} Hesabı"

    /**
     * Kullanıcı Ekle rol seçicisinde gösterilecek roller.
     * Yeni roller yalnızca Cloud Functions akışı açıkken görünür (WP ve canlı kurallar tanımaz).
     * Müdür asla admin/mudur seçemez.
     */
    fun creatableRoles(callerRole: String?, cloudCreateEnabled: Boolean): List<String> {
        val base = when (callerRole) {
            ADMIN -> ADMIN_CREATABLE
            MUDUR -> MANAGER_CREATABLE
            else -> emptyList()
        }
        return if (cloudCreateEnabled) base else base.filter { it in LEGACY_CREATABLE }
    }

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
