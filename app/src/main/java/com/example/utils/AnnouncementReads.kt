package com.example.utils

import com.example.data.Announcement
import com.example.data.User

/**
 * Müdür duyurusunun okunma durumu (saf). Okunma kaydı mevcut `readUids` alanıdır; yeni veri yazılmaz.
 * Alıcılar: hedef "user" ise yalnız o kişi; değilse şubenin vardiya rolleri (garson/mutfak/bar/komi).
 * Pasif kişi ve duyurudan SONRA eklenen kişi, okumadıysa alıcı sayılmaz (okuyamaz / gönderimde yoktu).
 */
object AnnouncementReads {
    data class Entry(val uid: String, val name: String, val read: Boolean)
    data class Stats(val read: List<Entry>, val unread: List<Entry>) {
        val total: Int get() = read.size + unread.size
        val label: String get() = "${read.size}/$total okudu"
    }

    fun stats(a: Announcement, roster: List<User>): Stats {
        val readSet = a.readUids.toSet()
        val createdMs = a.createdAt?.toDate()?.time
        val target = a.targetUserUid.ifBlank { a.targetUserId }
        val entries = if (a.targetType == "user" && target.isNotBlank()) {
            val u = roster.firstOrNull { it.uid == target }
            listOf(Entry(target, u?.let { TeamRoster.displayName(it) } ?: a.targetUserName.ifBlank { "Seçili personel" }, target in readSet))
        } else {
            roster.filter { u ->
                Roles.isShiftRole(u.rol) && u.uid != a.senderUid && (u.uid in readSet || (u.aktif &&
                    (createdMs == null || u.createdAt == null || u.createdAt.toDate().time <= createdMs)))
            }.map { Entry(it.uid, TeamRoster.displayName(it), it.uid in readSet) }
        }
        val sorted = entries.sortedBy { it.name.lowercase(java.util.Locale.forLanguageTag("tr-TR")) }
        return Stats(read = sorted.filter { it.read }, unread = sorted.filter { !it.read })
    }
}
