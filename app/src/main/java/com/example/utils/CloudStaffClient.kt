package com.example.utils

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Bir HTTPS POST denemesinin sonucu. */
sealed class TransportResult {
    /** Yanıt alındı (her HTTP kodu). */
    data class Response(val code: Int, val body: String) : TransportResult()
    /** Bağlantı KURULAMADI: istek sunucuya hiç gitmedi → yeniden denenebilir. */
    data class ConnectFailure(val error: IOException) : TransportResult()
    /** Yazma/okuma aşamasında hata: istek gitmiş olabilir → ASLA yeniden denenmez. */
    data class Failure(val error: IOException) : TransportResult()
}

/** HTTP katmanı (testte sahte). */
fun interface CallableTransport {
    fun post(url: String, bearerToken: String, jsonBody: ByteArray): TransportResult
}

/** Gerçek HttpURLConnection taşıyıcısı. Bağlantı aşaması ile yazma/okuma aşaması ayrı sınıflanır. */
object UrlConnectionTransport : CallableTransport {
    override fun post(url: String, bearerToken: String, jsonBody: ByteArray): TransportResult {
        val conn = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $bearerToken")
                doOutput = true
                doInput = true
                connectTimeout = 15000
                readTimeout = 30000
                connect() // yalnızca bu aşama yeniden denenebilir
            }
        } catch (e: IOException) {
            return if (AdminSite.isConnectPhaseRetryable(e)) TransportResult.ConnectFailure(e) else TransportResult.Failure(e)
        }
        return try {
            conn.outputStream.use { it.write(jsonBody) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            TransportResult.Response(code, stream?.bufferedReader()?.use { it.readText() } ?: "")
        } catch (e: IOException) {
            TransportResult.Failure(e)
        } finally {
            conn.disconnect()
        }
    }
}

/**
 * createStaffUser / updateStaffPassword / createOrder / setItemSoldOut çağrılarının tek yürütücüsü (AppViewModel buna delege eder).
 * Yeniden deneme YALNIZCA bağlantı kurulamadığında (mevcut [retrying], en fazla [AdminSite.MAX_RETRIES]);
 * yanıt alındıysa (5xx dahil) ya da yazma/okuma hatasında tek istek: aynı istek iki kez işlenmesin.
 * Android/Firebase bağımlılığı yok → birim testlidir.
 */
