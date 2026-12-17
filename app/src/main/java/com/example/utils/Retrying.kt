package com.example.utils

/** [retrying] için tek denemenin sonucu. */
sealed class Attempt<out T> {
    /** Kesin sonuç (başarı ya da denenmemesi gereken hata): döngü biter. */
    data class Final<T>(val value: T) : Attempt<T>()

    /** Geçici hata: hak kaldıysa tekrar denenir; hak bittiyse bu değer son sonuçtur. */
    data class Transient<T>(val value: T) : Attempt<T>()
}

/**
 * [attempt]'i en fazla 1 + [maxRetries] kez çalıştırır. Geçici sonuçtan sonra [sleep]([delayMs](n)) ile
 * bekler (n = 1, 2, ...). Saf: gerçek bekleme/ağ yok, testte sahte lambdalarla sürülür.
 */
fun <T> retrying(
    maxRetries: Int,
    delayMs: (Int) -> Long,
    sleep: (Long) -> Unit,
    attempt: () -> Attempt<T>
): T {
    var retries = 0
    while (true) {
        when (val r = attempt()) {
            is Attempt.Final -> return r.value
            is Attempt.Transient -> {
                if (retries >= maxRetries) return r.value
                retries++
                sleep(delayMs(retries))
            }
        }
    }
}
