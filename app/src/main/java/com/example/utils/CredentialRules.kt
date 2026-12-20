package com.example.utils

/**
 * Kullanıcı Ekle penceresindeki alan ipuçları. Kurallar koddaki doğrulamalardan alınır; uydurma kural yok:
 *  - Şifre: en az 6 karakter (AppViewModel.addUser; Cloud Functions createStaffUser ayrıca en çok 128).
 *  - Kullanıcı adı: Android girişi küçük harfe çevirip kırpar; Cloud Functions createStaffUser
 *    `^[a-z0-9._-]{3,32}$` ister (functions/src/staffUser.ts USERNAME_RE).
 */
object CredentialRules {
    const val PASSWORD_MIN_LENGTH = 6
    const val USERNAME_HINT = "3-32 karakter; küçük harf, rakam, nokta, tire ve alt çizgi."
    const val PASSWORD_HINT = "En az $PASSWORD_MIN_LENGTH karakter."
}