class CloudStaffClient(
    private val transport: CallableTransport,
    private val projectId: String,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
) {
    fun createUser(
        idToken: String, kullaniciAdi: String, sifre: String, rol: String, ad: String, branchId: String,
    ): CloudUserCreate.Result = call(
        CloudUserCreate.FUNCTION_NAME, idToken,
        mapOf(
            "kullaniciAdi" to kullaniciAdi.trim().lowercase(),
            "sifre" to sifre,
            "rol" to rol,
            "ad" to ad.trim(),
            "branchId" to branchId,
        ),
        requireUid = true,
    )

    fun updatePassword(idToken: String, targetUid: String, sifre: String): CloudUserCreate.Result = call(
        CloudUserCreate.PASSWORD_FUNCTION_NAME, idToken,
        mapOf("targetUid" to targetUid, "sifre" to sifre),
        requireUid = false,
    )

    /** createOrder: fiyat/ad GÖNDERİLMEZ (sunucu menüden okur). [orderId] yeniden denemelerde aynı kalmalı. */
    fun createOrder(
        idToken: String, orderId: String, branchId: String, tableId: String, items: List<Map<String, Any>>,
    ): OrderSubmitResult {
        val r = post(
            OrderApi.CREATE_ORDER, idToken,
            mapOf("orderId" to orderId, "branchId" to branchId, "tableId" to tableId, "items" to items),
        ) ?: return OrderSubmitResult.Rejected(OrderApi.MSG_ORDER_NOT_FOUND) // projectId yok: istek hiç gitmedi
        return when (r) {
            is TransportResult.Response -> OrderApi.parseCreateOrder(r.code, r.body)
            // Bağlantı hiç kurulamadı (connect aşaması, yeniden denemeler tükendi): istek gönderilmedi → KESİN RED.
            is TransportResult.ConnectFailure -> OrderSubmitResult.Rejected(OrderApi.MSG_NOT_SENT)
            // Bağlantı kurulduktan sonra: yazma/okuma/zaman aşımı → sipariş yazılmış olabilir → BELİRSİZ.
            is TransportResult.Failure -> OrderSubmitResult.Uncertain(OrderApi.MSG_UNCERTAIN)
        }
    }

    fun setItemSoldOut(idToken: String, branchId: String, itemId: String, tukendi: Boolean): CloudUserCreate.Result {
        val r = post(
            OrderApi.SET_SOLD_OUT, idToken,
            mapOf("branchId" to branchId, "itemId" to itemId, "tukendi" to tukendi),
        ) ?: return CloudUserCreate.Result.Error(OrderApi.MSG_SOLD_OUT_UNKNOWN)
        return if (r is TransportResult.Response) OrderApi.parseSoldOut(r.code, r.body)
        else CloudUserCreate.Result.Error(CloudUserCreate.networkErrorMessage())
    }

    /** F7: masanın hesabı (salt okuma; sunucu hesaplar). */
    fun tableBill(idToken: String, branchId: String, tableId: String): BillApi.BillResult {
        val r = post(BillApi.TABLE_BILL, idToken, mapOf("branchId" to branchId, "tableId" to tableId))
            ?: return BillApi.BillResult.Error(BillApi.MSG_BILL_UNKNOWN)
        return if (r is TransportResult.Response) BillApi.parseBill(r.code, r.body)
        else BillApi.BillResult.Error(CloudUserCreate.networkErrorMessage())
    }

    /** F7: masayı kapatır. [closeId] ekran başına sabit: yeniden deneme/çift dokunuş aynı kapanışı döndürür. */
    fun closeTable(
        idToken: String, branchId: String, tableId: String, closeId: String, hesapOzeti: String,
        odemeler: List<Map<String, Any>>, force: Boolean,
    ): BillApi.CloseResult {
        val r = post(
            BillApi.CLOSE_TABLE, idToken,
            mapOf("branchId" to branchId, "tableId" to tableId, "closeId" to closeId, "hesapOzeti" to hesapOzeti,
                "odemeler" to odemeler, "force" to force),
        ) ?: return BillApi.CloseResult.Error(BillApi.MSG_CLOSE_UNKNOWN)
        return when (r) {
            is TransportResult.Response -> BillApi.parseClose(r.code, r.body)
            is TransportResult.ConnectFailure -> BillApi.CloseResult.Error(CloudUserCreate.networkErrorMessage())
            is TransportResult.Failure -> BillApi.CloseResult.Uncertain(BillApi.MSG_CLOSE_UNCERTAIN)
        }
    }

    /** B2: tek kullanımlık eşleştirme kodu (yalnız admin). Yeni kod aynı şubenin önceki kodlarını geçersiz kılar. */
    fun createPairingCode(idToken: String, branchId: String): SitePairing.CodeResult {
        val r = post(SitePairing.CREATE_CODE, idToken, mapOf("branchId" to branchId))
            ?: return SitePairing.CodeResult.Error(SitePairing.MSG_NOT_FOUND)
        return if (r is TransportResult.Response) SitePairing.parseCreateCode(r.code, r.body)
        else SitePairing.CodeResult.Error(CloudUserCreate.networkErrorMessage())
    }

    /**
     * B2: site anahtarını yeniler (yalnız admin). Gönderildikten sonra bağlantı koparsa yenilenmiş OLABİLİR → ayrı mesaj
     * (körlemesine tekrar ikinci kez yeniler ve 24 sa geçişini bozar).
     */
    fun rotateSiteKey(idToken: String, branchId: String, hemen: Boolean): SitePairing.RotateResult {
        val r = post(SitePairing.ROTATE_KEY, idToken, mapOf("branchId" to branchId, "hemen" to hemen))
            ?: return SitePairing.RotateResult.Error(SitePairing.MSG_NOT_FOUND)
        return when (r) {
            is TransportResult.Response -> SitePairing.parseRotate(r.code, r.body)
            is TransportResult.ConnectFailure -> SitePairing.RotateResult.Error(CloudUserCreate.networkErrorMessage())
            is TransportResult.Failure -> SitePairing.RotateResult.Error(SitePairing.MSG_ROTATE_UNCERTAIN)
        }
    }

    /**
     * Admin turu (changeStaffRole, moveStaffBranch, deleteStaffUser, revokeStaffSessions, staffLastSignIn).
     * Gönderildikten sonra kopma → sonuç belirsiz: Hata (kullanıcı listeyi yenileyip görür); bağlanamazsa ağ hatası.
     */
    fun userAdmin(function: String, idToken: String, fields: Map<String, Any?>): UserAdminApi.Sonuc {
        val r = post(function, idToken, fields) ?: return UserAdminApi.Hata(UserAdminApi.MSG_NOT_FOUND)
        return when (r) {
            is TransportResult.Response -> UserAdminApi.parse(r.code, r.body)
            is TransportResult.ConnectFailure -> UserAdminApi.Hata(CloudUserCreate.networkErrorMessage())
            is TransportResult.Failure -> UserAdminApi.Hata("Bağlantı koptu; işlem yapılmış olabilir. Listeyi kontrol edin.")
        }
    }

    private fun call(
        function: String, idToken: String, fields: Map<String, String>, requireUid: Boolean,
    ): CloudUserCreate.Result {
        val outcome = post(function, idToken, fields)
            ?: return CloudUserCreate.Result.Error(CloudUserCreate.MSG_NOT_FOUND)
        return when (outcome) {
            is TransportResult.Response -> CloudUserCreate.parseResponse(outcome.code, outcome.body, requireUid)
            else -> CloudUserCreate.Result.Error(CloudUserCreate.networkErrorMessage())
        }
    }

    /** Tek yürütücü; projectId boşsa null. Yalnızca bağlantı kurulamadığında yeniden dener. */
    private fun post(function: String, idToken: String, fields: Map<String, Any?>): TransportResult? {
        if (projectId.isBlank()) return null
        val url = CloudUserCreate.endpoint(projectId, function)
        val body = CloudUserCreate.jsonBodyOf(fields).toByteArray(Charsets.UTF_8)
        return retrying(
            maxRetries = AdminSite.MAX_RETRIES,
            delayMs = { AdminSite.retryDelayMs(it) },
            sleep = sleep,
        ) {
            when (val r = try {
                transport.post(url, idToken, body)
            } catch (e: Exception) {
                TransportResult.Failure(IOException(e))
            }) {
                is TransportResult.ConnectFailure -> Attempt.Transient(r)
                else -> Attempt.Final(r)
            }
        }
    }
}
