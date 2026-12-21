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

    /**
     * F2 sipariş: garson "Siparişler" sekmesi (Siparişlerim + Yeni Sipariş), müdür üst çubuk "Menü",
     * admin BranchDetailScreen "Menü" düğmesi. Kapalıyken bu ekranların HİÇBİRİ görünmez; garsonun
     * 2. sekmesi eskisi gibi "Geçmiş" kalır. Neden kapalı: createOrder/setItemSoldOut/syncMenu deploy
     * edilmedi ve tickets/menu kuralları canlıda yok (yalnızca firestore.rules.f1-taslak).
     * `const` değil: derleyici/lint "her zaman false" uyarısı üretmesin.
     */
    val ORDERS_ENABLED: Boolean = false

    /**
     * B2: admin şube ekranı "Web sitesi" kartı (Siteyi bağla / Site anahtarını yenile / Sipariş akışı).
     * Neden kapalı: createPairingCode/rotateSiteKey/pairSite deploy edilmedi (Blaze gerekir) ve korunan şube alanı
     * kuralları yalnızca firestore.rules.f1-taslak'ta. `const` değil: derleyici/lint "her zaman false" uyarısı üretmesin.
     */
    val SITE_PAIRING_ENABLED: Boolean = false

    /**
     * Faz D: işletme kodu YÖNETİMİ (şube ekranında kod atama kartı + kodsuz şube uyarıları + girişte "İşletme kodu" alanı).
     * Neden kapalı: kod atandıktan sonra DEĞİŞTİRİLEMEZ; isletmeKodlari kuralları yalnız firestore.rules.f1-taslak'ta ve
     * WP eklentisi kodlu kullanıcı açmayı henüz desteklemiyor (kodlu şubede WP yolu "eklentiyi güncelleyin" der).
     * Kapalıyken de: kullanıcı adı alanında "ad@kod" çözülür, kodlu hesaplar doğru e-postayla gösterilir.
     * `const` değil: derleyici/lint "her zaman false" uyarısı üretmesin.
     */
    val ISLETME_KODU_ENABLED: Boolean = false

    /**
     * Faz D: admin "Yeni işletme" sihirbazı (şube + kod → ilk müdür → özet/siteyi bağla → kurulum listesi).
     * [ISLETME_KODU_ENABLED] de açık olmalı. `const` değil: derleyici/lint "her zaman false" uyarısı üretmesin.
     */
    val ONBOARDING_WIZARD_ENABLED: Boolean = false

    /**
     * Admin turu: kullanıcı yönetimi v2 — rol değiştir, şube taşı, tam silme, oturumları kapat, son giriş, kullanıcı
     * olayları (functions: changeStaffRole/moveStaffBranch/deleteStaffUser/revokeStaffSessions/staffLastSignIn).
     * Kapalıyken eski akışlar AYNEN. Arama ve toplu pasife alma bu bayraktan bağımsızdır.
     * Neden kapalı: fonksiyonlar deploy edilmedi; kullaniciOlaylari kuralları yalnız firestore.rules.f1-taslak'ta.
     * `const` değil: derleyici/lint "her zaman false" uyarısı üretmesin.
     */
    val USER_ADMIN_V2_ENABLED: Boolean = false

    /**
     * KVKK: "Şube sil" → "İşletmeyi ve tüm verisini sil" (dışa aktarma → etki özeti → kodu yazarak onay → ilerleme;
     * functions: deleteBranchData/branchDeletionSummary/exportBranchData). Kapalıyken eski davranış (yalnız şube
     * belgesi) + "Yalnız şube kaydı silinir, veriler kalır" uyarısı.
     * Neden kapalı: fonksiyonlar deploy edilmedi; silmeIsleri kuralı yalnız firestore.rules.f1-taslak'ta.
     */
    val BRANCH_DELETE_V2_ENABLED: Boolean = false
}
