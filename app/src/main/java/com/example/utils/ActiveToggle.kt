package com.example.utils

/**
 * Aktif/pasif anahtarlarının ortak kararı (admin BranchDetailScreen ve müdür TeamTab).
 * Pasife alma onaylıdır (giriş ve çağrı alma durur); aktifleştirme onaysızdır (geri alınabilir, zararsız).
 */
object ActiveToggle {
    data class Confirmation(val title: String, val message: String, val confirmLabel: String)

    /** Anahtar [newActive] değerine çevrilirken onay penceresi gerekir mi: yalnızca pasife almada. */
    fun requiresConfirmation(newActive: Boolean): Boolean = !newActive

    /** Kullanıcıyı pasife alma onayı; aktifleştirmede null (doğrudan uygulanır). */
    fun userConfirmation(name: String, newActive: Boolean): Confirmation? =
        if (!requiresConfirmation(newActive)) null
        else Confirmation(
            "Kullanıcı pasife alınsın mı?",
            "$name artık giriş yapamaz ve çağrı almaz. İstediğiniz zaman tekrar aktif yapabilirsiniz.",
            "Pasife al"
        )

    /** Şubeyi pasife alma onayı; aktifleştirmede null. */
    fun branchConfirmation(name: String, newActive: Boolean): Confirmation? =
        if (!requiresConfirmation(newActive)) null
        else Confirmation(
            "Şube pasife alınsın mı?",
            "$name pasife alınınca personel çağrı alamaz ve işlemler durur. Tekrar aktif yapana kadar böyle kalır.",
            "Pasife al"
        )

    fun userResultMessage(newActive: Boolean): String =
        if (newActive) "Kullanıcı aktif yapıldı" else "Kullanıcı pasife alındı"
}
