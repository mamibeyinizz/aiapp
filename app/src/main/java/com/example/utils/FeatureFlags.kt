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

    /**
     * Kullanıcı Ekle: true → Cloud Functions `createStaffUser` (europe-west1); false → mevcut WordPress
     * create-user akışı AYNEN. Yeni roller (mutfak/bar/komi) yalnızca true iken seçicide görünür.
     * Neden kapalı: fonksiyon henüz deploy edilmedi (F1 yalnızca emülatörde test edildi).
     * `const` değil: derleyici/lint "her zaman false" uyarısı üretmesin.
     */
    val USE_CLOUD_USER_CREATE: Boolean = false
}
