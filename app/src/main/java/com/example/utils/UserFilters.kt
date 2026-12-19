package com.example.utils

import com.example.data.User

/**
 * Şube detayı > Kullanıcılar sekmesi filtre çipleri (saf mantık, birim testli).
 * Rol çipleri (Müdürler, Garsonlar, Mutfak/Bar/Komi) sayısı 0 ise GİZLENİR; "Tümü" ve durum çipleri (Aktif/Pasif) her zaman görünür.
 */
object UserFilters {
    const val ALL = "all"
    const val MUDUR = "mudur"
    const val GARSON = "garson"
    const val STATION = "saha"
    const val ACTIVE = "active"
    const val PASSIVE = "passive"

    data class Chip(val key: String, val label: String, val count: Int, val isRole: Boolean)

    private fun count(users: List<User>, key: String): Int = when (key) {
        ALL -> users.size
        MUDUR -> users.count { it.rol == Roles.MUDUR }
        GARSON -> users.count { it.rol == Roles.GARSON }
        STATION -> users.count { it.rol in Roles.STATION_ROLES }
        ACTIVE -> users.count { it.aktif }
        PASSIVE -> users.count { !it.aktif }
        else -> 0
    }

    /** Görünecek çipler, sırayla. Sayısı 0 olan rol çipi listede yoktur. */
    fun chips(users: List<User>): List<Chip> {
        val all = listOf(
            Chip(ALL, "Tümü", count(users, ALL), isRole = false),
            Chip(MUDUR, "Müdürler", count(users, MUDUR), isRole = true),
            Chip(GARSON, "Garsonlar", count(users, GARSON), isRole = true),
            Chip(STATION, "Mutfak/Bar/Komi", count(users, STATION), isRole = true),
            Chip(ACTIVE, "Aktif", count(users, ACTIVE), isRole = false),
            Chip(PASSIVE, "Pasif", count(users, PASSIVE), isRole = false),
        )
        return all.filter { !it.isRole || it.count > 0 }
    }

    /** Seçili çip gizlendiyse (son garson silindi gibi) "Tümü"ne düşer; liste boş görünmez. */
    fun effectiveFilter(selected: String, chips: List<Chip>): String =
        if (chips.any { it.key == selected }) selected else ALL

    fun apply(users: List<User>, key: String): List<User> = when (key) {
        MUDUR -> users.filter { it.rol == Roles.MUDUR }
        GARSON -> users.filter { it.rol == Roles.GARSON }
        STATION -> users.filter { it.rol in Roles.STATION_ROLES }
        ACTIVE -> users.filter { it.aktif }
        PASSIVE -> users.filter { !it.aktif }
        else -> users
    }
}
