package com.example.utils

/** Derleme zamanı özellik bayrakları. */
object FeatureFlags {
    /**
     * Şifre güncelleme (anahtar ikonu + UserPasswordDialog) KAPALI.
     * Neden: yönetim sitesinde `update-password` ucu tanımlı değil (WordPress 404 rest_no_route);
     * düğme yalnızca "Yönetim sitesine ulaşılamıyor" hatası veriyordu. Uç yayınlanınca true yapın.
     * Kod (AppViewModel.updateUserPassword, UserPasswordDialog, PasswordUpdateResponse) silinmedi.
     * `const` değil: derleyici/lint "her zaman false" uyarısı üretmesin.
     */
    val PASSWORD_UPDATE_ENABLED: Boolean = false
}
