package com.example.utils

/** Derleme zamanı özellik bayrakları. */
object FeatureFlags {
    /**
     * Kullanıcı Ekle: true → Cloud Functions `createStaffUser` (europe-west1); false → mevcut WordPress
     * create-user akışı AYNEN. Yeni roller (mutfak/bar/komi) yalnızca true iken seçicide görünür.
     * Neden kapalı: fonksiyon henüz deploy edilmedi (F1 yalnızca emülatörde test edildi).
     * `const` değil: derleyici/lint "her zaman false" uyarısı üretmesin.
     */
    val USE_CLOUD_USER_CREATE: Boolean = false

    /**
     * Şifre güncelleme (anahtar ikonu + UserPasswordDialog): [USE_CLOUD_USER_CREATE] ile AYNI değer (ayrı bayrak yok).
     * Kapalıyken: WP `update-password` ucu yok (404 rest_no_route) olduğundan düğme gizli.
     * Açıkken: Cloud Functions `updateStaffPassword` (europe-west1).
     * `const` değil: derleyici/lint "her zaman false" uyarısı üretmesin.
     */
    val PASSWORD_UPDATE_ENABLED: Boolean get() = USE_CLOUD_USER_CREATE
}
