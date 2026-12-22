package com.example.viewmodel

import com.example.utils.CallStatus
import com.example.utils.safeString
import com.example.utils.safeTimestamp
import androidx.core.content.edit
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.service.CallsForegroundService
import com.example.utils.ErrorUtils
import com.example.utils.ShiftDateTimeUtils
import com.example.utils.Roles
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.example.utils.CloudStaffClient
import com.example.utils.UrlConnectionTransport
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID


sealed interface LoginState {
    object Idle : LoginState
    object Loading : LoginState
    object Success : LoginState
    data class Error(val message: String) : LoginState
}

data class ApprovedCallInfo(
    val masaNo: String,
    val onaylayanAd: String,
    val timestamp: Long = System.currentTimeMillis()
)

/** create-user isteğinin sonucu (yeniden deneme döngüsü için). */
private sealed class CreateUserOutcome {
    data class Response(val code: Int, val body: String) : CreateUserOutcome()
    /** Bağlantı kurma aşamasında hata (istek gitmedi); hak bitince "sunucu yanıt vermedi". */
    data class ConnectFailure(val error: java.io.IOException) : CreateUserOutcome()
    /** Denenmeyen hata (bağlantı dışı, yazma/okuma). */
    data class Failure(val error: java.io.IOException) : CreateUserOutcome()
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private companion object {
        const val CALL_HISTORY_PAGE_SIZE = 50L
        /** Gün sonu raporu: tek günde okunacak en fazla çağrı (aşılırsa rapor eksik kalır; UI uyarır). */
        const val DAY_REPORT_CALL_LIMIT = 2000L
        const val CALL_ALERT_SOURCE = "app"
        /** Faz D: giriş tercihleri (çıkışta silinen qr_servis_prefs'ten ayrı). */
        const val LOGIN_PREFS = "qr_servis_login"
        const val KEY_ISLETME_KODU = "isletme_kodu"
    }


    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val context = application.applicationContext

    private val _loginState = MutableStateFlow<LoginState>(LoginState.Idle)
    val loginState: StateFlow<LoginState> = _loginState

    // Session states
    private val _userRole = MutableStateFlow("")
    val userRole: StateFlow<String> = _userRole

    private val _userBranchId = MutableStateFlow("")
    val userBranchId: StateFlow<String> = _userBranchId

    private val _userAd = MutableStateFlow("")
    val userAd: StateFlow<String> = _userAd

    private val _userKullaniciAdi = MutableStateFlow("")
    val userKullaniciAdi: StateFlow<String> = _userKullaniciAdi

    // Flows for Admin
    /** Şube (admin) / garson (müdür) listesinin İLK anlık görüntüsü geldi mi: gelene kadar "boş" metni yerine yükleniyor gösterilir. */
    private val _rosterLoaded = MutableStateFlow(false)
    val rosterLoaded: StateFlow<Boolean> = _rosterLoaded
    private val _branches = MutableStateFlow<List<Branch>>(emptyList())
    val branches: StateFlow<List<Branch>> = _branches

    private val _allUsers = MutableStateFlow<List<User>>(emptyList())
    val allUsers: StateFlow<List<User>> = _allUsers

    private val _currentBranch = MutableStateFlow<Branch?>(null)
    val currentBranch: StateFlow<Branch?> = _currentBranch

    private val _branchUsers = MutableStateFlow<List<User>>(emptyList())
    val branchUsers: StateFlow<List<User>> = _branchUsers

    // Flows for Manager & Waiter
    private val _tables = MutableStateFlow<List<Table>>(emptyList())
    val tables: StateFlow<List<Table>> = _tables

    private val _waiters = MutableStateFlow<List<User>>(emptyList())
    val waiters: StateFlow<List<User>> = _waiters

    private val _calls = MutableStateFlow<List<Call>>(emptyList())
    val calls: StateFlow<List<Call>> = _calls

    // --- Dinleyici hataları (tek model: UiError) ---
    private val _listenerError = MutableStateFlow<com.example.utils.UiError?>(null)
    val listenerError: StateFlow<com.example.utils.UiError?> = _listenerError
    private val failedListeners = linkedMapOf<String, Pair<com.example.utils.UiError, (() -> Unit)?>>()

    /** restart null ise dinleyici çağıranın elinde; "Tekrar dene" yalnızca hatayı temizler. */
    private fun reportListenerError(key: String, error: Exception, restart: (() -> Unit)?) {
        val uiError = com.example.utils.UiError.from(error)
        val code = (error as? com.google.firebase.firestore.FirebaseFirestoreException)?.code
        if (code == com.google.firebase.firestore.FirebaseFirestoreException.Code.FAILED_PRECONDITION) {
            timber.log.Timber.tag("AppViewModel").e(error, "[$key] İndeks eksik. Oluşturma linki: " +
                (com.example.utils.UiError.indexLink(error.message) ?: "(mesajda yok)") + " — ${error.message}")
        } else {
            timber.log.Timber.tag("AppViewModel").e(error, "[$key] dinleyici hatası ($code): ${error.message}")
        }
        failedListeners[key] = uiError to restart
        _listenerError.value = pickListenerError()
    }

    private fun clearListenerError(key: String) {
        if (failedListeners.remove(key) != null) _listenerError.value = pickListenerError()
    }

    // Öncelik: izin > diğer > ağ
    private fun pickListenerError(): com.example.utils.UiError? {
        val errs = failedListeners.values.map { it.first }
        return errs.firstOrNull { it is com.example.utils.UiError.Permission }
            ?: errs.firstOrNull { it is com.example.utils.UiError.Other }
            ?: errs.firstOrNull()
    }

    fun retryFailedListeners() {
        val restarts = failedListeners.values.mapNotNull { it.second }.distinct()
        failedListeners.clear()
        _listenerError.value = null
        restarts.forEach { it() }
    }

    private val prefs by lazy { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }

    // Merkez yönetim sitesi adresi: config/app.adminSiteUrl (önbellekli), yoksa varsayılan.
    private val _adminSiteUrl = MutableStateFlow(
        com.example.utils.AdminSite.sanitize(
            context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                .getString(com.example.utils.AdminSite.PREF_KEY, null)
        ) ?: com.example.utils.AdminSite.DEFAULT_URL
    )
    val adminSiteUrl: StateFlow<String> = _adminSiteUrl

    /** Giriş sonrası bir kez okunur (kural: aktif personel okur). Hata → önbellek/varsayılan kalır. */
    private fun loadAdminSiteConfig() {
        db.collection("config").document("app").get()
            .addOnSuccessListener { doc ->
                val url = com.example.utils.AdminSite.sanitize(doc.getString("adminSiteUrl")) ?: return@addOnSuccessListener
                _adminSiteUrl.value = url
                prefs.edit { putString(com.example.utils.AdminSite.PREF_KEY, url) }
            }
            .addOnFailureListener { e ->
                timber.log.Timber.tag("AppViewModel").w("config/app okunamadı, ${_adminSiteUrl.value} kullanılıyor: ${e.message}")
            }
    }

    private val _clearedNotificationTimestamp = MutableStateFlow(
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getLong("cleared_notification_ts", 0L)
    )
    val clearedNotificationTimestamp: StateFlow<Long> = _clearedNotificationTimestamp

    fun clearApprovedNotifications() {
        val now = System.currentTimeMillis()
        _clearedNotificationTimestamp.value = now
        prefs.edit { putLong("cleared_notification_ts", now) }
    }

    private val _approvedCallEvent = MutableStateFlow<ApprovedCallInfo?>(null)
    val approvedCallEvent: StateFlow<ApprovedCallInfo?> = _approvedCallEvent

    // Shift state
    private val _activeShift = MutableStateFlow<Shift?>(null)
    val activeShift: StateFlow<Shift?> = _activeShift

    private val _activeShiftBreaks = MutableStateFlow<List<ShiftBreak>>(emptyList())
    val activeShiftBreaks: StateFlow<List<ShiftBreak>> = _activeShiftBreaks

    // Announcements state (Manager -> Waiter)
    private val _announcements = MutableStateFlow<List<Announcement>>(emptyList())
    val announcements: StateFlow<List<Announcement>> = _announcements

    private val _branchActiveShifts = MutableStateFlow<Map<String, Shift>>(emptyMap())
    val branchActiveShifts: StateFlow<Map<String, Shift>> = _branchActiveShifts

    private var shiftListenerRegistration: ListenerRegistration? = null
    private var activeShiftBreaksListener: ListenerRegistration? = null
    private var branchActiveShiftsListener: ListenerRegistration? = null
    private var announcementsListenerRegistration: ListenerRegistration? = null
    private var userDirectAnnouncementsListenerRegistration: ListenerRegistration? = null
    private var userDirectLegacyListenerRegistration: ListenerRegistration? = null
    private var userSentAnnouncementsListenerRegistration: ListenerRegistration? = null
    private val branchAnnouncementsMap = java.util.concurrent.ConcurrentHashMap<String, Announcement>()
    private val directAnnouncementsMap = java.util.concurrent.ConcurrentHashMap<String, Announcement>()

    // Listeners list to clean up
    private val activeListeners = mutableListOf<ListenerRegistration>()
    private val knownCallStates = mutableMapOf<String, String>()

    /**
     * Çağrının bu cihazda bekliyor → işlenmiş/iptal geçişinin görüldüğü an (epoch ms).
     * WordPress hazirlaniyor/serviste/tamamlandi yazarken onaylandiAt yazmıyor; süre createdAt'ten
     * sayılınca uzun beklemiş çağrı anında kayboluyordu. Liste her değiştiğinde budanır.
     */
    private val _handledSeenAt = MutableStateFlow<Map<String, Long>>(emptyMap())
    val handledSeenAt: StateFlow<Map<String, Long>> = _handledSeenAt
    private var callsListenerRegistration: ListenerRegistration? = null

    // Admin turu (kullanıcı yönetimi): ilk init'ten ÖNCE tanımlı olmalı (checkCurrentUser → startSessionWatch).
    private val _lastSignIns = MutableStateFlow<Map<String, Long?>>(emptyMap())
    /** uid → Auth son giriş (ms; null = hiç). Yüklenmemiş uid haritada yok. */
    val lastSignIns: StateFlow<Map<String, Long?>> = _lastSignIns
    /** Oturumdaki kullanıcının uid'i (toplu seçimde kendini hariç tutmak için). */
    val myUid: String get() = auth.currentUser?.uid.orEmpty()
    private var ownUserListener: ListenerRegistration? = null
    /** SDK token yenilemede hesabı düşürürse (iptal/silme) uygulama da çıkışa geçer. */
    private val authDropListener = FirebaseAuth.AuthStateListener { a ->
        if (a.currentUser == null && _userRole.value.isNotEmpty()) forceSessionEnd()
    }

    private fun checkCurrentUser() {
        val currentUser = auth.currentUser
        if (currentUser != null) {
            val prefs = context.getSharedPreferences("qr_servis_prefs", Context.MODE_PRIVATE)
            val role = Roles.normalize(prefs.getString("rol", ""))
            val branchId = prefs.getString("branch_id", "") ?: ""
            val ad = prefs.getString("ad", "") ?: ""
            val kullaniciAdi = prefs.getString("kullanici_adi", "") ?: ""

            _userRole.value = role
            _userBranchId.value = branchId
            _userAd.value = ad
            _userKullaniciAdi.value = kullaniciAdi

            listenShiftForUser(currentUser.uid)
            startSessionWatch(currentUser.uid)
            updateFcmTokenIfAvailable()

            if (role.isNotEmpty()) {
                setupListenersForRole(role, branchId)
                startForegroundServiceIfNeeded()
            }

            // Sync user details in background
            db.collection("users").document(currentUser.uid).get()
                .addOnSuccessListener { doc ->
                    if (doc.exists()) {
                        // Yalnızca "rol" alanı ve tam eşleşme (firestore.rules ile aynı).
                        val realRole = Roles.normalize(doc.getString("rol"))
                        if (realRole.isEmpty()) {
                            // Rol geçersiz hale gelmiş (veya migrasyon yapılmamış): oturumu kapat.
                            logout()
                            auth.signOut()
                            return@addOnSuccessListener
                        }
                        val realBranchId = doc.getString("branchId") ?: ""
                        val realAd = doc.getString("ad") ?: ""
                        val realKullaniciAdi = doc.getString("kullaniciAdi") ?: ""

                        prefs.edit {
                            putString("rol", realRole)
                            putString("branch_id", realBranchId)
                            putString("ad", realAd)
                            putString("kullanici_adi", realKullaniciAdi)
                        }

                        _userRole.value = realRole
                        _userBranchId.value = realBranchId
                        _userAd.value = realAd
                        _userKullaniciAdi.value = realKullaniciAdi

                        if (realRole != role || realBranchId != branchId) {
                            setupListenersForRole(realRole, realBranchId)
                        }
                    } else {
                        // User deleted, force logout
                        logout()
                    }
                }
        }
    }

    private fun extractTimestamp(doc: com.google.firebase.firestore.DocumentSnapshot, vararg fieldNames: String): Timestamp? {
        for (name in fieldNames) {
            val value = doc.get(name) ?: continue
            when (value) {
                is Timestamp -> return value
                is java.util.Date -> return Timestamp(value)
                is Number -> {
                    val longVal = value.toLong()
                    return if (longVal > 100_000_000_000L) {
                        Timestamp(java.util.Date(longVal))
                    } else if (longVal > 0) {
                        Timestamp(longVal, 0)
                    } else null
                }
                is String -> {
                    val trimmed = value.trim()
                    if (trimmed.isNotEmpty()) {
                        try {
                            val sdfIso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                            val d = sdfIso.parse(trimmed)
                            if (d != null) return Timestamp(d)
                        } catch (_: Exception) {}
                    }
                }
            }
        }
        return null
    }

    fun ensureShiftListener() {
        val uid = auth.currentUser?.uid ?: ""
        if (uid.isNotEmpty() && shiftListenerRegistration == null) {
            listenShiftForUser(uid)
        }
    }

    fun listenShiftForUser(uid: String) {
        if (uid.isEmpty()) {
            shiftListenerRegistration?.remove()
            shiftListenerRegistration = null
            _activeShift.value = null
            return
        }
        // Vardiya yalnızca saha rollerine özgü (garson, mutfak, bar, komi); müdür/admin vardiya açmaz.
        // Müdür için bu sorgu branchId filtresi taşımaz; gereksiz okuma ve izin hatası olmasın diye açılmaz.
        if (!Roles.isShiftRole(_userRole.value)) {
            shiftListenerRegistration?.remove()
            shiftListenerRegistration = null
            _activeShift.value = null
            return
        }
        if (shiftListenerRegistration != null) return

        shiftListenerRegistration = db.collection("shifts")
            .whereEqualTo("garsonUid", uid)
            .whereEqualTo("durum", "acik")
            .addSnapshotListener { snapshot, error ->
                if (error != null) { reportListenerError("shift", error, { shiftListenerRegistration?.remove(); shiftListenerRegistration = null; listenShiftForUser(uid) }); return@addSnapshotListener }
                if (snapshot == null) return@addSnapshotListener
                clearListenerError("shift")
                if (!snapshot.isEmpty) {
                    val doc = snapshot.documents[0]
                    val shift = Shift(
                        id = doc.id,
                        branchId = doc.getString("branchId") ?: "",
                        garsonUid = doc.getString("garsonUid") ?: "",
                        garsonAd = doc.getString("garsonAd") ?: "",
                        baslangic = extractTimestamp(doc, "baslangic", "startTimestamp", "startTime", "startAt", "createdAt"),
                        bitis = extractTimestamp(doc, "bitis", "endTimestamp", "endTime", "endAt"),
                        durum = doc.getString("durum") ?: "",
                        molada = doc.getBoolean("molada") ?: false,
                        molaBaslangic = extractTimestamp(doc, "molaBaslangic", "breakStart")
                    )
                    _activeShift.value = shift
                    listenActiveShiftBreaks(shift.id)
                    if (_userRole.value == "garson") {
                        if (!shift.molada) {
                            startForegroundService()
                        } else {
                            stopForegroundService()
                        }
                    }
                } else {
                    _activeShift.value = null
                    stopActiveShiftBreaksListener()
                    if (_userRole.value == "garson") {
                        stopForegroundService()
                    }
                }
            }
    }

    private fun listenActiveShiftBreaks(shiftId: String) {
        activeShiftBreaksListener?.remove()
        if (shiftId.isEmpty()) {
            _activeShiftBreaks.value = emptyList()
            return
        }
        activeShiftBreaksListener = db.collection("shifts").document(shiftId)
            .collection("molalar")
            .addSnapshotListener { snapshot, error ->
                if (error != null) { reportListenerError("shiftBreaks", error, { listenActiveShiftBreaks(shiftId) }); return@addSnapshotListener }
                if (snapshot == null) return@addSnapshotListener
                clearListenerError("shiftBreaks")
                val list = snapshot.documents.map { doc ->
                    ShiftBreak(
                        id = doc.id,
                        baslangic = extractTimestamp(doc, "baslangic", "startTimestamp", "startTime", "startAt", "createdAt"),
                        bitis = extractTimestamp(doc, "bitis", "endTimestamp", "endTime", "endAt")
                    )
                }.sortedByDescending { it.baslangic?.seconds ?: 0L }
                _activeShiftBreaks.value = list
            }
    }

    private fun stopActiveShiftBreaksListener() {
        activeShiftBreaksListener?.remove()
        activeShiftBreaksListener = null
        _activeShiftBreaks.value = emptyList()
    }

    /** Faz D: cihazda son başarılı girişteki işletme kodu (çıkışta silinmez; ayrı tercih dosyası). */
    fun rememberedBusinessCode(): String =
        context.getSharedPreferences(LOGIN_PREFS, Context.MODE_PRIVATE).getString(KEY_ISLETME_KODU, "") ?: ""

    /**
     * Faz D: [isletmeKodu] (ya da kullanıcı adındaki "@kod") doluysa önce kodlu e-posta, kimlik hatasında bir kez
     * eski biçim (mevcut hesaplar). En çok 2 Auth isteği; kodlu planda hata mesajı hangi denemenin düştüğünü söylemez.
     */
    fun login(kullaniciAdi: String, sifre: String, isletmeKodu: String = "") {
        if (kullaniciAdi.isBlank() || sifre.isBlank()) {
            _loginState.value = LoginState.Error(com.example.utils.GirisPlani.BOS_HATA)
            return
        }
        val plan = when (val p = com.example.utils.GirisPlani.olustur(kullaniciAdi, isletmeKodu)) {
            is com.example.utils.GirisPlani.Hata -> { _loginState.value = LoginState.Error(p.mesaj); return }
            is com.example.utils.GirisPlani.Plan -> p
        }

        _loginState.value = LoginState.Loading
        viewModelScope.launch {
            val r = com.example.utils.GirisPlani.yurut(plan, { (it as? com.google.firebase.auth.FirebaseAuthException)?.errorCode }) { email ->
                auth.signInWithEmailAndPassword(email, sifre).awaitTask()
            }
            when (r) {
                is com.example.utils.GirisPlani.Basarisiz -> _loginState.value = LoginState.Error(
                    com.example.utils.GirisPlani.hataMesaji(plan, r.hataKodu, ErrorUtils.parseError(r.hata, "Kullanıcı adı veya şifre hatalı"))
                )
                is com.example.utils.GirisPlani.Basarili -> onSignedIn(auth.currentUser?.uid ?: "", plan.kod.orEmpty())
            }
        }
    }

    private fun onSignedIn(uid: String, girilenKod: String) {
                db.collection("users").document(uid).get()
                    .addOnSuccessListener { doc ->
                        if (doc.exists()) {
                            // Yalnızca "rol" alanı ve tam eşleşme (firestore.rules ile aynı).
                            val role = Roles.normalize(doc.getString("rol"))
                            if (role.isEmpty()) {
                                // Rolü admin/mudur/garson dışında olan hesap: kurallar her okumayı reddeder.
                                auth.signOut()
                                _loginState.value = LoginState.Error("Hesabınıza geçerli bir rol atanmamış. Lütfen yöneticinize başvurun.")
                                return@addOnSuccessListener
                            }
                            val branchId = doc.getString("branchId") ?: ""
                            val ad = doc.getString("ad") ?: ""
                            val username = doc.getString("kullaniciAdi") ?: ""

                            // Save locally
                            val prefs = context.getSharedPreferences("qr_servis_prefs", Context.MODE_PRIVATE)
                            prefs.edit {
                                putString("rol", role)
                                putString("branch_id", branchId)
                                putString("ad", ad)
                                putString("kullanici_adi", username)
                            }

                            _userRole.value = role
                            _userBranchId.value = branchId
                            _userAd.value = ad
                            _userKullaniciAdi.value = username
                            context.getSharedPreferences(LOGIN_PREFS, Context.MODE_PRIVATE).edit {
                                putString(KEY_ISLETME_KODU, girilenKod)
                            }

                            listenShiftForUser(uid)
                            startSessionWatch(uid)

                            setupListenersForRole(role, branchId)
                            updateFcmTokenIfAvailable()
                            startForegroundServiceIfNeeded()
                            _loginState.value = LoginState.Success
                        } else {
                            auth.signOut()
                            _loginState.value = LoginState.Error("Kullanıcı kaydı bulunamadı.")
                        }
                    }
                    .addOnFailureListener { e ->
                        auth.signOut()
                        _loginState.value = LoginState.Error(ErrorUtils.parseError(e, "Kullanıcı kaydı bulunamadı."))
                    }
    }

    private var logoutJob: kotlinx.coroutines.Job? = null

    /**
     * Çıkış (F8 düzeltmesi): signOut'tan ÖNCE users/{uid}.fcmToken = "" ve FirebaseMessaging.deleteToken()
     * (her biri ≤3 sn; başarısızsa log, çıkış sürer), sonra yerel tercihler (rol/şube dahil) silinir, sonra signOut.
     * Çift dokunuş tek çıkış. Bu arada başka kullanıcı giriş yaptıysa onun oturumu kapatılmaz.
     */
    fun logout() {
        if (logoutJob?.isActive == true) return
        stopSessionWatch()
        _lastSignIns.value = emptyMap()
        com.example.utils.SoundSettingsManager.stopActiveSound()
        stopForegroundService()
        shiftListenerRegistration?.remove()
        shiftListenerRegistration = null
        _activeShift.value = null

        // Clear listeners
        clearAllListeners()

        val uid = auth.currentUser?.uid
        logoutJob = viewModelScope.launch {
            com.example.utils.LogoutSequence.run(object : com.example.utils.LogoutSequence.Steps {
                override suspend fun clearRemoteToken() {
                    if (uid != null) db.collection("users").document(uid).update("fcmToken", "").awaitTask()
                }
                override suspend fun deleteLocalToken() {
                    com.google.firebase.messaging.FirebaseMessaging.getInstance().deleteToken().awaitTask()
                }
                override fun clearLocalSession() {
                    val prefs = context.getSharedPreferences("qr_servis_prefs", Context.MODE_PRIVATE)
                    prefs.edit { clear() }
                    _userRole.value = ""
                    _userBranchId.value = ""
                    _userAd.value = ""
                    _userKullaniciAdi.value = ""
                    _loginState.value = LoginState.Idle
                    _pushTarget.value = null
                }
                override fun signOut() {
                    if (uid == null || auth.currentUser?.uid == uid) auth.signOut()
                }
            }, log = { timber.log.Timber.tag("Logout").w(it) })
        }
    }

    // ===================== F8: bildirime dokununca hedef ekran =====================
    private val _pushTarget = MutableStateFlow<String?>(null)
    /** TicketPush.TARGET_* — ilgili rol ekranı tüketir ([consumePushTarget]). */
    val pushTarget: StateFlow<String?> = _pushTarget
    fun setPushTarget(target: String?) {
        if (!target.isNullOrBlank() && target != com.example.utils.TicketPush.TARGET_HOME) _pushTarget.value = target
    }
    fun consumePushTarget() { _pushTarget.value = null }

    private fun startForegroundServiceIfNeeded() {
        val role = _userRole.value
        val branchId = _userBranchId.value
        if (branchId.isNotEmpty()) {
            if (role == "mudur") {
                startForegroundService()
            } else if (role == "garson") {
                val shift = _activeShift.value
                if (shift != null && !shift.molada) {
                    startForegroundService()
                } else {
                    stopForegroundService()
                }
            }
        }
    }

    private fun startForegroundService() {
        try {
            val serviceIntent = Intent(context, CallsForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        } catch (e: Exception) {
            // Android 12+: arka plandan FGS başlatma yasak (ForegroundServiceStartNotAllowedException).
            timber.log.Timber.tag("AppViewModel").w(e, "Çağrı servisi başlatılamadı")
        }
    }

    fun stopForegroundService() {
        com.example.utils.SoundSettingsManager.stopActiveSound()
        com.example.utils.SoundSettingsManager.clearCallAlerts(CALL_ALERT_SOURCE)
        try {
            val serviceIntent = Intent(context, CallsForegroundService::class.java)
            context.stopService(serviceIntent)
        } catch (e: Exception) {
            timber.log.Timber.tag("AppViewModel").w(e, "Çağrı servisi durdurulamadı")
        }
    }

    private var currentBranchListener: ListenerRegistration? = null

    fun listenToCurrentBranch(branchId: String) {
        if (branchId.isEmpty()) return
        currentBranchListener?.remove()
        currentBranchListener = db.collection("branches").document(branchId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) { reportListenerError("currentBranch", error, { listenToCurrentBranch(branchId) }); return@addSnapshotListener }
                if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                clearListenerError("currentBranch")
                _currentBranch.value = Branch(
                    id = snapshot.id,
                    ad = snapshot.getString("ad") ?: "",
                    slug = snapshot.getString("slug") ?: "",
                    // ŞÜPHELİ: apiKey 3 public depoda (license-server, anasite, qr-menu-suite) kullanılmıyor; private depolar doğrulanınca özellik silinecek.
                    apiKey = snapshot.getString("apiKey") ?: "",
                    lat = snapshot.getDouble("lat"),
                    lng = snapshot.getDouble("lng"),
                    radius = snapshot.getDouble("radius") ?: 150.0,
                    locationCheckEnabled = snapshot.getBoolean("locationCheckEnabled") ?: true,
                    aktif = snapshot.getBoolean("aktif") ?: true,
                    createdAt = snapshot.getTimestamp("createdAt"),
                    isletmeKodu = snapshot.getString("isletmeKodu")
                )
            }
    }

    private fun clearAllListeners() {
        _rosterLoaded.value = false
        failedListeners.clear()
        _listenerError.value = null
        activeListeners.forEach { it.remove() }
        activeListeners.clear()
        callsListenerRegistration?.remove()
        callsListenerRegistration = null
        com.example.utils.SoundSettingsManager.clearCallAlerts(CALL_ALERT_SOURCE)
        stopAnnouncementsListener()
        stopActiveShiftBreaksListener()
        branchActiveShiftsListener?.remove()
        branchActiveShiftsListener = null
        currentBranchListener?.remove()
        currentBranchListener = null
        _currentBranch.value = null
        _allUsers.value = emptyList()
        _branchActiveShifts.value = emptyMap()
        knownCallStates.clear()
        _handledSeenAt.value = emptyMap()
        stopMyTicketsListener()
        closeAllStations(); closeBranchTickets(); closePendingQr()
        _myTickets.value = emptyList()
        menuCache.clear()
        _menuState.value = MenuUiState()
        pendingOrder.onCleared()
    }

    private fun setupListenersForRole(role: String, branchId: String) {
        clearAllListeners()
        loadAdminSiteConfig()

        if (branchId.isNotEmpty()) {
            listenToCurrentBranch(branchId)
        }

        if (role == "admin") {
            // Listen to all branches
            val branchesListener = db.collection("branches")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .addSnapshotListener { snapshots, error ->
                    if (error != null) { reportListenerError("role", error, { setupListenersForRole(role, branchId) }); return@addSnapshotListener }
                    if (snapshots == null) return@addSnapshotListener
                    clearListenerError("role")
                    val list = snapshots.documents.map { doc ->
                        Branch(
                            id = doc.id,
                            ad = doc.getString("ad") ?: "",
                            slug = doc.getString("slug") ?: "",
                            // ŞÜPHELİ: apiKey 3 public depoda (license-server, anasite, qr-menu-suite) kullanılmıyor; private depolar doğrulanınca özellik silinecek.
                            apiKey = doc.getString("apiKey") ?: "",
                            lat = doc.getDouble("lat"),
                            lng = doc.getDouble("lng"),
                            radius = doc.getDouble("radius") ?: 150.0,
                            locationCheckEnabled = doc.getBoolean("locationCheckEnabled") ?: true,
                            aktif = doc.getBoolean("aktif") ?: true,
                            createdAt = doc.getTimestamp("createdAt"),
                            siteUrl = doc.getString("siteUrl"),
                            sonEslesme = doc.getTimestamp("sonEslesme"),
                            sonAnahtarYenileme = doc.getTimestamp("sonAnahtarYenileme"),
                            siparisAkisi = doc.getString("siparisAkisi"),
                            isletmeKodu = doc.getString("isletmeKodu")
                        )
                    }
                    _branches.value = list
                    _rosterLoaded.value = true
                }
            activeListeners.add(branchesListener)

            // Listen to all users so Admin can see personnel counts per branch
            val usersListener = db.collection("users")
                .addSnapshotListener { snapshots, error ->
                    if (error != null) { reportListenerError("role", error, { setupListenersForRole(role, branchId) }); return@addSnapshotListener }
                    if (snapshots == null) return@addSnapshotListener
                    clearListenerError("role")
                    val list = snapshots.documents.map { doc ->
                        User(
                            uid = doc.id,
                            kullaniciAdi = doc.getString("kullaniciAdi") ?: "",
                            rol = doc.getString("rol") ?: "",
                            branchId = doc.getString("branchId") ?: "",
                            ad = doc.getString("ad") ?: "",
                            fcmToken = doc.getString("fcmToken") ?: "",
                            aktif = doc.getBoolean("aktif") ?: true,
                            createdAt = doc.getTimestamp("createdAt"),
                            isletmeKodu = doc.getString("isletmeKodu") ?: ""
                        )
                    }
                    _allUsers.value = list
                }
            activeListeners.add(usersListener)
            startAnnouncementsListener()
        } else if (role == "mudur") {
            // Listen to tables
            val tablesListener = db.collection("tables")
                .whereEqualTo("branchId", branchId)
                .addSnapshotListener { snapshots, error ->
                    if (error != null) { reportListenerError("role", error, { setupListenersForRole(role, branchId) }); return@addSnapshotListener }
                    if (snapshots == null) return@addSnapshotListener
                    clearListenerError("role")
                    _tables.value = snapshots.documents.map { tableFrom(it) }
                }
            activeListeners.add(tablesListener)

            // Listen to waiters
            val waitersListener = db.collection("users")
                .whereEqualTo("branchId", branchId)
                .whereIn("rol", Roles.SHIFT_ROLES.toList())
                .addSnapshotListener { snapshots, error ->
                    if (error != null) { reportListenerError("role", error, { setupListenersForRole(role, branchId) }); return@addSnapshotListener }
                    if (snapshots == null) return@addSnapshotListener
                    clearListenerError("role")
                    val list = snapshots.documents.map { doc ->
                        User(
                            uid = doc.id,
                            kullaniciAdi = doc.getString("kullaniciAdi") ?: "",
                            rol = doc.getString("rol") ?: "",
                            branchId = doc.getString("branchId") ?: "",
                            ad = doc.getString("ad") ?: "",
                            fcmToken = doc.getString("fcmToken") ?: "",
                            aktif = doc.getBoolean("aktif") ?: true,
                            createdAt = doc.getTimestamp("createdAt"),
                            isletmeKodu = doc.getString("isletmeKodu") ?: ""
                        )
                    }
                    _waiters.value = list
                    _rosterLoaded.value = true
                }
            activeListeners.add(waitersListener)

            // Listen to active calls and announcements
            startCallsListener(branchId)
            startAnnouncementsListener(branchId)
        } else if (role == "garson") {
            // Listen to active calls and announcements
            startCallsListener(branchId)
            startAnnouncementsListener(branchId)
        } else if (role in Roles.STATION_ROLES) {
            // Mutfak/bar/komi: çağrıları GÖRMEZ (kurallar reddeder); yalnızca duyurular.
            startAnnouncementsListener(branchId)
        }
    }

    fun startCallsListener(branchId: String) {
        if (branchId.isEmpty()) return
        callsListenerRegistration?.remove()
        callAlertsSinceMs = System.currentTimeMillis()

        // Son 24 saat (createdAt; WordPress de createdAt yazıyor). İndeks: calls (branchId, createdAt).
        val since = Timestamp(java.util.Date(CallStatus.liveWindowStartMs()))
        val listener = db.collection("calls")
            .whereEqualTo("branchId", branchId)
            .whereGreaterThanOrEqualTo("createdAt", since)
            .addSnapshotListener { snapshots, error ->
                if (error != null) { reportListenerError("calls", error, { startCallsListener(branchId) }); return@addSnapshotListener }
                if (snapshots == null) return@addSnapshotListener
                clearListenerError("calls")

                val list = snapshots.documents.map { doc -> parseCallDoc(doc) }
                    .sortedByDescending { it.createdAt?.seconds ?: Long.MAX_VALUE }

                _calls.value = list
                // Ses politikası (servisle ortak): başka cihazdan onay/iptal dahil, bekleyen kalmadıysa ses durur.
                pushCallAlerts()

                // Check for state transitions (bekliyor -> onaylandi)
                for (dc in snapshots.documentChanges) {
                    val doc = dc.document
                    val callId = doc.id
                    val status = doc.safeString("durum") ?: ""
                    val masaNo = doc.safeString("masaNo") ?: ""
                    val onaylayanAd = doc.safeString("onaylayanAd") ?: ""

                    if (dc.type == DocumentChange.Type.MODIFIED) {
                        val oldStatus = knownCallStates[callId]
                        if (oldStatus != null && !CallStatus.isHandled(oldStatus) && CallStatus.isHandled(status) &&
                            !_handledSeenAt.value.containsKey(callId)
                        ) {
                            _handledSeenAt.value = _handledSeenAt.value + (callId to System.currentTimeMillis())
                        }
                        // WordPress paneli onaylandi yerine doğrudan hazirlaniyor yazar.
                        if (CallStatus.isPending(oldStatus) && CallStatus.isProcessed(status)) {
                            _approvedCallEvent.value = ApprovedCallInfo(masaNo, onaylayanAd)
                        }
                    }
                    knownCallStates[callId] = status
                }
                // Listede olmayan çağrıların kaydı tutulmaz (bellek sızıntısı yok).
                val ids = list.mapTo(HashSet()) { it.id }
                if (_handledSeenAt.value.keys.any { it !in ids }) {
                    _handledSeenAt.value = _handledSeenAt.value.filterKeys { it in ids }
                }
                knownCallStates.keys.retainAll(ids)
            }
        callsListenerRegistration = listener
    }

    private fun parseCallDoc(doc: com.google.firebase.firestore.DocumentSnapshot): Call {
                @Suppress("UNCHECKED_CAST")
                val itemsRaw = doc.get("items") as? List<Map<String, Any>>
                val itemsParsed = itemsRaw?.map { itemMap ->
                    CallOrderItem(
                        urunAdi = itemMap["urunAdi"] as? String ?: "",
                        adet = (itemMap["adet"] as? Number)?.toLong() ?: 1L,
                        notOrijinal = itemMap["notOrijinal"] as? String,
                        notTr = itemMap["notTr"] as? String,
                        ceviri_hata = itemMap["ceviri_hata"] as? Boolean
                    )
                } ?: emptyList()

            return Call(
                    id = doc.id,
                    // WordPress alanları farklı tipte yazabilir (ör. onaylayanUid = WP kullanıcı ID'si);
                    // tip güvenli okuma, yanlış tipte çökme yerine boş değer verir.
                    branchId = doc.safeString("branchId") ?: "",
                    masaNo = doc.safeString("masaNo") ?: "",
                    tip = doc.safeString("tip") ?: "",
                    durum = doc.safeString("durum") ?: "",
                    onaylayanUid = doc.safeString("onaylayanUid") ?: "",
                    onaylayanAd = doc.safeString("onaylayanAd") ?: "",
                    createdAt = doc.safeTimestamp("createdAt"),
                    onaylandiAt = doc.safeTimestamp("onaylandiAt"),
                    items = itemsParsed,
                    notDili = doc.safeString("notDili"),
                    iptalNedeni = doc.safeString("iptalNedeni") ?: "",
                    iptalEdenAd = doc.safeString("iptalEdenAd") ?: "",
                    iptalAt = doc.safeTimestamp("iptalAt"),
                    odemeYontemi = doc.safeString("odemeYontemi")
                )
    }

    // --- Çağrı geçmişi (sayfalı) ---
    private val _historyCalls = MutableStateFlow<List<Call>>(emptyList())
    val historyCalls: StateFlow<List<Call>> = _historyCalls
    private val _historyLoading = MutableStateFlow(false)
    val historyLoading: StateFlow<Boolean> = _historyLoading
    private var historyLastDoc: com.google.firebase.firestore.DocumentSnapshot? = null
    private var historyEndReached = false
    private var historyQueryKey: Triple<String, Long, Long>? = null

    /**
     * İşlem görmüş çağrılar, createdAt'e göre en yeniden eskiye, 50'şer.
     * İndeks: calls (branchId ASC, durum ASC, createdAt DESC).
     */
    fun loadCallHistoryPage(branchId: String, startMs: Long, endMs: Long, reset: Boolean) {
        if (branchId.isEmpty()) return
        val key = Triple(branchId, startMs, endMs)
        if (reset || key != historyQueryKey) {
            historyQueryKey = key
            historyLastDoc = null
            historyEndReached = false
            _historyCalls.value = emptyList()
        }
        if (_historyLoading.value || historyEndReached) return
        _historyLoading.value = true
        var q = db.collection("calls")
            .whereEqualTo("branchId", branchId)
            .whereIn("durum", CallStatus.HANDLED.toList())
            .whereGreaterThanOrEqualTo("createdAt", Timestamp(java.util.Date(startMs)))
        if (endMs != Long.MAX_VALUE) q = q.whereLessThanOrEqualTo("createdAt", Timestamp(java.util.Date(endMs)))
        q = q.orderBy("createdAt", Query.Direction.DESCENDING).limit(CALL_HISTORY_PAGE_SIZE)
        historyLastDoc?.let { q = q.startAfter(it) }
        q.get()
            .addOnSuccessListener { snap ->
                if (historyQueryKey != key) return@addOnSuccessListener
                clearListenerError("callHistory")
                historyLastDoc = snap.documents.lastOrNull() ?: historyLastDoc
                if (snap.size() < CALL_HISTORY_PAGE_SIZE) historyEndReached = true
                _historyCalls.value = _historyCalls.value + snap.documents.map { parseCallDoc(it) }
                _historyLoading.value = false
            }
            .addOnFailureListener { e ->
                _historyLoading.value = false
                reportListenerError("callHistory", e) { loadCallHistoryPage(branchId, startMs, endMs, reset = true) }
            }
    }

    fun stopCallsListener() {
        callsListenerRegistration?.remove()
        callsListenerRegistration = null
        com.example.utils.SoundSettingsManager.clearCallAlerts(CALL_ALERT_SOURCE)
    }

    fun clearApprovedCallEvent() {
        _approvedCallEvent.value = null
    }

    // --- ANNOUNCEMENT OPERATIONS (Admin & Manager -> Personnel) ---
    private fun updateCombinedAnnouncements() {
        val role = _userRole.value.trim().lowercase()
        val myBranch = _userBranchId.value
        val myUid = auth.currentUser?.uid ?: ""

        val rawList = (branchAnnouncementsMap.values + directAnnouncementsMap.values)
            .distinctBy { it.id }

        val filtered = when (role) {
            "admin" -> rawList
            "mudur" -> rawList.filter {
                it.branchId == myBranch || it.branchId == "all" ||
                it.targetBranchId == myBranch || it.targetBranchId == "all" ||
                it.targetType == "all_staff" ||
                it.targetType == "all" ||
                it.targetUserUid == myUid ||
                it.targetUserId == myUid ||
                it.senderUid == myUid
            }
            else -> rawList.filter {
                it.targetType == "all_staff" ||
                it.targetType == "all" ||
                (it.targetType == "branch" && (it.branchId == myBranch || it.targetBranchId == myBranch || it.branchId == "all")) ||
                it.targetUserUid == myUid ||
                it.targetUserId == myUid
            }
        }

        _announcements.value = filtered.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
    }

    private fun parseAnnouncementDoc(doc: com.google.firebase.firestore.DocumentSnapshot): Announcement {
        @Suppress("UNCHECKED_CAST")
        val readList = doc.get("readUids") as? List<String> ?: emptyList()
        val targetUid = doc.getString("targetUserUid") ?: doc.getString("targetUserId") ?: ""
        return Announcement(
            id = doc.id,
            branchId = doc.getString("branchId") ?: "",
            branchName = doc.getString("branchName") ?: "",
            senderUid = doc.getString("senderUid") ?: "",
            senderName = doc.getString("senderName") ?: "",
            senderRole = doc.getString("senderRole") ?: "mudur",
            targetType = doc.getString("targetType") ?: "all",
            targetBranchId = doc.getString("targetBranchId") ?: doc.getString("branchId") ?: "",
            targetBranchName = doc.getString("targetBranchName") ?: doc.getString("branchName") ?: "",
            targetUserUid = targetUid,
            targetUserId = targetUid,
            targetUserName = doc.getString("targetUserName") ?: "",
            title = doc.getString("title") ?: "",
            message = doc.getString("message") ?: "",
            createdAt = doc.getTimestamp("createdAt"),
            active = doc.getBoolean("active") ?: true,
            readUids = readList
        )
    }

    fun startAnnouncementsListener(branchId: String = "") {
        announcementsListenerRegistration?.remove()
        userDirectAnnouncementsListenerRegistration?.remove()
        userDirectLegacyListenerRegistration?.remove()
        userSentAnnouncementsListenerRegistration?.remove()
        branchAnnouncementsMap.clear()
        directAnnouncementsMap.clear()

        val role = _userRole.value.trim().lowercase()
        val effectiveBranchId = if (branchId.isNotEmpty()) branchId else _userBranchId.value
        val currentUid = auth.currentUser?.uid ?: ""

        // Listener 1: Branch & Global announcements
        val query = if (role == "admin" && effectiveBranchId.isEmpty()) {
            db.collection("announcements")
                .whereEqualTo("active", true)
        } else {
            val branchFilterList = if (effectiveBranchId.isNotEmpty() && effectiveBranchId != "all") {
                listOf(effectiveBranchId, "all")
            } else {
                listOf("all")
            }
            db.collection("announcements")
                .whereIn("branchId", branchFilterList)
                .whereEqualTo("active", true)
        }

        announcementsListenerRegistration = query.addSnapshotListener { snapshots, error ->
            if (error != null) { reportListenerError("announcements", error, { startAnnouncementsListener(branchId) }); return@addSnapshotListener }
            if (snapshots == null) return@addSnapshotListener
            clearListenerError("announcements")

            branchAnnouncementsMap.clear()
            for (doc in snapshots.documents) {
                val announcement = parseAnnouncementDoc(doc)
                branchAnnouncementsMap[announcement.id] = announcement
            }
            updateCombinedAnnouncements()
        }

        // Listener 2: Direct announcements for current user (targetUserUid)
        if (currentUid.isNotEmpty()) {
            userDirectAnnouncementsListenerRegistration = db.collection("announcements")
                .whereEqualTo("targetUserUid", currentUid)
                .whereEqualTo("active", true)
                .addSnapshotListener { snapshots, error ->
                    if (error != null) { reportListenerError("announcements", error, { startAnnouncementsListener(branchId) }); return@addSnapshotListener }
                    if (snapshots == null) return@addSnapshotListener
                    clearListenerError("announcements")

                    for (doc in snapshots.documents) {
                        val announcement = parseAnnouncementDoc(doc)
                        directAnnouncementsMap[announcement.id] = announcement
                    }
                    updateCombinedAnnouncements()
                }

            // Listener 3: Legacy direct announcements (targetUserId)
            userDirectLegacyListenerRegistration = db.collection("announcements")
                .whereEqualTo("targetUserId", currentUid)
                .whereEqualTo("active", true)
                .addSnapshotListener { snapshots, error ->
                    if (error != null) { reportListenerError("announcements", error, { startAnnouncementsListener(branchId) }); return@addSnapshotListener }
                    if (snapshots == null) return@addSnapshotListener
                    clearListenerError("announcements")
                    for (doc in snapshots.documents) {
                        val announcement = parseAnnouncementDoc(doc)
                        directAnnouncementsMap[announcement.id] = announcement
                    }
                    updateCombinedAnnouncements()
                }

            // Listener 4: Announcements sent by current user (for manager/admin history)
            userSentAnnouncementsListenerRegistration = db.collection("announcements")
                .whereEqualTo("senderUid", currentUid)
                .whereEqualTo("active", true)
                .addSnapshotListener { snapshots, error ->
                    if (error != null) { reportListenerError("announcements", error, { startAnnouncementsListener(branchId) }); return@addSnapshotListener }
                    if (snapshots == null) return@addSnapshotListener
                    clearListenerError("announcements")
                    for (doc in snapshots.documents) {
                        val announcement = parseAnnouncementDoc(doc)
                        directAnnouncementsMap[announcement.id] = announcement
                    }
                    updateCombinedAnnouncements()
                }
        }
    }

    fun stopAnnouncementsListener() {
        announcementsListenerRegistration?.remove()
        announcementsListenerRegistration = null
        userDirectAnnouncementsListenerRegistration?.remove()
        userDirectAnnouncementsListenerRegistration = null
        userDirectLegacyListenerRegistration?.remove()
        userDirectLegacyListenerRegistration = null
        userSentAnnouncementsListenerRegistration?.remove()
        userSentAnnouncementsListenerRegistration = null
        branchAnnouncementsMap.clear()
        directAnnouncementsMap.clear()
        _announcements.value = emptyList()
    }

    fun sendAnnouncement(
        branchId: String,
        branchName: String = "",
        title: String,
        message: String,
        targetType: String, // "all_staff" (Tüm Personel), "all" (Şubedeki Tüm Garsonlar), "branch" (Belirli Şube), "user" (Belirli Personel)
        targetBranchId: String = "",
        targetBranchName: String = "",
        targetUserUid: String = "",
        targetUserName: String = "",
        onSuccess: (String) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            onError("Oturum süreniz dolmuş, lütfen tekrar giriş yapın.")
            return
        }
        val uid = currentUser.uid

        // Robust role determination
        // Rol yalnızca users/{uid}.rol'den gelir; e-posta veya boş şube admin yetkisi VERMEZ.
        val role = Roles.normalize(_userRole.value)

        // Role authorization check
        if (role == "garson") {
            onError("Garsonların duyuru gönderme yetkisi bulunmamaktadır.")
            return
        }
        if (role != "admin" && role != "mudur") {
            onError("Yalnızca Yönetici ve Şube Müdürleri duyuru gönderebilir.")
            return
        }

        // Title and message validation
        if (title.isBlank() || message.isBlank()) {
            onError("Duyuru başlığı ve mesajı boş bırakılamaz.")
            return
        }

        // Branch and Manager boundaries check
        val finalBranchId: String
        val finalBranchName: String
        val finalTargetBranchId: String

        if (role == "mudur") {
            val managerBranchId = _userBranchId.value
            if (managerBranchId.isEmpty()) {
                onError("Şube yetkiniz bulunamadı.")
                return
            }
            if (targetType == "all_staff" || branchId == "all" || targetBranchId == "all") {
                onError("Şube müdürleri tüm şirkete duyuru gönderemez, yalnızca kendi şubelerine gönderebilir.")
                return
            }
            if (branchId.isNotEmpty() && branchId != managerBranchId) {
                onError("Yalnızca kendi şubenize duyuru gönderebilirsiniz.")
                return
            }
            if (targetType == "user" && targetUserUid.isNotEmpty()) {
                val targetUser = _allUsers.value.find { it.uid == targetUserUid }
                    ?: _waiters.value.find { it.uid == targetUserUid }
                if (targetUser != null && targetUser.branchId.isNotEmpty() && targetUser.branchId != managerBranchId) {
                    onError("Yalnızca kendi şubenizdeki personeli hedefleyebilirsiniz.")
                    return
                }
            }
            finalBranchId = managerBranchId
            finalTargetBranchId = managerBranchId
            finalBranchName = branchName.ifEmpty {
                _branches.value.find { it.id == managerBranchId }?.ad ?: "Şubem"
            }
        } else {
            // Admin role:
            when (targetType) {
                "all_staff" -> {
                    finalBranchId = "all"
                    finalTargetBranchId = "all"
                    finalBranchName = "Tüm Şubeler"
                }
                "branch", "all" -> {
                    finalBranchId = if (branchId.isNotEmpty() && branchId != "all") branchId else targetBranchId
                    if (finalBranchId.isEmpty()) {
                        onError("Lütfen hedef şube seçin.")
                        return
                    }
                    finalTargetBranchId = finalBranchId
                    val matchedBranch = _branches.value.find { it.id == finalBranchId }
                    finalBranchName = branchName.ifEmpty { matchedBranch?.ad ?: targetBranchName }
                }
                "user" -> {
                    var resolvedBranchId = if (branchId.isNotEmpty() && branchId != "all") branchId else targetBranchId
                    if (resolvedBranchId.isEmpty() && targetUserUid.isNotEmpty()) {
                        resolvedBranchId = _allUsers.value.find { it.uid == targetUserUid }?.branchId
                            ?: _waiters.value.find { it.uid == targetUserUid }?.branchId ?: ""
                    }
                    finalBranchId = if (resolvedBranchId.isNotEmpty()) resolvedBranchId else "all"
                    finalTargetBranchId = finalBranchId
                    val matchedBranch = _branches.value.find { it.id == finalBranchId }
                    finalBranchName = branchName.ifEmpty { matchedBranch?.ad ?: targetBranchName.ifEmpty { "Genel" } }
                }
                else -> {
                    finalBranchId = if (branchId.isNotEmpty()) branchId else "all"
                    finalTargetBranchId = finalBranchId
                    finalBranchName = branchName.ifEmpty { "Tüm Şubeler" }
                }
            }
        }

        val senderName = _userAd.value.ifBlank {
            if (role == "admin") "Yönetici (Admin)" else "Şube Müdürü"
        }

        val data = hashMapOf(
            "branchId" to finalBranchId,
            "branchName" to finalBranchName,
            "senderUid" to uid,
            "senderName" to senderName,
            "senderRole" to role,
            "targetType" to targetType,
            "targetBranchId" to finalTargetBranchId,
            "targetBranchName" to finalBranchName,
            "targetUserUid" to targetUserUid,
            "targetUserId" to targetUserUid,
            "targetUserName" to targetUserName,
            "title" to title.trim(),
            "message" to message.trim(),
            "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
            "active" to true,
            "readUids" to emptyList<String>()
        )

        db.collection("announcements").add(data)
            .addOnSuccessListener {
                logAuditEvent(
                    branchId = finalBranchId,
                    action = "Duyuru Gönderildi",
                    details = "Başlık: ${title.trim()} | Hedef: $targetType" +
                            if (targetUserName.isNotEmpty()) " ($targetUserName)" else " ($finalBranchName)"
                )

                // FCM push availability check
                val playServicesAvailable = try {
                    val availability = com.google.android.gms.common.GoogleApiAvailability.getInstance()
                    availability.isGooglePlayServicesAvailable(context) == com.google.android.gms.common.ConnectionResult.SUCCESS
                } catch (_: Exception) {
                    false
                }

                val hasPushToken = if (targetType == "user") {
                    val targetUser = _allUsers.value.find { it.uid == targetUserUid }
                        ?: _waiters.value.find { it.uid == targetUserUid }
                    !targetUser?.fcmToken.isNullOrBlank()
                } else {
                    true
                }

                val statusMessage = if (!playServicesAvailable || (!hasPushToken && targetType == "user")) {
                    "Duyuru kaydedildi ancak bildirim gönderilemedi."
                } else {
                    "Duyuru gönderildi"
                }

                onSuccess(statusMessage)
            }
            .addOnFailureListener { e ->
                timber.log.Timber.tag("AppViewModel").e(e, "sendAnnouncement failed: ${e.message}")
                onError(ErrorUtils.parseError(e, "Duyuru gönderilemedi. İnternet bağlantınızı kontrol edip tekrar deneyin."))
            }
    }

    fun markAnnouncementAsRead(announcementId: String, onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {
        val uid = auth.currentUser?.uid ?: return
        if (announcementId.isEmpty()) return

        // 1. Write per-user subcollection record
        db.collection("announcements").document(announcementId)
            .collection("reads").document(uid)
            .set(hashMapOf(
                "uid" to uid,
                "readAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
            ))

        // 2. Add to readUids array for fast reactive update
        db.collection("announcements").document(announcementId)
            .update("readUids", com.google.firebase.firestore.FieldValue.arrayUnion(uid))
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Okundu işaretlenemedi.")) }
    }

    fun updateFcmTokenIfAvailable() {
        val currentUser = auth.currentUser ?: return
        try {
            val availability = com.google.android.gms.common.GoogleApiAvailability.getInstance()
            val resultCode = availability.isGooglePlayServicesAvailable(context)
            if (resultCode != com.google.android.gms.common.ConnectionResult.SUCCESS) {
                timber.log.Timber.tag("FCM").d("Google Play Services is not available ($resultCode), skipping FCM token update.")
                return
            }

            // firebase-messaging 25.1.0: getToken() deprecated, yerine geçen public API yok.
            @Suppress("DEPRECATION")
            val tokenTask = com.google.firebase.messaging.FirebaseMessaging.getInstance().token
            tokenTask
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val token = task.result
                        if (!token.isNullOrEmpty()) {
                            db.collection("users").document(currentUser.uid)
                                .update("fcmToken", token)
                        }
                    } else {
                        timber.log.Timber.tag("FCM").d("FCM token not available in this environment: ${task.exception?.message}")
                    }
                }
        } catch (e: Throwable) {
            timber.log.Timber.tag("FCM").d("FCM not supported: ${e.message}")
        }
    }

    // Audit Logging
    fun logAuditEvent(branchId: String, action: String, details: String) {
        val currentUser = auth.currentUser ?: return
        val actorName = _userAd.value.ifBlank { _userKullaniciAdi.value.ifBlank { "Yönetici" } }
        val data = hashMapOf(
            "branchId" to branchId,
            "actorUid" to currentUser.uid,
            "actorName" to actorName,
            "action" to action,
            "details" to details,
            "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )
        db.collection("audit_logs").add(data)
    }

    private val _auditLogs = MutableStateFlow<List<AuditLog>>(emptyList())
    val auditLogs: StateFlow<List<AuditLog>> = _auditLogs
    private var auditLogsListener: ListenerRegistration? = null

    fun startAuditLogsListener(branchId: String) {
        auditLogsListener?.remove()
        auditLogsListener = db.collection("audit_logs")
            .whereEqualTo("branchId", branchId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .addSnapshotListener { snapshot, error ->
                if (error != null) { reportListenerError("auditLogs", error, { startAuditLogsListener(branchId) }); return@addSnapshotListener }
                if (snapshot == null) return@addSnapshotListener
                clearListenerError("auditLogs")
                val list = snapshot.documents.map { doc ->
                    AuditLog(
                        id = doc.id,
                        branchId = doc.getString("branchId") ?: "",
                        actorUid = doc.getString("actorUid") ?: "",
                        actorName = doc.getString("actorName") ?: "",
                        action = doc.getString("action") ?: "",
                        details = doc.getString("details") ?: "",
                        createdAt = doc.getTimestamp("createdAt")
                    )
                }
                _auditLogs.value = list
            }
    }

    fun stopAuditLogsListener() {
        auditLogsListener?.remove()
        auditLogsListener = null
        _auditLogs.value = emptyList()
    }

    // Branch operations for Admin
    fun addBranch(ad: String, slug: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (_userRole.value != "admin") {
            onError("Yalnızca yönetici yeni şube ekleyebilir.")
            return
        }
        val cleanName = ad.trim()
        val cleanSlug = slug.trim().lowercase().replace(" ", "-")
        if (cleanName.isBlank() || cleanSlug.isBlank()) {
            onError("Şube adı ve slug boş bırakılamaz.")
            return
        }

        // Check if slug or name already exists to prevent duplicates
        db.collection("branches").whereEqualTo("slug", cleanSlug).get()
            .addOnSuccessListener { slugSnapshot ->
                if (!slugSnapshot.isEmpty) {
                    onError("Bu slug ($cleanSlug) ile bir şube zaten mevcut. Lütfen farklı bir slug belirleyin.")
                    return@addOnSuccessListener
                }

                db.collection("branches").whereEqualTo("ad", cleanName).get()
                    .addOnSuccessListener { nameSnapshot ->
                        if (!nameSnapshot.isEmpty) {
                            onError("Bu isimde ($cleanName) bir şube zaten mevcut. Lütfen farklı bir isim belirleyin.")
                            return@addOnSuccessListener
                        }

                        // ŞÜPHELİ: apiKey 3 public depoda (license-server, anasite, qr-menu-suite) kullanılmıyor; private depolar doğrulanınca özellik silinecek.
                        val apiKey = generateApiKey()

                        val branchData = hashMapOf(
                            "ad" to cleanName,
                            "slug" to cleanSlug,
                            "apiKey" to apiKey,
                            "locationCheckEnabled" to true,
                            "aktif" to true,
                            "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                        )

                        db.collection("branches").add(branchData)
                            .addOnSuccessListener { docRef ->
                                logAuditEvent(docRef.id, "Şube Oluşturuldu", "Şube: $cleanName ($cleanSlug)")
                                onSuccess()
                            }
                            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Şube eklenemedi.")) }
                    }
                    .addOnFailureListener { e ->
                        onError(ErrorUtils.parseError(e, "Şube adı kontrolü yapılamadı."))
                    }
            }
            .addOnFailureListener { e ->
                onError(ErrorUtils.parseError(e, "Şube kontrolü yapılamadı."))
            }
    }

    // ===================== Faz D: işletme kodu =====================

    /** isletmeKodlari/{kod} boş mu? true=boş, false=alınmış, null=okunamadı (yalnız admin okur). */
    fun checkBusinessCodeAvailable(kod: String, onResult: (Boolean?) -> Unit) {
        if (_userRole.value != Roles.ADMIN || !com.example.utils.IsletmeKodu.gecerli(kod)) { onResult(if (_userRole.value == Roles.ADMIN) false else null); return }
        db.collection("isletmeKodlari").document(kod).get()
            .addOnSuccessListener { onResult(!it.exists()) }
            .addOnFailureListener { onResult(null) }
    }

    /** Şube adından ilk boş öneri (en çok 5 aday okunur); bulunamazsa null. */
    fun suggestBusinessCode(subeAdi: String, onResult: (String?) -> Unit) {
        if (_userRole.value != Roles.ADMIN) { onResult(null); return }
        viewModelScope.launch {
            val bos = com.example.utils.IsletmeKodu.adaylar(subeAdi, 5).firstOrNull { aday ->
                try { !db.collection("isletmeKodlari").document(aday).get().awaitTask().exists() } catch (_: Exception) { false }
            }
            onResult(bos)
        }
    }

    private fun kodKaydi(branchId: String) = hashMapOf<String, Any>(
        "branchId" to branchId,
        "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
    )

    /**
     * Sihirbaz adım 1: şube + isletmeKodlari/{kod} TEK batch (kural: kod yoksa oluşur, şube aynı yazımda kodu alır).
     * Kod alınmışsa batch reddedilir, hiçbir kayıt oluşmaz.
     */
    fun createBranchWithCode(ad: String, kod: String, onSuccess: (String) -> Unit, onError: (String) -> Unit) {
        if (_userRole.value != Roles.ADMIN) { onError("Yalnızca yönetici yeni işletme ekleyebilir."); return }
        val cleanName = ad.trim()
        val cleanKod = com.example.utils.IsletmeKodu.normalize(kod)
        com.example.utils.KurulumSihirbazi.subeHatasi(cleanName, cleanKod)?.let { onError(it); return }
        db.collection("branches").whereEqualTo("ad", cleanName).get()
            .addOnSuccessListener { same ->
                if (!same.isEmpty) { onError("Bu isimde ($cleanName) bir şube zaten mevcut."); return@addOnSuccessListener }
                val ref = db.collection("branches").document()
                val branchData = hashMapOf(
                    "ad" to cleanName,
                    "slug" to cleanKod,
                    "apiKey" to generateApiKey(),
                    "locationCheckEnabled" to true,
                    "aktif" to true,
                    "isletmeKodu" to cleanKod,
                    "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                )
                db.batch()
                    .set(ref, branchData)
                    .set(db.collection("isletmeKodlari").document(cleanKod), kodKaydi(ref.id))
                    .commit()
                    .addOnSuccessListener {
                        logAuditEvent(ref.id, "Şube Oluşturuldu", "Şube: $cleanName (işletme kodu: $cleanKod)")
                        onSuccess(ref.id)
                    }
                    .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Şube oluşturulamadı. Kod alınmış olabilir; başka bir kod deneyin.")) }
            }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Şube adı kontrolü yapılamadı.")) }
    }

    /** Kodsuz mevcut şubeye kod atama (bir kez; sonra değiştirilemez). Şube güncellemesi + kod kaydı tek batch. */
    fun assignBusinessCode(branchId: String, kod: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (_userRole.value != Roles.ADMIN) { onError("Bu ayarı değiştirme yetkiniz yok."); return }
        val cleanKod = com.example.utils.IsletmeKodu.normalize(kod)
        com.example.utils.IsletmeKodu.dogrula(cleanKod)?.let { onError(it.mesaj); return }
        if (!_branches.value.firstOrNull { it.id == branchId }?.isletmeKodu.isNullOrBlank()) { onError("Bu şubenin işletme kodu zaten var; değiştirilemez."); return }
        db.batch()
            .update(db.collection("branches").document(branchId), "isletmeKodu", cleanKod)
            .set(db.collection("isletmeKodlari").document(cleanKod), kodKaydi(branchId))
            .commit()
            .addOnSuccessListener {
                logAuditEvent(branchId, "İşletme Kodu Atandı", "Kod: $cleanKod")
                onSuccess()
            }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Kod atanamadı. Kod alınmış olabilir; başka bir kod deneyin.")) }
    }

    fun updateBranchLocationCheck(
        branchId: String,
        enabled: Boolean,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val role = _userRole.value
        val isAuthorized = role == "admin" || (role == "mudur" && _userBranchId.value == branchId)
        if (!isAuthorized) {
            onError("Bu ayarı değiştirme yetkiniz yok.")
            return
        }
        if (branchId.isBlank()) {
            onError("Şube ID bulunamadı.")
            return
        }

        db.collection("branches").document(branchId)
            .update("locationCheckEnabled", enabled)
            .addOnSuccessListener {
                logAuditEvent(
                    branchId,
                    "GPS Kısıtı Güncellendi",
                    if (enabled) "GPS kısıtı açıldı" else "GPS kısıtı kapatıldı"
                )
                onSuccess()
            }
            .addOnFailureListener { e ->
                onError(ErrorUtils.parseError(e, "Konum doğrulama ayarı güncellenemedi."))
            }
    }

    fun updateBranch(branchId: String, ad: String, slug: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (_userRole.value != "admin") {
            onError("Bu ayarı değiştirme yetkiniz yok.")
            return
        }
        val cleanName = ad.trim()
        val cleanSlug = slug.trim().lowercase().replace(" ", "-")
        if (cleanName.isBlank() || cleanSlug.isBlank()) {
            onError("Şube adı ve slug boş bırakılamaz.")
            return
        }

        val updateData = mapOf(
            "ad" to cleanName,
            "slug" to cleanSlug
        )

        db.collection("branches").document(branchId).update(updateData)
            .addOnSuccessListener {
                logAuditEvent(branchId, "Şube Bilgisi Güncellendi", "Ad: $cleanName, Slug: $cleanSlug")
                onSuccess()
            }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Güncelleme başarısız.")) }
    }

    fun updateBranchActiveStatus(branchId: String, aktif: Boolean, onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (_userRole.value != "admin") {
            onError("Bu ayarı değiştirme yetkiniz yok.")
            return
        }
        db.collection("branches").document(branchId).update("aktif", aktif)
            .addOnSuccessListener {
                logAuditEvent(
                    branchId,
                    "Şube Durumu Değiştirildi",
                    if (aktif) "Şube aktif edildi" else "Şube pasife alındı"
                )
                onSuccess()
            }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Şube durumu güncellenemedi.")) }
    }

    // 32 karakter alfanümerik; kriptografik rastgelelik (kotlin.random tahmin edilebilir).
    private fun generateApiKey(): String {
        val charset = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val rnd = java.security.SecureRandom()
        return (1..32).map { charset[rnd.nextInt(charset.length)] }.joinToString("")
    }

    fun renewApiKey(branchId: String, onSuccess: (String) -> Unit, onError: (String) -> Unit) {
        if (_userRole.value != "admin") {
            onError("Bu ayarı değiştirme yetkiniz yok.")
            return
        }
        if (branchId.isBlank()) {
            onError("Şube ID bulunamadı.")
            return
        }
        val newKey = generateApiKey()
        // ŞÜPHELİ: apiKey 3 public depoda (license-server, anasite, qr-menu-suite) kullanılmıyor; private depolar doğrulanınca özellik silinecek.
        db.collection("branches").document(branchId).update("apiKey", newKey)
            .addOnSuccessListener {
                logAuditEvent(branchId, "API Anahtarı Yenilendi", "API anahtarı yönetici tarafından yenilendi.")
                onSuccess(newKey)
            }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "API anahtarı yenilenemedi.")) }
    }

    fun updateBranchLocation(
        branchId: String,
        lat: Double,
        lng: Double,
        radius: Double = 150.0,
        address: String? = null,
        locationCheckEnabled: Boolean? = true,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val role = _userRole.value
        val isAuthorized = role == "admin" || (role == "mudur" && _userBranchId.value == branchId)
        if (!isAuthorized) {
            onError("Bu ayarı değiştirme yetkiniz yok.")
            return
        }
        if (branchId.isBlank()) {
            onError("Şube ID bulunamadı.")
            return
        }

        val updateData = mutableMapOf<String, Any>(
            "lat" to lat,
            "lng" to lng,
            "radius" to radius
        )
        if (locationCheckEnabled != null) {
            updateData["locationCheckEnabled"] = locationCheckEnabled
        }
        if (!address.isNullOrBlank()) {
            updateData["address"] = address
        }

        db.collection("branches").document(branchId).update(updateData)
            .addOnSuccessListener {
                logAuditEvent(
                    branchId,
                    "Şube Konumu Güncellendi",
                    "Konum: $lat, $lng, Yarıçap: $radius m" + if (!address.isNullOrBlank()) ", Adres: $address" else ""
                )
                onSuccess()
            }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Konum güncellenemedi.")) }
    }

    fun deleteBranch(branchId: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (_userRole.value != "admin") {
            onError("Bu ayarı değiştirme yetkiniz yok.")
            return
        }
        db.collection("branches").document(branchId).delete()
            .addOnSuccessListener {
                logAuditEvent(branchId, "Şube Silindi", "Şube kalıcı olarak silindi.")
                onSuccess()
            }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Silme başarısız.")) }
    }

    // ===================== KVKK: işletme verisi silme / dışa aktarma (BRANCH_DELETE_V2_ENABLED) =====================

    private suspend fun userAdminSuspend(function: String, fields: Map<String, Any?>): com.example.utils.UserAdminApi.Sonuc =
        kotlinx.coroutines.suspendCancellableCoroutine { c -> userAdminCall(function, fields) { c.resumeWith(Result.success(it)) } }

    fun branchDeletionSummary(branchId: String, onResult: (Map<String, Long>?, String?) -> Unit) {
        userAdminCall(com.example.utils.IsletmeSilme.FN_OZET, mapOf("branchId" to branchId)) { r ->
            when (r) {
                is com.example.utils.UserAdminApi.Basari -> onResult(com.example.utils.IsletmeSilme.ozetAyikla(r.result), null)
                is com.example.utils.UserAdminApi.Hata -> onResult(null, r.mesaj)
                is com.example.utils.UserAdminApi.VardiyaUyarisi -> onResult(null, r.mesaj)
            }
        }
    }

    /** deleteBranchData: bütçe dolarsa sunucu kaldığı yerden sürer; ilerleme silmeIsleri dinleyicisinden gelir. */
    fun deleteBranchData(branchId: String, onayMetni: String, onResult: (com.example.utils.UserAdminApi.Sonuc) -> Unit) =
        userAdminCall(com.example.utils.IsletmeSilme.FN_SIL, mapOf("branchId" to branchId, "onayMetni" to onayMetni), onResult)

    /** silmeIsleri/{branchId} (yalnız admin okur). */
    fun listenDeletionJob(branchId: String, onChange: (String?, Map<String, Long>, String?) -> Unit): ListenerRegistration =
        db.collection("silmeIsleri").document(branchId).addSnapshotListener { snap, err ->
            if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
            val sayilar = ((snap.get("sayilar") as? Map<*, *>) ?: emptyMap<String, Any?>()).entries
                .mapNotNull { (k, v) -> (k as? String)?.let { key -> (v as? Number)?.toLong()?.let { key to it } } }.toMap()
            onChange(snap.getString("adim"), sayilar, snap.getString("hata"))
        }

    /** exportBranchData sayfalarını (orders, tickets, shifts) tek JSON belgesinde toplar. */
    fun exportBranchJson(branchId: String, onDone: (String?, String?) -> Unit) {
        viewModelScope.launch {
            val out = linkedMapOf<String, Any?>("branchId" to branchId, "olusturma" to java.util.Date().toString())
            for (kol in com.example.utils.IsletmeSilme.DISA_KOLEKSIYONLAR) {
                val kayitlar = mutableListOf<Any?>()
                var sonraki: String? = null
                do {
                    val r = userAdminSuspend(com.example.utils.IsletmeSilme.FN_DISA, mapOf("branchId" to branchId, "koleksiyon" to kol, "sonraki" to sonraki))
                    if (r !is com.example.utils.UserAdminApi.Basari) {
                        onDone(null, (r as? com.example.utils.UserAdminApi.Hata)?.mesaj ?: com.example.utils.UserAdminApi.MSG_UNKNOWN); return@launch
                    }
                    kayitlar.addAll((r.result["kayitlar"] as? List<*>).orEmpty())
                    sonraki = r.result["sonraki"] as? String
                } while (sonraki != null)
                out[kol] = kayitlar
            }
            onDone(com.example.utils.JsonYaz.yaz(out), null)
        }
    }

    /** exportStaffData → JSON metni (paylaş menüsüyle iletilir). */
    fun exportStaffJson(uid: String, onDone: (String?, String?) -> Unit) {
        userAdminCall(com.example.utils.IsletmeSilme.FN_PERSONEL_DISA, mapOf("uid" to uid)) { r ->
            when (r) {
                is com.example.utils.UserAdminApi.Basari -> onDone(com.example.utils.JsonYaz.yaz(r.result - "success"), null)
                is com.example.utils.UserAdminApi.Hata -> onDone(null, r.mesaj)
                is com.example.utils.UserAdminApi.VardiyaUyarisi -> onDone(null, r.mesaj)
            }
        }
    }

    // Listen to users of a specific branch (for Admin Detail view)
    private var branchUsersListener: ListenerRegistration? = null
    fun listenToBranchUsers(branchId: String) {
        branchUsersListener?.remove()
        branchUsersListener = db.collection("users")
            .whereEqualTo("branchId", branchId)
            .addSnapshotListener { snapshots, error ->
                if (error != null) { reportListenerError("branchUsers", error, { listenToBranchUsers(branchId) }); return@addSnapshotListener }
                if (snapshots == null) return@addSnapshotListener
                clearListenerError("branchUsers")
                val list = snapshots.documents.map { doc ->
                    User(
                        uid = doc.id,
                        kullaniciAdi = doc.getString("kullaniciAdi") ?: "",
                        rol = doc.getString("rol") ?: "",
                        branchId = doc.getString("branchId") ?: "",
                        ad = doc.getString("ad") ?: "",
                        fcmToken = doc.getString("fcmToken") ?: "",
                        aktif = doc.getBoolean("aktif") ?: true,
                        createdAt = doc.getTimestamp("createdAt"),
                        isletmeKodu = doc.getString("isletmeKodu") ?: ""
                    )
                }
                // Filter out admin
                _branchUsers.value = list.filter { it.rol != "admin" }
            }
    }

    fun stopListeningToBranchUsers() {
        branchUsersListener?.remove()
        branchUsersListener = null
        _branchUsers.value = emptyList()
    }

    // Add user/waiter/manager via Server REST endpoint
    fun addUser(
        branchId: String,
        ad: String,
        kullaniciAdi: String,
        sifre: String,
        rol: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (ad.isBlank() || kullaniciAdi.isBlank() || sifre.isBlank()) {
            onError("Tüm alanlar zorunludur.")
            return
        }
        if (sifre.length < 6) {
            onError("Şifre en az 6 karakter olmalı")
            return
        }

        // Cloud Functions akışı (bayrak kapalıyken aşağıdaki WP akışı AYNEN çalışır).
        if (com.example.utils.FeatureFlags.USE_CLOUD_USER_CREATE) {
            addUserViaCloud(branchId, ad, kullaniciAdi, sifre, rol, onSuccess, onError)
            return
        }

        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser == null) {
            onError("Oturum bulunamadı")
            return
        }

        currentUser.getIdToken(false)
            .addOnSuccessListener { result ->
                val idToken = result.token
                if (idToken.isNullOrEmpty()) {
                    onError("Oturum bulunamadı")
                    return@addOnSuccessListener
                }

                val formattedUsername = kullaniciAdi.trim().lowercase()
                val finalBranchId = if (_userRole.value == "mudur") {
                    _userBranchId.value
                } else {
                    branchId
                }

                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        // Faz D: kod şube belgesinden taze okunur (önbellekteki liste eksik olabilir).
                        val isletmeKodu = try {
                            db.collection("branches").document(finalBranchId).get().awaitTask().getString("isletmeKodu")
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main) { onError(ErrorUtils.parseError(e, "Şube bilgisi okunamadı, tekrar deneyin.")) }
                            return@launch
                        }
                        val istek = try {
                            com.example.utils.WpKullaniciSozlesmesi.istek(formattedUsername, sifre, rol, ad, finalBranchId, isletmeKodu)
                        } catch (_: IllegalArgumentException) {
                            withContext(Dispatchers.Main) { onError("Kullanıcı adı ya da şubenin işletme kodu geçersiz.") }
                            return@launch
                        }
                        val jsonBody = JSONObject().apply {
                            put("idToken", idToken)
                            istek.forEach { (k, v) -> put(k, v) }
                        }.toString()

                        val url = URL(com.example.utils.AdminSite.endpoint(_adminSiteUrl.value, "create-user"))

                        // 502/503 (JSON olmayan gövde) ve YALNIZCA bağlantı kurma aşaması hatalarında
                        // en fazla MAX_RETRIES kez (1 sn, 2 sn) tekrar dene. Yazma/okuma hatasında deneme yok.
                        val outcome = com.example.utils.retrying(
                            maxRetries = com.example.utils.AdminSite.MAX_RETRIES,
                            delayMs = { com.example.utils.AdminSite.retryDelayMs(it) },
                            sleep = { Thread.sleep(it) }
                        ) {
                            val conn = try {
                                (url.openConnection() as HttpURLConnection).apply {
                                    requestMethod = "POST"
                                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                                    setRequestProperty("Accept", "application/json")
                                    doOutput = true
                                    doInput = true
                                    connectTimeout = 15000
                                    readTimeout = 15000
                                    connect() // bağlantı aşaması
                                }
                            } catch (e: java.io.IOException) {
                                return@retrying if (com.example.utils.AdminSite.isConnectPhaseRetryable(e)) {
                                    com.example.utils.Attempt.Transient(CreateUserOutcome.ConnectFailure(e))
                                } else {
                                    com.example.utils.Attempt.Final(CreateUserOutcome.Failure(e))
                                }
                            }
                            try {
                                // yazma + okuma aşaması: hata olursa istek gitmiş olabilir → DENEME YOK
                                conn.outputStream.use { os -> os.write(jsonBody.toByteArray(Charsets.UTF_8)) }
                                val code = conn.responseCode
                                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                                val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
                                val r = CreateUserOutcome.Response(code, text)
                                if (com.example.utils.AdminSite.shouldRetryResponse(code, text)) {
                                    com.example.utils.Attempt.Transient(r)
                                } else {
                                    com.example.utils.Attempt.Final(r)
                                }
                            } catch (e: java.io.IOException) {
                                com.example.utils.Attempt.Final(CreateUserOutcome.Failure(e))
                            }
                        }
                        var serverBusy = false
                        var responseCode = -1
                        var responseText = ""
                        when (outcome) {
                            is CreateUserOutcome.Failure -> throw outcome.error
                            is CreateUserOutcome.ConnectFailure -> serverBusy = true
                            is CreateUserOutcome.Response -> {
                                responseCode = outcome.code
                                responseText = outcome.body
                                serverBusy = com.example.utils.AdminSite.shouldRetryResponse(responseCode, responseText)
                            }
                        }

                        val jsonResponse = try { JSONObject(responseText) } catch (_: Exception) { null }
                        val success = jsonResponse?.optBoolean("success", false) ?: false
                        val karar = com.example.utils.WpKullaniciSozlesmesi.degerlendir(
                            istek, success, com.example.utils.MiniJson.parse(responseText) as? Map<*, *>
                        )

                        withContext(Dispatchers.Main) {
                            if (karar is com.example.utils.WpKullaniciSozlesmesi.Basarili) {
                                warnIfBranchHasNoCode(finalBranchId, isletmeKodu, formattedUsername)
                                onSuccess()
                            } else if (success && karar is com.example.utils.WpKullaniciSozlesmesi.Guncelle) {
                                Toast.makeText(context, karar.mesaj, Toast.LENGTH_LONG).show()
                                onError(karar.mesaj)
                            } else if (com.example.utils.AdminSite.isNoRoute(responseCode, responseText)) {
                                Toast.makeText(context, com.example.utils.AdminSite.UNREACHABLE_MESSAGE, Toast.LENGTH_LONG).show()
                                onError(com.example.utils.AdminSite.UNREACHABLE_MESSAGE)
                            } else if (serverBusy) {
                                Toast.makeText(context, com.example.utils.AdminSite.SERVER_BUSY_MESSAGE, Toast.LENGTH_LONG).show()
                                onError(com.example.utils.AdminSite.SERVER_BUSY_MESSAGE)
                            } else if (karar is com.example.utils.WpKullaniciSozlesmesi.Guncelle) {
                                Toast.makeText(context, karar.mesaj, Toast.LENGTH_LONG).show()
                                onError(karar.mesaj)
                            } else {
                                // Sunucu metni yalnızca Türkçe ise gösterilir; İngilizce/HTML/teknik metin kullanıcıya sızmaz.
                                val raw = jsonResponse?.optString("msg")?.takeIf { it.isNotBlank() }
                                    ?: jsonResponse?.optString("message")?.takeIf { it.isNotBlank() }
                                    ?: jsonResponse?.optString("error")?.takeIf { it.isNotBlank() }
                                val serverMsg = ErrorUtils.parseError(
                                    raw?.let { RuntimeException(it) },
                                    "Kullanıcı oluşturulamadı. Bilgileri kontrol edip tekrar deneyin."
                                )

                                Toast.makeText(context, serverMsg, Toast.LENGTH_LONG).show()
                                onError(serverMsg)
                            }
                        }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            val errMsg = ErrorUtils.parseError(e, "Bağlantı hatası, tekrar deneyin")
                            Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                            onError(errMsg)
                        }
                    }
                }
            }
            .addOnFailureListener { err ->
                val errMsg = ErrorUtils.parseError(err, "Oturum bulunamadı, çıkış yapıp tekrar giriş yapın")
                Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                onError(errMsg)
            }
    }

    /** ID token alır, [block]'u IO'da çalıştırır, sonucu ana iş parçacığında bildirir. */
    private fun runCloudCall(
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
        block: (CloudStaffClient, String) -> com.example.utils.CloudUserCreate.Result
    ) {
        val currentUser = FirebaseAuth.getInstance().currentUser
        if (currentUser == null) {
            onError(com.example.utils.CloudUserCreate.MSG_UNAUTHENTICATED)
            return
        }
        val projectId = com.google.firebase.FirebaseApp.getInstance().options.projectId.orEmpty()
        currentUser.getIdToken(false)
            .addOnSuccessListener { tokenResult ->
                val idToken = tokenResult.token
                if (idToken.isNullOrEmpty()) {
                    onError(com.example.utils.CloudUserCreate.MSG_UNAUTHENTICATED)
                    return@addOnSuccessListener
                }
                viewModelScope.launch(Dispatchers.IO) {
                    val result = try {
                        block(CloudStaffClient(UrlConnectionTransport, projectId), idToken)
                    } catch (e: Exception) {
                        com.example.utils.CloudUserCreate.Result.Error(com.example.utils.CloudUserCreate.MSG_UNKNOWN)
                    }
                    withContext(Dispatchers.Main) {
                        when (result) {
                            is com.example.utils.CloudUserCreate.Result.Success -> onSuccess()
                            is com.example.utils.CloudUserCreate.Result.Error -> {
                                Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                                onError(result.message)
                            }
                        }
                    }
                }
            }
            .addOnFailureListener {
                onError(com.example.utils.CloudUserCreate.MSG_UNAUTHENTICATED)
            }
    }

    /**
     * Faz D: admin dışı (müdür) kodsuz şubeye kullanıcı eklediğinde engelleme yok (eski biçim), admin'e denetim
     * kaydıyla uyarı düşülür. Admin ayrıca şube ekranında "işletme kodu verin" uyarısını görür.
     */
    private fun warnIfBranchHasNoCode(branchId: String, isletmeKodu: String?, kullaniciAdi: String) {
        if (!com.example.utils.FeatureFlags.ISLETME_KODU_ENABLED) return
        if (_userRole.value == Roles.ADMIN || !isletmeKodu.isNullOrBlank() || branchId.isBlank()) return
        logAuditEvent(branchId, "İşletme Kodu Eksik", "Kodsuz şubeye kullanıcı eklendi ($kullaniciAdi). Yönetici bu şubeye işletme kodu vermeli.")
    }

    /** createStaffUser (callable). HTTP/yeniden deneme mantığı [CloudStaffClient]'tadır. */
    private fun addUserViaCloud(
        branchId: String,
        ad: String,
        kullaniciAdi: String,
        sifre: String,
        rol: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val finalBranchId = if (_userRole.value == Roles.MUDUR) _userBranchId.value else branchId
        val onCreated = {
            warnIfBranchHasNoCode(finalBranchId, _currentBranch.value?.takeIf { it.id == finalBranchId }?.isletmeKodu, kullaniciAdi.trim().lowercase())
            onSuccess()
        }
        runCloudCall(onCreated, onError) { client, idToken ->
            client.createUser(idToken, kullaniciAdi, sifre, rol, ad, finalBranchId)
        }
    }

    /** updateStaffPassword (callable). passwordUpdatedAt ve audit kaydını SUNUCU yazar. */
    private fun updatePasswordViaCloud(
        user: User,
        newPassword: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        runCloudCall(onSuccess, onError) { client, idToken ->
            client.updatePassword(idToken, user.uid, newPassword)
        }
    }

    // ===================== F2: Sipariş (FeatureFlags.ORDERS_ENABLED) =====================

    /** Menü ekranı/Yeni Sipariş durumu. Menü dinleyicisiz, şube başına BİR KEZ okunur (okuma maliyeti). */
    data class MenuUiState(
        val branchId: String = "",
        val loading: Boolean = false,
        val items: List<MenuItem> = emptyList(),
        val error: String? = null
    )

    private val menuCache = mutableMapOf<String, List<MenuItem>>()
    private val _menuState = MutableStateFlow(MenuUiState())
    val menuState: StateFlow<MenuUiState> = _menuState

    private val _myTickets = MutableStateFlow<List<Ticket>>(emptyList())
    val myTickets: StateFlow<List<Ticket>> = _myTickets
    private var myTicketsListener: ListenerRegistration? = null

    /** Sunucuya gidiyor olabilecek siparişin kimliği (yeniden denemede aynı kalır). */
    private val pendingOrder = com.example.utils.PendingOrder()

    private fun menuItemFrom(doc: com.google.firebase.firestore.DocumentSnapshot) = MenuItem(
        id = doc.id,
        ad = doc.getString("ad") ?: "",
        fiyatKurus = doc.getLong("fiyatKurus") ?: 0L,
        istasyon = doc.getString("istasyon") ?: "",
        kategori = doc.getString("kategori") ?: "",
        aktif = doc.getBoolean("aktif") ?: true,
        tukendi = doc.getBoolean("tukendi") ?: false,
        sira = doc.getLong("sira") ?: 0L,
        wpTukendi = doc.getBoolean("wpTukendi") ?: false,
        porsiyonlar = com.example.utils.MenuOptions.parse(doc.get("porsiyonlar")),
        ekstralar = com.example.utils.MenuOptions.parse(doc.get("ekstralar")),
        ekstraMaks = (doc.getLong("ekstraMaks") ?: 0L).toInt()
    )

    /** Aktif menü (kategori, sıra, ad). [force] = kullanıcı "Yenile" dedi. */
    fun loadMenu(branchId: String, force: Boolean = false) {
        if (branchId.isBlank()) return
        val cached = menuCache[branchId]
        if (cached != null && !force) {
            _menuState.value = MenuUiState(branchId = branchId, items = cached)
            return
        }
        _menuState.value = MenuUiState(branchId = branchId, loading = true, items = cached ?: emptyList())
        db.collection("branches").document(branchId).collection("menu")
            .whereEqualTo("aktif", true)
            .get()
            .addOnSuccessListener { snap ->
                val list = snap.documents.map(::menuItemFrom)
                    .sortedWith(compareBy<MenuItem>({ it.kategori }, { it.sira }, { it.ad }))
                menuCache[branchId] = list
                if (_menuState.value.branchId == branchId) _menuState.value = MenuUiState(branchId = branchId, items = list)
            }
            .addOnFailureListener { e ->
                if (_menuState.value.branchId == branchId) {
                    _menuState.value = _menuState.value.copy(loading = false, error = ErrorUtils.parseError(e, "Menü yüklenemedi."))
                }
            }
    }

    /** F5d: masa belgesi → model. `masaNo` eski belgelerde sayı olabilir (safeString), `aktif` yoksa true. */
    private fun tableFrom(doc: com.google.firebase.firestore.DocumentSnapshot) = Table(
        id = doc.id,
        branchId = doc.getString("branchId") ?: "",
        masaNo = doc.safeString("masaNo") ?: "",
        ad = doc.getString("ad") ?: "",
        aktif = doc.getBoolean("aktif") != false,
        kaynak = doc.getString("kaynak") ?: "",
        createdAt = doc.getTimestamp("createdAt")
    )

    /** Garson/admin için masalar tek seferlik (müdürde zaten dinleyici var). */
    fun loadTablesOnce(branchId: String) {
        if (branchId.isBlank() || _userRole.value == Roles.MUDUR) return
        db.collection("tables").whereEqualTo("branchId", branchId).get()
            .addOnSuccessListener { snap ->
                _tables.value = snap.documents.map { tableFrom(it) }
            }
            .addOnFailureListener { e ->
                Toast.makeText(context, ErrorUtils.parseError(e, "Masalar yüklenemedi."), Toast.LENGTH_LONG).show()
            }
    }

    /** Siparişlerim: yalnızca kendi fişlerim, son 50 (indeks: branchId, olusturanUid, createdAt desc). */
    fun startMyTicketsListener() {
        val uid = auth.currentUser?.uid ?: return
        val branchId = _userBranchId.value
        if (branchId.isBlank() || myTicketsListener != null) return
        myTicketsListener = db.collection("tickets")
            .whereEqualTo("branchId", branchId)
            .whereEqualTo("olusturanUid", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .addSnapshotListener { snap, error ->
                if (error != null) { reportListenerError("myTickets", error, { stopMyTicketsListener(); startMyTicketsListener() }); return@addSnapshotListener }
                if (snap == null) return@addSnapshotListener
                clearListenerError("myTickets")
                val list = snap.documents.map(::ticketFrom)
                _myTickets.value = list
                // Kaçan/yeni hazır fişler: taban kalıcı lastSeenHazirAt (arka plandayken hazır olanlar dönüşte TEK uyarı).
                val uidNow = auth.currentUser?.uid ?: return@addSnapshotListener
                val detector = readyDetector ?: com.example.utils.ReadyTicketDetector(lastSeenStore, branchId, uidNow).also { readyDetector = it }
                val ready = detector.onSnapshot(list.map {
                    com.example.utils.SeenReady(it.masaAd, it.istasyon, it.durum, it.hazirAt?.toDate()?.time)
                })
                if (ready.isNotEmpty()) _readyAlerts.trySend(com.example.utils.ReadyTicketDetector.message(ready))
            }
    }

    private val lastSeenStore by lazy { com.example.utils.PrefsLastSeenStore(context) }
    private var readyDetector: com.example.utils.ReadyTicketDetector? = null

    /** Garson: fiş(ler) hazır oldu → UI tek ses + snackbar (metin hazır). */
    private val _readyAlerts = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.BUFFERED)
    val readyAlerts: kotlinx.coroutines.flow.Flow<String> = _readyAlerts.receiveAsFlow()

    private fun ticketFrom(doc: com.google.firebase.firestore.DocumentSnapshot): Ticket {
        @Suppress("UNCHECKED_CAST")
        val raw = doc.get("kalemler") as? List<Map<String, Any?>> ?: emptyList()
        return Ticket(
            id = doc.id,
            orderId = doc.getString("orderId") ?: "",
            branchId = doc.getString("branchId") ?: "",
            tableId = doc.getString("tableId") ?: "",
            masaAd = doc.getString("masaAd") ?: "",
            istasyon = doc.getString("istasyon") ?: "",
            kalemler = raw.map { m ->
                TicketItem(
                    itemId = m["itemId"] as? String ?: "",
                    ad = m["ad"] as? String ?: "",
                    adet = (m["adet"] as? Number)?.toLong() ?: 1L,
                    fiyatKurus = (m["fiyatKurus"] as? Number)?.toLong() ?: 0L,
                    not = m["not"] as? String ?: "",
                    porsiyonAd = m["porsiyonAd"] as? String ?: "",
                    ekstraAdlar = (m["ekstraAdlar"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                    uyari = m["uyari"] as? String ?: ""
                )
            },
            durum = doc.getString("durum") ?: "",
            createdAt = doc.getTimestamp("createdAt"),
            olusturanUid = doc.getString("olusturanUid") ?: "",
            olusturanAd = doc.getString("olusturanAd") ?: "",
            // Bekleyen yerel yazmada sunucu zamanı henüz null: tahmini değerle göster.
            hazirAt = doc.getTimestamp("hazirAt", com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
            hazirEdenUid = doc.getString("hazirEdenUid") ?: "",
            kaynak = doc.getString("kaynak") ?: "",
            musteriNotu = doc.getString("musteriNotu") ?: "",
            hasPendingWrites = doc.metadata.hasPendingWrites()
        )
    }

    // ===================== F3: İstasyon ekranı =====================

    data class StationBoardState(
        val istasyon: String,
        val active: List<Ticket> = emptyList(),
        val ready: List<Ticket> = emptyList(),
        val loaded: Boolean = false
    )

    private val _stationBoards = MutableStateFlow<Map<String, StationBoardState>>(emptyMap())
    val stationBoards: StateFlow<Map<String, StationBoardState>> = _stationBoards
    private val stationActive = mutableMapOf<String, ListenerRegistration>()
    private val stationReady = mutableMapOf<String, ListenerRegistration>()
    private val stationDetectors = mutableMapOf<String, com.example.utils.NewTicketDetector>()

    /** Yeni fiş(ler): (istasyon, N) → UI tek ses + "N yeni fiş". */
    private val _stationAlerts = kotlinx.coroutines.channels.Channel<Pair<String, Int>>(kotlinx.coroutines.channels.Channel.BUFFERED)
    val stationAlerts: kotlinx.coroutines.flow.Flow<Pair<String, Int>> = _stationAlerts.receiveAsFlow()

    /**
     * İstasyon dinleyicileri (iki sorgu). Şube ve istasyon AÇIKÇA verilir: istasyon rolü, müdür, admin ve F4 panosu
     * aynı yolu kullanır. İdempotent; [closeStation] ile kapatılır (ekran ön planda değilken okuma yok).
     */
    fun openStation(branchId: String, istasyon: String) {
        if (branchId.isBlank() || istasyon.isBlank()) return
        val k = stationKey(branchId, istasyon)
        if (stationActive.containsKey(k)) return
        _stationBoards.value = _stationBoards.value + (istasyon to StationBoardState(istasyon))
        val detector = stationDetectors.getOrPut(k) { com.example.utils.NewTicketDetector(lastSeenStore, branchId, istasyon) }
        stationActive[k] = db.collection("tickets")
            .whereEqualTo("branchId", branchId)
            .whereEqualTo("istasyon", istasyon)
            .whereIn("durum", listOf(com.example.utils.TicketStatus.YENI, com.example.utils.TicketStatus.HAZIRLANIYOR))
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limit(60)
            .addSnapshotListener { snap, error ->
                if (error != null) { reportListenerError("station_$istasyon", error, { closeStation(branchId, istasyon); openStation(branchId, istasyon) }); return@addSnapshotListener }
                if (snap == null) return@addSnapshotListener
                clearListenerError("station_$istasyon")
                val list = snap.documents.map(::ticketFrom)
                updateBoard(istasyon) { it.copy(active = list, loaded = true) }
                val n = detector.onSnapshot(list.map { com.example.utils.SeenTicket(it.durum, it.createdAt?.toDate()?.time) })
                if (n > 0) _stationAlerts.trySend(istasyon to n)
            }
        restartReady(branchId, istasyon)
    }

    /** "Hazır" sorgusu yeni 30 dk sınırıyla yeniden kurulur (açılışta, her 15 dk'da, ön plana dönüşte). */
    fun restartReady(branchId: String, istasyon: String) {
        val k = stationKey(branchId, istasyon)
        if (!stationActive.containsKey(k)) return // ekran kapalı/arka planda: dinleyici açılmaz
        stationReady.remove(k)?.remove()
        val cutoff = com.google.firebase.Timestamp(java.util.Date(com.example.utils.HazirWindow.cutoffMs(System.currentTimeMillis())))
        stationReady[k] = db.collection("tickets")
            .whereEqualTo("branchId", branchId)
            .whereEqualTo("istasyon", istasyon)
            .whereEqualTo("durum", com.example.utils.TicketStatus.HAZIR)
            .whereGreaterThanOrEqualTo("hazirAt", cutoff)
            .orderBy("hazirAt", Query.Direction.DESCENDING)
            .limit(30)
            .addSnapshotListener { snap, error ->
                if (error != null) { reportListenerError("stationReady_$istasyon", error, { restartReady(branchId, istasyon) }); return@addSnapshotListener }
                if (snap == null) return@addSnapshotListener
                clearListenerError("stationReady_$istasyon")
                val list = snap.documents.map(::ticketFrom)
                updateBoard(istasyon) { it.copy(ready = list) }
            }
    }

    fun closeStation(branchId: String, istasyon: String) {
        val k = stationKey(branchId, istasyon)
        stationActive.remove(k)?.remove()
        stationReady.remove(k)?.remove()
        stationDetectors.remove(k)
    }

    private fun stationKey(branchId: String, istasyon: String) = "${branchId}_$istasyon"

    private fun updateBoard(istasyon: String, f: (StationBoardState) -> StationBoardState) {
        val cur = _stationBoards.value[istasyon] ?: StationBoardState(istasyon)
        _stationBoards.value = _stationBoards.value + (istasyon to f(cur))
    }

    private fun closeAllStations() {
        stationActive.values.forEach { it.remove() }; stationActive.clear()
        stationReady.values.forEach { it.remove() }; stationReady.clear()
        stationDetectors.clear()
        _stationBoards.value = emptyMap()
    }

    /** Fiş eylemi (istemci geçişi; çevrimdışıysa önbelleğe yazılır). Reddedilirse [onFail] yarış mesajıyla çağrılır. */
    fun stationAction(ticketId: String, action: com.example.utils.StationAction, onFail: (String) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { onFail(com.example.utils.CloudUserCreate.MSG_UNAUTHENTICATED); return }
        val ad = com.example.utils.StationActions.actorName(_userAd.value, _userKullaniciAdi.value, _userRole.value)
        val ts = com.google.firebase.firestore.FieldValue.serverTimestamp()
        val fields = when (action) {
            com.example.utils.StationAction.ONAYLA -> com.example.utils.StationActions.onaylaFields(ts, uid, ad)
            com.example.utils.StationAction.HAZIR -> com.example.utils.StationActions.hazirFields(ts, uid, ad)
        }
        db.collection("tickets").document(ticketId).update(fields)
            .addOnFailureListener { e -> onFail(stationFailMessage(e)) }
    }

    // ===================== F4: şube geneli fişler (komi, masa görünümü, müdür panosu) =====================

    data class BranchBoardState(
        val tickets: List<Ticket> = emptyList(),
        val loaded: Boolean = false,
        /** Sorgu limitine ulaşıldı: eski fişler listede olmayabilir. */
        val truncated: Boolean = false,
        val pendingQr: List<com.example.utils.PendingQrOrder> = emptyList(),
        val pendingQrLoaded: Boolean = false,
        /** F7: şubenin açık siparişleri (masa görünümünde hesap, panoda unutulmuş masa). */
        val openOrders: List<com.example.utils.OpenOrder> = emptyList(),
        val openOrdersLoaded: Boolean = false,
        val openOrdersTruncated: Boolean = false
    )

    private val _branchBoard = MutableStateFlow(BranchBoardState())
    val branchBoard: StateFlow<BranchBoardState> = _branchBoard
    private var branchTicketsListener: ListenerRegistration? = null
    private var branchTicketsKey: String? = null
    private var pendingQrListener: ListenerRegistration? = null
    private var openOrdersListener: ListenerRegistration? = null
    private var komiDetector: com.example.utils.ReadyTicketDetector? = null

    /** Komi: yeni hazır fiş(ler) → UI tek ses + "N fiş hazır". */
    private val _komiAlerts = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.BUFFERED)
    val komiAlerts: kotlinx.coroutines.flow.Flow<String> = _komiAlerts.receiveAsFlow()

    /**
     * Şube geneli AKTİF fişler (yeni/hazirlaniyor/hazir), TEK dinleyici: createdAt >= şimdi−12 sa, en yeni önce, limit 200.
     * `olusturanUid`'e bağlı DEĞİL: WP panelinden onaylanan QR fişleri (olusturanUid = WP numarası) dahil hepsi gelir.
     * İdempotent; [closeBranchTickets] ile kapatılır (ekran ön planda değilken okuma yok). [detectReady]: komi sesi.
     */
    fun openBranchTickets(branchId: String, detectReady: Boolean = false) {
        if (branchId.isBlank()) return
        val key = "$branchId|$detectReady"
        if (branchTicketsListener != null && branchTicketsKey == key) return
        closeBranchTickets()
        branchTicketsKey = key
        val uid = auth.currentUser?.uid.orEmpty()
        if (detectReady && uid.isNotBlank()) {
            // Garsonun "kendi fişlerim" tabanıyla çakışmasın diye ayrı anahtar.
            komiDetector = com.example.utils.ReadyTicketDetector(lastSeenStore, branchId, "komi_$uid")
        }
        val cutoff = com.google.firebase.Timestamp(java.util.Date(com.example.utils.BranchWindow.cutoffMs(System.currentTimeMillis())))
        branchTicketsListener = db.collection("tickets")
            .whereEqualTo("branchId", branchId)
            .whereIn("durum", listOf(
                com.example.utils.TicketStatus.YENI, com.example.utils.TicketStatus.HAZIRLANIYOR, com.example.utils.TicketStatus.HAZIR
            ))
            .whereGreaterThanOrEqualTo("createdAt", cutoff)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(com.example.utils.BranchWindow.TICKET_LIMIT.toLong())
            .addSnapshotListener { snap, error ->
                if (error != null) { reportListenerError("branchTickets", error, { closeBranchTickets(); openBranchTickets(branchId, detectReady) }); return@addSnapshotListener }
                if (snap == null) return@addSnapshotListener
                clearListenerError("branchTickets")
                val list = snap.documents.map(::ticketFrom)
                _branchBoard.value = _branchBoard.value.copy(
                    tickets = list, loaded = true, truncated = list.size >= com.example.utils.BranchWindow.TICKET_LIMIT
                )
                val det = komiDetector
                if (det != null) {
                    val ready = det.onSnapshot(list.map {
                        com.example.utils.SeenReady(it.masaAd, it.istasyon, it.durum, it.hazirAt?.toDate()?.time)
                    })
                    if (ready.isNotEmpty()) _komiAlerts.trySend(com.example.utils.ReadyTicketDetector.message(ready))
                }
            }
    }

    /** Pencere sınırını yenilemek için (15 dk'da bir, ön plana dönüşte) dinleyiciyi aynı ayarla yeniden kurar. */
    fun restartBranchTickets(branchId: String) {
        val key = branchTicketsKey ?: return
        if (branchTicketsListener == null) return
        val detect = key.substringAfter('|') == "true"
        closeBranchTickets()
        openBranchTickets(branchId, detect)
    }

    fun closeBranchTickets() {
        branchTicketsListener?.remove(); branchTicketsListener = null
        branchTicketsKey = null
        komiDetector = null
    }

    /** Müdür panosu: onay bekleyen QR siparişleri (createdAt >= şimdi−12 sa, limit 50; indeks branchId, durum, createdAt). */
    fun openPendingQr(branchId: String) {
        if (branchId.isBlank() || pendingQrListener != null) return
        val cutoff = com.google.firebase.Timestamp(java.util.Date(com.example.utils.BranchWindow.cutoffMs(System.currentTimeMillis())))
        pendingQrListener = db.collection("orders")
            .whereEqualTo("branchId", branchId)
            .whereEqualTo("durum", "onay_bekliyor")
            .whereGreaterThanOrEqualTo("createdAt", cutoff)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(com.example.utils.BranchWindow.PENDING_QR_LIMIT.toLong())
            .addSnapshotListener { snap, error ->
                if (error != null) { reportListenerError("pendingQr", error, { closePendingQr(); openPendingQr(branchId) }); return@addSnapshotListener }
                if (snap == null) return@addSnapshotListener
                clearListenerError("pendingQr")
                val list = snap.documents.map { d ->
                    @Suppress("UNCHECKED_CAST")
                    val kalemler = d.get("kalemler") as? List<Map<String, Any?>> ?: emptyList()
                    com.example.utils.PendingQrOrder(
                        id = d.id,
                        masaAd = d.getString("masaAd") ?: "",
                        createdAtMs = d.getTimestamp("createdAt")?.toDate()?.time,
                        kalemSayisi = kalemler.size,
                        uyariliSayisi = kalemler.count { !(it["uyari"] as? String).isNullOrBlank() },
                        musteriNotu = d.getString("musteriNotu") ?: ""
                    )
                }
                _branchBoard.value = _branchBoard.value.copy(pendingQr = list, pendingQrLoaded = true)
            }
    }

    fun closePendingQr() {
        pendingQrListener?.remove(); pendingQrListener = null
        _branchBoard.value = _branchBoard.value.copy(pendingQr = emptyList(), pendingQrLoaded = false)
    }

    /**
     * F7: açık siparişler (orders: branchId, durum == "acik", createdAt desc, limit 200; indeks branchId, durum, createdAt).
     * Pencere YOK (24 sa+ açık kalanlar da görünmeli). Garson/müdür/admin okur (komi orders okuyamaz).
     */
    fun openOpenOrders(branchId: String) {
        if (branchId.isBlank() || openOrdersListener != null) return
        openOrdersListener = db.collection("orders")
            .whereEqualTo("branchId", branchId)
            .whereEqualTo("durum", "acik")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(com.example.utils.BranchWindow.OPEN_ORDER_LIMIT.toLong())
            .addSnapshotListener { snap, error ->
                if (error != null) { reportListenerError("openOrders", error, { closeOpenOrders(); openOpenOrders(branchId) }); return@addSnapshotListener }
                if (snap == null) return@addSnapshotListener
                clearListenerError("openOrders")
                val list = snap.documents.map { d ->
                    com.example.utils.OpenOrder(
                        id = d.id,
                        tableId = d.getString("tableId") ?: "",
                        masaAd = d.getString("masaAd") ?: "",
                        createdAtMs = d.getTimestamp("createdAt")?.toDate()?.time,
                        acikKaldi = d.getBoolean("acikKaldi") == true
                    )
                }
                _branchBoard.value = _branchBoard.value.copy(
                    openOrders = list, openOrdersLoaded = true,
                    openOrdersTruncated = list.size >= com.example.utils.BranchWindow.OPEN_ORDER_LIMIT
                )
            }
    }

    fun closeOpenOrders() {
        openOrdersListener?.remove(); openOrdersListener = null
        _branchBoard.value = _branchBoard.value.copy(openOrders = emptyList(), openOrdersLoaded = false, openOrdersTruncated = false)
    }

    /** B2: eşleştirme kodu (callable, yalnız admin). Kod YALNIZ çağırana döner; ViewModel'de saklanmaz. Sonuç Main'de. */
    fun createPairingCode(branchId: String, onResult: (com.example.utils.SitePairing.CodeResult) -> Unit) {
        if (_userRole.value != "admin") { onResult(com.example.utils.SitePairing.CodeResult.Error(com.example.utils.CloudUserCreate.MSG_FORBIDDEN)); return }
        withIdToken({ err -> onResult(com.example.utils.SitePairing.CodeResult.Error(err ?: com.example.utils.SitePairing.MSG_CODE_UNKNOWN)) }) { client, idToken ->
            val r = client.createPairingCode(idToken, branchId)
            withContext(Dispatchers.Main) { onResult(r) }
        }
    }

    /** B2: site anahtarını yenile (callable, yalnız admin). hemen=false → 24 sa geçiş. Sonuç Main'de. */
    fun rotateSiteKey(branchId: String, hemen: Boolean, onResult: (com.example.utils.SitePairing.RotateResult) -> Unit) {
        if (_userRole.value != "admin") { onResult(com.example.utils.SitePairing.RotateResult.Error(com.example.utils.CloudUserCreate.MSG_FORBIDDEN)); return }
        withIdToken({ err -> onResult(com.example.utils.SitePairing.RotateResult.Error(err ?: com.example.utils.SitePairing.MSG_ROTATE_UNKNOWN)) }) { client, idToken ->
            val r = client.rotateSiteKey(idToken, branchId, hemen)
            withContext(Dispatchers.Main) {
                if (r is com.example.utils.SitePairing.RotateResult.Success) {
                    logAuditEvent(branchId, "Site Anahtarı Yenilendi", if (hemen) "Hemen koparıldı" else "24 saat geçişli")
                }
                onResult(r)
            }
        }
    }

    /** B2: sipariş akışı (yalnız admin; kural yalnız "wp" | "uygulama" kabul eder). */
    fun setSiparisAkisi(branchId: String, akis: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (_userRole.value != "admin") { onError("Bu ayarı değiştirme yetkiniz yok."); return }
        if (akis != com.example.utils.SitePairing.AKIS_WP && akis != com.example.utils.SitePairing.AKIS_UYGULAMA) {
            onError(com.example.utils.SitePairing.MSG_AKIS_FAILED); return
        }
        db.collection("branches").document(branchId).update("siparisAkisi", akis)
            .addOnSuccessListener {
                logAuditEvent(branchId, "Sipariş Akışı Değiştirildi", com.example.utils.SitePairing.akisLabel(akis))
                onSuccess()
            }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, com.example.utils.SitePairing.MSG_AKIS_FAILED)) }
    }

    /** F7: tableBill (callable). Sonuç Main'de. */
    fun fetchTableBill(branchId: String, tableId: String, onResult: (com.example.utils.BillApi.BillResult) -> Unit) {
        withIdToken({ err -> onResult(com.example.utils.BillApi.BillResult.Error(err ?: com.example.utils.BillApi.MSG_BILL_UNKNOWN)) }) { client, idToken ->
            val r = client.tableBill(idToken, branchId, tableId)
            withContext(Dispatchers.Main) { onResult(r) }
        }
    }

    /** F7: closeTable (callable). Tek ödeme (tutar = toplam); veri biçimi dizi. */
    fun closeTable(
        branchId: String, tableId: String, closeId: String, hesapOzeti: String, yontem: String, toplamKurus: Long, force: Boolean,
        onResult: (com.example.utils.BillApi.CloseResult) -> Unit,
    ) {
        withIdToken({ err -> onResult(com.example.utils.BillApi.CloseResult.Error(err ?: com.example.utils.BillApi.MSG_CLOSE_UNKNOWN)) }) { client, idToken ->
            val r = client.closeTable(idToken, branchId, tableId, closeId, hesapOzeti,
                com.example.utils.BillApi.singlePayment(yontem, toplamKurus), force)
            withContext(Dispatchers.Main) { onResult(r) }
        }
    }

    /** hazir → teslim (komi/garson/müdür/admin). Reddedilirse yarış mesajı. */
    fun deliverTicket(ticketId: String, onFail: (String) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { onFail(com.example.utils.CloudUserCreate.MSG_UNAUTHENTICATED); return }
        val ad = com.example.utils.StationActions.actorName(_userAd.value, _userKullaniciAdi.value, _userRole.value)
        db.collection("tickets").document(ticketId)
            .update(com.example.utils.StationActions.teslimFields(com.google.firebase.firestore.FieldValue.serverTimestamp(), uid, ad))
            .addOnFailureListener { e -> onFail(stationFailMessage(e)) }
    }

    /** Teslimi geri al: teslim → hazir (kural: teslim eden aynı uid, 60 sn). */
    fun undoDeliver(ticketId: String, onFail: (String) -> Unit) {
        val uid = auth.currentUser?.uid ?: return
        db.collection("tickets").document(ticketId)
            .update(com.example.utils.StationActions.teslimGeriAlFields(com.google.firebase.firestore.FieldValue.serverTimestamp(), uid))
            .addOnFailureListener { e -> onFail(stationFailMessage(e)) }
    }

    /** "Geri al": hazır → hazirlaniyor (kural: aynı uid, 60 sn). */
    fun stationUndo(ticketId: String, onFail: (String) -> Unit) {
        val uid = auth.currentUser?.uid ?: return
        db.collection("tickets").document(ticketId)
            .update(com.example.utils.StationActions.geriAlFields(com.google.firebase.firestore.FieldValue.serverTimestamp(), uid))
            .addOnFailureListener { e -> onFail(stationFailMessage(e)) }
    }

    private fun stationFailMessage(e: Exception): String =
        if ((e as? com.google.firebase.firestore.FirebaseFirestoreException)?.code ==
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED
        ) com.example.utils.StationActions.MSG_RACE
        else ErrorUtils.parseError(e, "İşlem yapılamadı.")

    fun stopMyTicketsListener() {
        myTicketsListener?.remove()
        myTicketsListener = null
        readyDetector = null
    }

    /**
     * createOrder (callable). orderId yaşam döngüsü [com.example.utils.PendingOrder]'da:
     * kesin red → sepet değişince yeni kimlik; belirsiz sonuç → kimlik korunur, sepet değişirse gönderim engellenir.
     * onResult(mesaj, sorunluItemId'ler): mesaj null → başarı. Sorunlu kalem varsa menü OTOMATİK yeniden okunur.
     */
    fun submitOrder(tableId: String, cart: com.example.utils.OrderCart, onResult: (String?, List<String>) -> Unit) {
        val branchId = _userBranchId.value
        if (cart.isEmpty || tableId.isBlank()) { onResult("Masa ve en az bir ürün seçin.", emptyList()); return }
        val orderId = when (val p = pendingOrder.prepare(cart.fingerprint(tableId))) {
            is com.example.utils.PendingOrder.Prepared.Send -> p.orderId
            com.example.utils.PendingOrder.Prepared.Blocked -> {
                onResult(com.example.utils.OrderApi.MSG_CART_CHANGED_UNCERTAIN, emptyList()); return
            }
        }
        withIdToken({ msg -> onResult(msg, emptyList()) }) { client, idToken ->
            val r = client.createOrder(idToken, orderId, branchId, tableId, cart.toRequestItems())
            withContext(Dispatchers.Main) {
                pendingOrder.onResult(r)
                when (r) {
                    is com.example.utils.OrderSubmitResult.Success -> onResult(null, emptyList())
                    is com.example.utils.OrderSubmitResult.Conflict -> onResult(r.message, emptyList())
                    is com.example.utils.OrderSubmitResult.Rejected -> {
                        if (r.unavailableItemIds.isNotEmpty()) loadMenu(branchId, force = true) // tek seferlik get
                        onResult(r.message, r.unavailableItemIds)
                    }
                    is com.example.utils.OrderSubmitResult.Uncertain -> onResult(r.message, emptyList())
                }
            }
        }
    }

    fun clearPendingOrder() = pendingOrder.onCleared()

    /** Garson 'yeni' fişi iptal eder (istemci geçişi; taslak kural alan listesiyle aynı). */
    fun cancelTicket(ticketId: String, onResult: (String?) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { onResult(com.example.utils.CloudUserCreate.MSG_UNAUTHENTICATED); return }
        db.collection("tickets").document(ticketId).update(
            mapOf(
                "durum" to com.example.utils.TicketStatus.IPTAL,
                "iptalAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                "iptalEdenUid" to uid,
                "iptalEdenAd" to _userAd.value
            )
        ).addOnSuccessListener { onResult(null) }
            .addOnFailureListener { e -> onResult(ErrorUtils.parseError(e, "Fiş iptal edilemedi.")) }
    }

    /** setItemSoldOut (callable); başarıda önbellekteki ürün yerinde güncellenir (yeniden okuma yok). */
    fun setItemSoldOut(branchId: String, itemId: String, tukendi: Boolean, onResult: (String?) -> Unit) {
        withIdToken(onResult) { client, idToken ->
            val r = client.setItemSoldOut(idToken, branchId, itemId, tukendi)
            withContext(Dispatchers.Main) {
                when (r) {
                    is com.example.utils.CloudUserCreate.Result.Success -> {
                        val updated = menuCache[branchId]?.map { if (it.id == itemId) it.copy(tukendi = tukendi) else it }
                        if (updated != null) {
                            menuCache[branchId] = updated
                            if (_menuState.value.branchId == branchId) _menuState.value = _menuState.value.copy(items = updated)
                        }
                        onResult(null)
                    }
                    is com.example.utils.CloudUserCreate.Result.Error -> onResult(r.message)
                }
            }
        }
    }

    /** ID token alır, [block]'u IO'da çalıştırır. Hata (token yok vb.) → onResult(mesaj). */
    private fun withIdToken(onResult: (String?) -> Unit, block: suspend (CloudStaffClient, String) -> Unit) {
        val currentUser = auth.currentUser ?: run { onResult(com.example.utils.CloudUserCreate.MSG_UNAUTHENTICATED); return }
        val projectId = FirebaseApp.getInstance().options.projectId.orEmpty()
        currentUser.getIdToken(false)
            .addOnSuccessListener { tokenResult ->
                val idToken = tokenResult.token
                if (idToken.isNullOrEmpty()) { onResult(com.example.utils.CloudUserCreate.MSG_UNAUTHENTICATED); return@addOnSuccessListener }
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        block(CloudStaffClient(UrlConnectionTransport, projectId), idToken)
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) { onResult(com.example.utils.CloudUserCreate.networkErrorMessage()) }
                    }
                }
            }
            .addOnFailureListener { onResult(com.example.utils.CloudUserCreate.MSG_UNAUTHENTICATED) }
    }

    fun deleteUser(uid: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        db.collection("users").document(uid).delete()
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Kullanıcı silinemedi.")) }
    }

    fun updateUserActiveStatus(uid: String, aktif: Boolean, onSuccess: () -> Unit, onError: (String) -> Unit) {
        db.collection("users").document(uid).update("aktif", aktif)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Kullanıcı durumu güncellenemedi.")) }
    }

    // ===================== Admin turu: kullanıcı yönetimi =====================

    /**
     * Toplu pasife alma (bayraksız; mevcut aktif alanı). Tek batch ≤400 yazım; kurallar admin için aktif güncellemesine izin verir.
     * Çağıran onay penceresinden geçirir (BranchDetailScreen PendingConfirm).
     */
    fun bulkDeactivate(users: List<User>, onSuccess: (Int) -> Unit, onError: (String) -> Unit) {
        val hedef = users.filter { it.aktif && it.rol != Roles.ADMIN && it.uid != auth.currentUser?.uid }
        if (hedef.isEmpty()) { onSuccess(0); return }
        val (callable, parcalar) = com.example.utils.KullaniciYonlendirme.topluParcalar(
            com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED, hedef.map { it.uid })
        if (callable) {
            // Sunucu: her uid için yetki + kullaniciOlaylari; kısmi başarıda satır sonuçları.
            viewModelScope.launch {
                var basarili = 0
                val hatalar = mutableListOf<String>()
                for (p in parcalar) {
                    val r = kotlinx.coroutines.suspendCancellableCoroutine<com.example.utils.UserAdminApi.Sonuc> { c ->
                        userAdminCall(com.example.utils.UserAdminApi.BULK_ACTIVE, mapOf("uids" to p, "aktif" to false)) { c.resumeWith(Result.success(it)) }
                    }
                    when (r) {
                        is com.example.utils.UserAdminApi.Basari -> com.example.utils.UserAdminApi.topluSonuc(r.result).let { (n, h) -> basarili += n; hatalar += h }
                        is com.example.utils.UserAdminApi.VardiyaUyarisi -> hatalar += r.mesaj
                        is com.example.utils.UserAdminApi.Hata -> hatalar += r.mesaj
                    }
                }
                if (hatalar.isEmpty()) onSuccess(basarili)
                else onError("$basarili kullanıcı pasife alındı, ${hatalar.size} işlem başarısız: ${hatalar.distinct().first()}")
            }
            return
        }
        viewModelScope.launch {
            try {
                parcalar.forEach { parca ->
                    val batch = db.batch()
                    parca.forEach { batch.update(db.collection("users").document(it), "aktif", false) }
                    batch.commit().awaitTask()
                }
                onSuccess(hedef.size)
            } catch (e: Exception) {
                onError(ErrorUtils.parseError(e, "Kullanıcılar pasife alınamadı."))
            }
        }
    }

    /** USER_ADMIN_V2_ENABLED: callable çağrısı; sonuç ana iş parçacığında. */
    private fun userAdminCall(function: String, fields: Map<String, Any?>, onResult: (com.example.utils.UserAdminApi.Sonuc) -> Unit) {
        withIdToken({ msg -> onResult(com.example.utils.UserAdminApi.Hata(msg ?: com.example.utils.UserAdminApi.MSG_UNKNOWN)) }) { client, idToken ->
            val r = client.userAdmin(function, idToken, fields)
            withContext(Dispatchers.Main) { onResult(r) }
        }
    }

    /** Rol değiştir. Açık vardiyada ilk çağrı VardiyaUyarisi döner; kullanıcı onaylarsa [vardiyaOnay]=true ile yeniden çağrılır. */
    fun changeStaffRole(uid: String, rol: String, vardiyaOnay: Boolean, onResult: (com.example.utils.UserAdminApi.Sonuc) -> Unit) =
        userAdminCall(com.example.utils.UserAdminApi.CHANGE_ROLE, mapOf("targetUid" to uid, "rol" to rol, "vardiyaUyarisiOnaylandi" to vardiyaOnay), onResult)

    /** Şube taşı (yalnız admin; sunucu açık vardiyada reddeder, gerekirse giriş e-postasını yeni koda çevirir). */
    fun moveStaffBranch(uid: String, branchId: String, onResult: (com.example.utils.UserAdminApi.Sonuc) -> Unit) =
        userAdminCall(com.example.utils.UserAdminApi.MOVE_BRANCH, mapOf("targetUid" to uid, "branchId" to branchId), onResult)

    /** Tam silme: Auth + users + açık vardiya kapanır; geçmiş kalır. [onayKullaniciAdi] sunucuda da doğrulanır. */
    fun deleteStaffUserFully(uid: String, onayKullaniciAdi: String, onResult: (com.example.utils.UserAdminApi.Sonuc) -> Unit) =
        userAdminCall(com.example.utils.UserAdminApi.DELETE_USER, mapOf("targetUid" to uid, "onayKullaniciAdi" to onayKullaniciAdi), onResult)

    fun revokeStaffSessions(uid: String, onResult: (com.example.utils.UserAdminApi.Sonuc) -> Unit) =
        userAdminCall(com.example.utils.UserAdminApi.REVOKE, mapOf("targetUid" to uid), onResult)


    /** Son girişleri 100'lük parçalarla okur (hata sessiz: kartta satır görünmez). */
    fun loadLastSignIns(uids: List<String>) {
        if (!com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) return
        uids.distinct().filter { it.isNotEmpty() }.chunked(100).forEach { parca ->
            userAdminCall(com.example.utils.UserAdminApi.LAST_SIGN_IN, mapOf("uids" to parca)) { r ->
                if (r is com.example.utils.UserAdminApi.Basari) _lastSignIns.value = _lastSignIns.value + com.example.utils.UserAdminApi.sonGirisler(r.result)
            }
        }
    }

    /**
     * Kullanıcının son 20 olayı (kullaniciOlaylari, tek okuma). Müdür sorgusu branchId süzgeci taşımak ZORUNDA (kural).
     * İndeksler: (hedefUid, zaman desc) ve (branchId, hedefUid, zaman desc) — firestore.indexes.json.
     */
    fun loadUserEvents(uid: String, branchId: String, onLoaded: (List<com.example.utils.KullaniciOlayi>?, String?) -> Unit) {
        var q: com.google.firebase.firestore.Query = db.collection("kullaniciOlaylari").whereEqualTo("hedefUid", uid)
        if (_userRole.value != Roles.ADMIN) q = q.whereEqualTo("branchId", branchId)
        q.orderBy("zaman", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(com.example.utils.KullaniciOlayi.LIMIT)
            .get()
            .addOnSuccessListener { snap ->
                onLoaded(snap.documents.map { d ->
                    com.example.utils.KullaniciOlayi(
                        id = d.id,
                        olay = d.getString("olay") ?: "",
                        onceki = d.get("onceki") as? Map<*, *>,
                        yeni = d.get("yeni") as? Map<*, *>,
                        yapanAd = d.getString("yapanAd") ?: "",
                        zamanMs = d.getTimestamp("zaman")?.toDate()?.time
                    )
                }, null)
            }
            .addOnFailureListener { e -> onLoaded(null, ErrorUtils.parseError(e, "Olaylar yüklenemedi.")) }
    }


    /**
     * USER_ADMIN_V2_ENABLED: "oturumları kapat" bu cihaza ulaşsın. (1) Açılışta token zorla yenilenir; iptal/silinmiş/devre dışı
     * hesapta çıkış. (2) Kendi users belgesi dinlenir: belge silindiyse ya da oturumKapatildi bu cihazdaki girişten yeniyse çıkış.
     * Ağ hatası çıkış sebebi DEĞİLDİR.
     */
    private fun startSessionWatch(uid: String) {
        if (!com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED || uid.isEmpty()) return
        ownUserListener?.remove()
        auth.currentUser?.getIdToken(true)?.addOnFailureListener { e ->
            val kod = (e as? com.google.firebase.auth.FirebaseAuthException)?.errorCode
            if (com.example.utils.OturumKapatma.tokenGecersiz(kod) && auth.currentUser?.uid == uid) forceSessionEnd()
        }
        ownUserListener = db.collection("users").document(uid).addSnapshotListener { snap, err ->
            if (err != null || snap == null || auth.currentUser?.uid != uid) return@addSnapshotListener
            if (!snap.exists()) {
                if (!snap.metadata.isFromCache) forceSessionEnd()
                return@addSnapshotListener
            }
            val kapatildi = snap.getTimestamp("oturumKapatildi")?.toDate()?.time
            val sonGiris = auth.currentUser?.metadata?.lastSignInTimestamp
            if (com.example.utils.OturumKapatma.zorunluCikis(kapatildi, sonGiris)) forceSessionEnd()
        }
    }

    private fun stopSessionWatch() {
        ownUserListener?.remove()
        ownUserListener = null
    }

    private fun forceSessionEnd() {
        if (logoutJob?.isActive == true || _userRole.value.isEmpty()) return
        logout()
        viewModelScope.launch {
            logoutJob?.join()
            _loginState.value = LoginState.Error(com.example.utils.OturumKapatma.MESAJ)
        }
    }

    /**
     * Düzenle. USER_ADMIN_V2_ENABLED açıkken rol istemciden yazılmaz: önce ad, sonra changeStaffRole (açık vardiyada
     * [onShiftWarning] — onaylanırsa changeStaffRole(..., vardiyaOnay = true)). Kapalıyken eski davranış aynen.
     */
    fun updateUserDetails(
        uid: String, ad: String, rol: String, onSuccess: () -> Unit, onError: (String) -> Unit,
        eskiRol: String = "", onShiftWarning: ((String) -> Unit)? = null,
    ) {
        if (ad.isBlank()) {
            onError("Ad Soyad alanı boş bırakılamaz.")
            return
        }
        val plan = com.example.utils.KullaniciYonlendirme.duzenle(com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED, eskiRol, ad, rol)
        db.collection("users").document(uid).update(plan.istemciAlanlari)
            .addOnSuccessListener {
                val yeniRol = plan.callableRol ?: return@addOnSuccessListener onSuccess()
                changeStaffRole(uid, yeniRol, false) { r ->
                    when (r) {
                        is com.example.utils.UserAdminApi.Basari -> onSuccess()
                        is com.example.utils.UserAdminApi.VardiyaUyarisi -> onShiftWarning?.invoke(r.mesaj) ?: onError(r.mesaj)
                        is com.example.utils.UserAdminApi.Hata -> onError(r.mesaj)
                    }
                }
            }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Kullanıcı bilgileri güncellenemedi.")) }
    }

    fun updateUserPassword(
        user: User,
        newPassword: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (newPassword.length < 6) {
            onError("Şifre en az 6 karakter olmalıdır.")
            return
        }

        // Cloud Functions akışı (bayrak kapalıyken aşağıdaki WP akışı AYNEN çalışır).
        if (com.example.utils.FeatureFlags.USE_CLOUD_USER_CREATE) {
            updatePasswordViaCloud(user, newPassword, onSuccess, onError)
            return
        }

        val currentUser = auth.currentUser
        if (currentUser == null) {
            onError("Oturum bulunamadı.")
            return
        }

        currentUser.getIdToken(false)
            .addOnSuccessListener { tokenResult ->
                val idToken = tokenResult.token ?: ""
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        val url = URL(com.example.utils.AdminSite.endpoint(_adminSiteUrl.value, "update-password"))
                        val jsonBody = JSONObject().apply {
                            put("idToken", idToken)
                            put("targetUid", user.uid)
                            put("kullaniciAdi", user.kullaniciAdi.trim().lowercase())
                            put("yeniSifre", newPassword)
                        }.toString()

                        val conn = (url.openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                            setRequestProperty("Accept", "application/json")
                            doOutput = true
                            doInput = true
                            connectTimeout = 15000
                            readTimeout = 15000
                        }

                        conn.outputStream.use { os ->
                            os.write(jsonBody.toByteArray(Charsets.UTF_8))
                        }

                        val code = conn.responseCode
                        val inputStream = if (code in 200..299) conn.inputStream else conn.errorStream
                        val responseText = inputStream?.bufferedReader()?.use { it.readText() } ?: ""
                        when (val outcome = com.example.utils.PasswordUpdateResponse.evaluate(code, responseText)) {
                            is com.example.utils.PasswordUpdateOutcome.Success -> {
                                // Yalnızca sunucu başarıyı doğruladıktan sonra
                                db.collection("users").document(user.uid).update(
                                    mapOf(
                                        "passwordUpdatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                                    )
                                )
                                withContext(Dispatchers.Main) { onSuccess() }
                            }
                            is com.example.utils.PasswordUpdateOutcome.NoRoute ->
                                withContext(Dispatchers.Main) { onError(com.example.utils.AdminSite.UNREACHABLE_MESSAGE) }
                            is com.example.utils.PasswordUpdateOutcome.Failure ->
                                withContext(Dispatchers.Main) { onError(outcome.message) }
                        }
                    } catch (e: Exception) {
                        // Ağ hatası: şifrenin değiştiği bilinmiyor → passwordUpdatedAt YAZILMAZ.
                        withContext(Dispatchers.Main) {
                            val errMsg = ErrorUtils.parseError(e, "Bağlantı hatası, tekrar deneyin")
                            onError(errMsg)
                        }
                    }
                }
            }
            .addOnFailureListener { e ->
                onError(ErrorUtils.parseError(e, "Oturum doğrulanamadı."))
            }
    }

    // Backwards-compatible alias for existing calls
    fun updateManagerPassword(
        user: User,
        newPassword: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        updateUserPassword(user, newPassword, onSuccess, onError)
    }

    fun sendPasswordResetForUser(email: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val targetEmail = if (email.contains("@")) email else com.example.utils.IsletmeKodu.eskiEposta(email)
        auth.sendPasswordResetEmail(targetEmail)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Sıfırlama bağlantısı gönderilemedi.")) }
    }

    fun deleteAnnouncement(announcementId: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        db.collection("announcements").document(announcementId).delete()
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Duyuru silinemedi.")) }
    }

    // Tables management (Manager)
    fun addTable(masaNo: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        // F5d: sipariş dünyasında masalar WP'den senkronlanır; elle ekleme kapalı (arayüzde düğme de yok).
        if (com.example.utils.FeatureFlags.ORDERS_ENABLED) { onError(com.example.utils.TableLabels.MANUAL_DISABLED); return }
        val branchId = _userBranchId.value
        if (masaNo.isBlank()) {
            onError("Masa numarası boş bırakılamaz.")
            return
        }

        val tableData = hashMapOf(
            "branchId" to branchId,
            "masaNo" to masaNo.trim(),
            "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )

        db.collection("tables").add(tableData)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Masa eklenemedi.")) }
    }

    fun deleteTable(tableId: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (com.example.utils.FeatureFlags.ORDERS_ENABLED) { onError(com.example.utils.TableLabels.MANUAL_DISABLED); return }
        db.collection("tables").document(tableId).delete()
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Masa silinemedi.")) }
    }

    // Call approval operations (Manager & Waiter)
    /** Onay/iptal sonrası: işlenen çağrı dışında bekleyen kalmadıysa çalan çağrı sesi durdurulur. */
    private fun stopCallSoundIfNonePending(handledCallId: String) = pushCallAlerts(handledCallId)

    /** Dinleyicinin başladığı an: bundan ÖNCE oluşmuş bekleyen çağrılar için ses/hatırlatma çalınmaz. */
    private var callAlertsSinceMs = 0L

    private fun pushCallAlerts(excludeId: String? = null) {
        val inputs = _calls.value
            .filter { it.id != excludeId && CallStatus.isPending(it.durum) }
            .map {
                val created = it.createdAt?.toDate()?.time
                com.example.utils.CallAlertCoordinator.Input(it.id, it.tip, created != null && created >= callAlertsSinceMs)
            }
        com.example.utils.SoundSettingsManager.updateCallAlerts(context, CALL_ALERT_SOURCE, inputs)
    }

    fun approveCall(callId: String, onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {
        val uid = auth.currentUser?.uid ?: ""
        val ad = _userAd.value

        val updateData = mapOf(
            "durum" to "onaylandi",
            "onaylayanUid" to uid,
            "onaylayanAd" to ad,
            "onaylandiAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )

        db.collection("calls").document(callId).update(updateData)
            .addOnSuccessListener {
                stopCallSoundIfNonePending(callId)
                onSuccess()
            }
            .addOnFailureListener { e ->
                val errMsg = ErrorUtils.parseError(e, "Çağrı onaylanamadı.")
                Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                onError(errMsg)
            }
    }

    fun cancelCall(callId: String, reason: String, onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            onError("Oturum bulunamadı.")
            return
        }
        val ad = _userAd.value.ifEmpty { "Personel" }

        val updateData = mapOf(
            "durum" to "iptal",
            "iptalNedeni" to reason,
            "iptalEdenUid" to uid,
            "iptalEdenAd" to ad,
            "iptalAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )

        db.collection("calls").document(callId).update(updateData)
            .addOnSuccessListener {
                stopCallSoundIfNonePending(callId)
                onSuccess()
            }
            .addOnFailureListener { e ->
                val errMsg = ErrorUtils.parseError(e, "Sipariş iptal edilemedi.")
                Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                onError(errMsg)
            }
    }

    // Shift management (Waiter)
    fun startShiftWithLocationCheck(
        context: Context,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            onError("Oturum bulunamadı")
            return
        }

        if (_activeShift.value != null) {
            onError("Zaten açık bir vardiyanız var.")
            return
        }

        val branchId = _userBranchId.value
        if (branchId.isEmpty()) {
            onError("Şube bilgisi bulunamadı.")
            return
        }

        db.collection("branches").document(branchId).get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) {
                    onError("Şube bulunamadı.")
                    return@addOnSuccessListener
                }

                val locationCheckEnabled = doc.getBoolean("locationCheckEnabled") ?: true
                if (!locationCheckEnabled) {
                    // Konum kontrolü kapalı: GPS sorgusu yapılmadan doğrudan vardiya başlatılır
                    startShift(onSuccess = onSuccess, onError = onError)
                    return@addOnSuccessListener
                }

                val branchLat = doc.getDouble("lat")
                val branchLng = doc.getDouble("lng")
                val radius = doc.getDouble("radius") ?: 150.0

                if (branchLat == null || branchLng == null) {
                    // Şube konumu ayarlanmamışsa: izin ver ama "Şube konumu ayarlanmamış" uyarısı göster
                    Toast.makeText(context, "Şube konumu ayarlanmamış", Toast.LENGTH_SHORT).show()
                    startShift(onSuccess = onSuccess, onError = onError)
                    return@addOnSuccessListener
                }

                com.example.utils.LocationUtils.getCurrentLocation(
                    context = context,
                    onLocationObtained = { devLoc ->
                        val distance = com.example.utils.LocationUtils.calculateDistanceMeters(
                            devLoc.latitude,
                            devLoc.longitude,
                            branchLat,
                            branchLng
                        )
                        if (distance <= radius) {
                            startShift(onSuccess = onSuccess, onError = onError)
                        } else {
                            onError("İşyerinde olmadığınız için vardiya başlatılamıyor. Restorana geldiğinizde tekrar deneyin.")
                        }
                    },
                    onError = { err ->
                        if (err == "PERMISSION_DENIED" || err == "LOCATION_DISABLED") {
                            onError("Vardiya başlatmak için konum izni gerekli")
                        } else {
                            onError(err)
                        }
                    }
                )
            }
            .addOnFailureListener { e ->
                onError(ErrorUtils.parseError(e, "Şube verisi okunamadı."))
            }
    }

    fun startShift(onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {
        val currentUser = auth.currentUser
        val uid = currentUser?.uid ?: run {
            onError("Oturum bulunamadı")
            return
        }

        if (_activeShift.value != null) {
            onError("Zaten açık bir vardiyanız var.")
            return
        }

        val branchId = _userBranchId.value
        val garsonAd = _userAd.value.ifEmpty { _userKullaniciAdi.value }

        val now = com.google.firebase.firestore.FieldValue.serverTimestamp()
        val shiftData = hashMapOf(
            "branchId" to branchId,
            "garsonUid" to uid,
            "garsonAd" to garsonAd,
            "startAt" to now,
            "baslangic" to now,
            "endAt" to null,
            "bitis" to null,
            "durum" to "acik",
            "molada" to false,
            "molaBaslangic" to null
        )

        db.collection("shifts").add(shiftData)
            .addOnSuccessListener {
                startForegroundServiceIfNeeded()
                onSuccess()
            }
            .addOnFailureListener { e ->
                onError(ErrorUtils.parseError(e, "Vardiya başlatılamadı."))
            }
    }

    fun startBreak(onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {
        val active = _activeShift.value ?: run {
            onError("Açık vardiya bulunamadı")
            return
        }
        if (active.id.isEmpty()) {
            onError("Vardiya id geçersiz")
            return
        }

        val shiftRef = db.collection("shifts").document(active.id)
        val now = com.google.firebase.firestore.FieldValue.serverTimestamp()

        shiftRef.update(
            "molada", true,
            "molaBaslangic", now
        ).addOnSuccessListener {
            val molaData = hashMapOf(
                "startAt" to now,
                "baslangic" to now,
                "endAt" to null,
                "bitis" to null,
                "sure" to null,
                "süre" to null
            )
            shiftRef.collection("molalar").add(molaData)
                .addOnSuccessListener {
                    stopForegroundService()
                    onSuccess()
                }
                .addOnFailureListener {
                    stopForegroundService()
                    onSuccess()
                }
        }.addOnFailureListener { e ->
            onError(ErrorUtils.parseError(e, "Molaya çıkılamadı."))
        }
    }

    fun endBreak(onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {
        val active = _activeShift.value ?: run {
            onError("Açık vardiya bulunamadı")
            return
        }
        if (active.id.isEmpty()) {
            onError("Vardiya id geçersiz")
            return
        }

        val shiftRef = db.collection("shifts").document(active.id)

        shiftRef.update(
            "molada", false,
            "molaBaslangic", null
        ).addOnSuccessListener {
            val now = com.google.firebase.firestore.FieldValue.serverTimestamp()
            shiftRef.collection("molalar")
                .get()
                .addOnSuccessListener { snapshot ->
                    val batch = db.batch()
                    var hasUnfinished = false
                    for (doc in snapshot.documents) {
                        val endTs = extractTimestamp(doc, "endAt", "bitis")
                        if (endTs == null) {
                            hasUnfinished = true
                            val startTs = extractTimestamp(doc, "startAt", "baslangic")
                            val diffMs = if (startTs != null) {
                                (System.currentTimeMillis() - startTs.toDate().time).coerceAtLeast(0L)
                            } else null
                            val durationStr = ShiftDateTimeUtils.durationToPersist(diffMs)

                            val updates = mutableMapOf<String, Any?>(
                                "bitis" to now,
                                "endAt" to now
                            )
                            if (durationStr != null) {
                                updates["sure"] = durationStr
                                updates["süre"] = durationStr
                            }
                            batch.update(doc.reference, updates)
                        }
                    }
                    if (hasUnfinished) {
                        batch.commit()
                    }
                    if (_userRole.value == "garson") {
                        startForegroundService()
                    }
                    onSuccess()
                }
                .addOnFailureListener {
                    if (_userRole.value == "garson") {
                        startForegroundService()
                    }
                    onSuccess()
                }
        }.addOnFailureListener { e ->
            onError(ErrorUtils.parseError(e, "Moladan dönülemedi."))
        }
    }

    fun endShift(onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {
        val currentUser = auth.currentUser
        val uid = currentUser?.uid ?: run {
            onError("Oturum bulunamadı")
            return
        }

        db.collection("shifts")
            .whereEqualTo("garsonUid", uid)
            .whereEqualTo("durum", "acik")
            .get()
            .addOnSuccessListener { snapshot ->
                if (snapshot.isEmpty) {
                    _activeShift.value = null
                    stopForegroundService()
                    onSuccess()
                } else {
                    val batch = db.batch()
                    var processedCount = 0
                    val totalDocs = snapshot.documents.size
                    val now = com.google.firebase.firestore.FieldValue.serverTimestamp()

                    fun checkAndCommit() {
                        processedCount++
                        if (processedCount >= totalDocs) {
                            batch.commit()
                                .addOnSuccessListener {
                                    stopForegroundService()
                                    _activeShift.value = null
                                    onSuccess()
                                }
                                .addOnFailureListener { e ->
                                    onError(ErrorUtils.parseError(e, "Vardiya bitirilemedi."))
                                }
                        }
                    }

                    for (doc in snapshot.documents) {
                        val isMolada = doc.getBoolean("molada") ?: false
                        if (isMolada) {
                            doc.reference.collection("molalar")
                                .get()
                                .addOnSuccessListener { breakSnapshot ->
                                    for (breakDoc in breakSnapshot.documents) {
                                        val endTs = extractTimestamp(breakDoc, "endAt", "bitis")
                                        if (endTs == null) {
                                            val startTs = extractTimestamp(breakDoc, "startAt", "baslangic")
                                            val diffMs = if (startTs != null) {
                                                (System.currentTimeMillis() - startTs.toDate().time).coerceAtLeast(0L)
                                            } else null
                                            val durationStr = ShiftDateTimeUtils.durationToPersist(diffMs)

                                            val updates = mutableMapOf<String, Any?>(
                                                "bitis" to now,
                                                "endAt" to now
                                            )
                                            if (durationStr != null) {
                                                updates["sure"] = durationStr
                                                updates["süre"] = durationStr
                                            }
                                            batch.update(breakDoc.reference, updates)
                                        }
                                    }
                                    batch.update(
                                        doc.reference,
                                        "bitis", now,
                                        "endAt", now,
                                        "durum", "kapali",
                                        "molada", false,
                                        "molaBaslangic", null
                                    )
                                    checkAndCommit()
                                }
                                .addOnFailureListener {
                                    batch.update(
                                        doc.reference,
                                        "bitis", now,
                                        "endAt", now,
                                        "durum", "kapali",
                                        "molada", false,
                                        "molaBaslangic", null
                                    )
                                    checkAndCommit()
                                }
                        } else {
                            batch.update(
                                doc.reference,
                                "bitis", now,
                                "endAt", now,
                                "durum", "kapali",
                                "molada", false,
                                "molaBaslangic", null
                            )
                            checkAndCommit()
                        }
                    }
                }
            }
            .addOnFailureListener { e ->
                onError(ErrorUtils.parseError(e, "Vardiya bitirilemedi."))
            }
    }

    fun startBranchActiveShiftsListener(branchId: String) {
        if (branchId.isEmpty()) return
        branchActiveShiftsListener?.remove()
        branchActiveShiftsListener = db.collection("shifts")
            .whereEqualTo("branchId", branchId)
            .whereEqualTo("durum", "acik")
            .addSnapshotListener { snapshot, error ->
                if (error != null) { reportListenerError("branchActiveShifts", error, { startBranchActiveShiftsListener(branchId) }); return@addSnapshotListener }
                if (snapshot == null) return@addSnapshotListener
                clearListenerError("branchActiveShifts")
                val map = mutableMapOf<String, Shift>()
                for (doc in snapshot.documents) {
                    val garsonUid = doc.getString("garsonUid") ?: ""
                    if (garsonUid.isNotEmpty()) {
                        map[garsonUid] = Shift(
                            id = doc.id,
                            branchId = doc.getString("branchId") ?: "",
                            garsonUid = garsonUid,
                            garsonAd = doc.getString("garsonAd") ?: "",
                            baslangic = extractTimestamp(doc, "baslangic", "startTimestamp", "startTime", "startAt", "createdAt"),
                            bitis = extractTimestamp(doc, "bitis", "endTimestamp", "endTime", "endAt"),
                            durum = doc.getString("durum") ?: "",
                            molada = doc.getBoolean("molada") ?: false,
                            molaBaslangic = extractTimestamp(doc, "molaBaslangic", "breakStart")
                        )
                    }
                }
                _branchActiveShifts.value = map
            }
    }

    /**
     * Müdür: unutulmuş (açık) vardiyayı seçilen bitiş saatiyle kapatır; açık molalar aynı saatle kapanır.
     * Tek batch. Yazılan vardiya alanları: bitis/endAt, durum=kapali, molada=false, molaBaslangic=null,
     * kapatanUid, kapatanAd, duzeltildi=true (f1-taslak kuralı tam olarak bunlara izin verir).
     * Şimdiye çok yakın bitiş sunucu saatiyle yazılır (cihaz saati ileride olsa da `bitis <= request.time` geçer).
     */
    fun closeForgottenShift(shift: Shift, endMs: Long, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val uid = auth.currentUser?.uid
        val startMs = shift.baslangic?.toDate()?.time
        if (uid == null || shift.id.isEmpty() || startMs == null) { onError("Vardiya kapatılamadı."); return }
        val nowMs = System.currentTimeMillis()
        com.example.utils.ForgottenShift.validate(startMs, endMs, nowMs, shift.molaBaslangic?.toDate()?.time?.takeIf { shift.molada })?.let { onError(it); return }
        val endValue: Any = if (com.example.utils.ForgottenShift.useServerTime(endMs, nowMs)) com.google.firebase.firestore.FieldValue.serverTimestamp()
            else Timestamp(java.util.Date(endMs))
        val shiftRef = db.collection("shifts").document(shift.id)
        shiftRef.collection("molalar").get()
            .addOnSuccessListener { breaks ->
                val batch = db.batch()
                for (b in breaks.documents) {
                    if (extractTimestamp(b, "endAt", "bitis") != null) continue
                    val bStart = extractTimestamp(b, "startAt", "baslangic")?.toDate()?.time
                    // Bitişten sonra başlamış artık (yetim) açık mola: kendi başlangıcıyla kapanır (negatif süre yok).
                    val bEnd: Any = if (bStart != null && bStart > endMs) Timestamp(java.util.Date(bStart)) else endValue
                    val updates = mutableMapOf<String, Any?>("bitis" to bEnd, "endAt" to bEnd)
                    ShiftDateTimeUtils.durationToPersist(bStart?.let { (endMs - it).coerceAtLeast(0L) })?.let {
                        updates["sure"] = it; updates["süre"] = it
                    }
                    batch.update(b.reference, updates)
                }
                batch.update(shiftRef, mapOf(
                    "bitis" to endValue, "endAt" to endValue, "durum" to "kapali",
                    "molada" to false, "molaBaslangic" to null,
                    "kapatanUid" to uid, "kapatanAd" to _userAd.value.ifBlank { _userKullaniciAdi.value }.take(100),
                    "duzeltildi" to true
                ))
                batch.commit()
                    .addOnSuccessListener { onSuccess() }
                    .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Vardiya kapatılamadı.")) }
            }
            .addOnFailureListener { e -> onError(ErrorUtils.parseError(e, "Vardiya kapatılamadı.")) }
    }

    /**
     * Gün sonu raporu verisi (salt okunur): tek gün + branchId.
     * calls: branchId + createdAt aralığı (mevcut index). shifts: branchId + baslangic aralığı (YENİ index),
     * alt sınır gün başı − 30 sa (güne taşan vardiyalar). Molalar vardiya başına okunur (molalar, yoksa breaks).
     */
    fun loadDayReport(branchId: String, dayStart: Long, dayEnd: Long, onResult: (com.example.utils.DayReport.Result) -> Unit, onError: (String) -> Unit) {
        if (branchId.isEmpty()) { onError("Şube bilgisi bulunamadı."); return }
        val fail: (Exception) -> Unit = { e -> onError(ErrorUtils.parseError(e, "Rapor yüklenemedi.")) }
        db.collection("calls")
            .whereEqualTo("branchId", branchId)
            .whereGreaterThanOrEqualTo("createdAt", Timestamp(java.util.Date(dayStart)))
            .whereLessThan("createdAt", Timestamp(java.util.Date(dayEnd)))
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limit(DAY_REPORT_CALL_LIMIT)
            .get()
            .addOnSuccessListener { callSnap ->
                val calls = callSnap.documents.map { parseCallDoc(it) }
                val truncated = callSnap.size() >= DAY_REPORT_CALL_LIMIT
                db.collection("shifts")
                    .whereEqualTo("branchId", branchId)
                    .whereGreaterThanOrEqualTo("baslangic", Timestamp(java.util.Date(com.example.utils.DayReport.shiftQueryFrom(dayStart))))
                    .whereLessThan("baslangic", Timestamp(java.util.Date(dayEnd)))
                    .get()
                    .addOnSuccessListener { shiftSnap ->
                        val docs = shiftSnap.documents.filter { extractTimestamp(it, "baslangic", "startAt") != null }
                        val finish = { inputs: List<com.example.utils.DayReport.ShiftInput> ->
                            onResult(com.example.utils.DayReport.build(calls, inputs, dayStart, dayEnd, System.currentTimeMillis()).copy(truncated = truncated))
                        }
                        if (docs.isEmpty()) { finish(emptyList()); return@addOnSuccessListener }
                        val inputs = arrayOfNulls<com.example.utils.DayReport.ShiftInput>(docs.size)
                        var done = 0
                        docs.forEachIndexed { i, doc ->
                            val base = com.example.utils.DayReport.ShiftInput(
                                uid = doc.getString("garsonUid") ?: "",
                                ad = doc.getString("garsonAd") ?: "",
                                startMs = extractTimestamp(doc, "baslangic", "startAt")!!.toDate().time,
                                endMs = extractTimestamp(doc, "bitis", "endAt")?.toDate()?.time,
                                corrected = doc.getBoolean("duzeltildi") == true
                            )
                            val complete = { breaks: List<Pair<Long, Long?>> ->
                                inputs[i] = base.copy(breaks = breaks)
                                done++
                                if (done == docs.size) finish(inputs.filterNotNull())
                            }
                            val toPairs = { snap: com.google.firebase.firestore.QuerySnapshot ->
                                snap.documents.mapNotNull { b ->
                                    extractTimestamp(b, "baslangic", "startAt")?.toDate()?.time?.let { st ->
                                        st to extractTimestamp(b, "bitis", "endAt")?.toDate()?.time
                                    }
                                }
                            }
                            doc.reference.collection("molalar").get()
                                .addOnSuccessListener { m ->
                                    if (!m.isEmpty) complete(toPairs(m))
                                    else doc.reference.collection("breaks").get()
                                        .addOnSuccessListener { b -> complete(toPairs(b)) }
                                        .addOnFailureListener { complete(emptyList()) }
                                }
                                .addOnFailureListener { complete(emptyList()) }
                        }
                    }
                    .addOnFailureListener(fail)
            }
            .addOnFailureListener(fail)
    }

    fun stopBranchActiveShiftsListener() {
        branchActiveShiftsListener?.remove()
        branchActiveShiftsListener = null
        _branchActiveShifts.value = emptyMap()
    }

    fun getWaitersForBranch(branchId: String, onWaitersLoaded: (List<User>) -> Unit): ListenerRegistration {
        return db.collection("users")
            .whereEqualTo("branchId", branchId)
            .whereIn("rol", Roles.SHIFT_ROLES.toList())
            .addSnapshotListener { snapshot, error ->
                if (error != null) { reportListenerError("waiters:$branchId", error, null); return@addSnapshotListener }
                if (snapshot == null) return@addSnapshotListener
                clearListenerError("waiters:$branchId")
                val list = snapshot.documents.map { doc ->
                    User(
                        uid = doc.id,
                        kullaniciAdi = doc.getString("kullaniciAdi") ?: "",
                        rol = doc.getString("rol") ?: "",
                        branchId = doc.getString("branchId") ?: "",
                        ad = doc.getString("ad") ?: "",
                        fcmToken = doc.getString("fcmToken") ?: "",
                        aktif = doc.getBoolean("aktif") ?: true,
                        createdAt = doc.getTimestamp("createdAt"),
                        isletmeKodu = doc.getString("isletmeKodu") ?: ""
                    )
                }
                onWaitersLoaded(list)
            }
    }

    fun listenGarsonShiftsWithBreaks(
        garsonUid: String,
        onShiftsUpdated: (List<ShiftWithBreaks>) -> Unit
    ): ListenerRegistration {
        // Kurallar müdürün yalnızca kendi şubesinin vardiyalarını okumasına izin verir;
        // filtre olmadan sorgu tümüyle permission-denied alır. Admin tüm şubeleri görür.
        val baseQuery = db.collection("shifts").whereEqualTo("garsonUid", garsonUid)
        val shiftsQuery = if (_userRole.value == "admin") baseQuery
            else baseQuery.whereEqualTo("branchId", _userBranchId.value)
        return shiftsQuery
            .addSnapshotListener { snapshot, error ->
                if (error != null) { reportListenerError("garsonShifts:$garsonUid", error, null); return@addSnapshotListener }
                if (snapshot == null) return@addSnapshotListener
                clearListenerError("garsonShifts:$garsonUid")
                val shifts = snapshot.documents.map { doc ->
                    Shift(
                        id = doc.id,
                        branchId = doc.getString("branchId") ?: "",
                        garsonUid = doc.getString("garsonUid") ?: "",
                        garsonAd = doc.getString("garsonAd") ?: "",
                        baslangic = extractTimestamp(doc, "baslangic", "startTimestamp", "startTime", "startAt", "createdAt"),
                        bitis = extractTimestamp(doc, "bitis", "endTimestamp", "endTime", "endAt"),
                        durum = doc.getString("durum") ?: "",
                        molada = doc.getBoolean("molada") ?: false,
                        molaBaslangic = extractTimestamp(doc, "molaBaslangic", "breakStart")
                    )
                }.sortedByDescending { it.baslangic?.seconds ?: 0L }

                if (shifts.isEmpty()) {
                    onShiftsUpdated(emptyList())
                    return@addSnapshotListener
                }

                val shiftWithBreaksList = arrayOfNulls<ShiftWithBreaks>(shifts.size)
                var count = 0

                shifts.forEachIndexed { index, shift ->
                    val shiftDocRef = db.collection("shifts").document(shift.id)
                    shiftDocRef.collection("molalar")
                        .get()
                        .addOnSuccessListener { molaSnapshot ->
                            if (!molaSnapshot.isEmpty) {
                                val breaks = molaSnapshot.documents.map { mDoc ->
                                    ShiftBreak(
                                        id = mDoc.id,
                                        baslangic = extractTimestamp(mDoc, "baslangic", "startTimestamp", "startTime", "startAt", "createdAt"),
                                        bitis = extractTimestamp(mDoc, "bitis", "endTimestamp", "endTime", "endAt")
                                    )
                                }.sortedBy { it.baslangic?.seconds ?: 0L }

                                shiftWithBreaksList[index] = ShiftWithBreaks(shift, breaks)
                                count++
                                if (count == shifts.size) {
                                    onShiftsUpdated(shiftWithBreaksList.filterNotNull())
                                }
                            } else {
                                // Fallback to "breaks" collection
                                shiftDocRef.collection("breaks")
                                    .get()
                                    .addOnSuccessListener { breakSnapshot ->
                                        val breaks = breakSnapshot.documents.map { mDoc ->
                                            ShiftBreak(
                                                id = mDoc.id,
                                                baslangic = extractTimestamp(mDoc, "baslangic", "startTimestamp", "startTime", "startAt", "createdAt"),
                                                bitis = extractTimestamp(mDoc, "bitis", "endTimestamp", "endTime", "endAt")
                                            )
                                        }.sortedBy { it.baslangic?.seconds ?: 0L }

                                        shiftWithBreaksList[index] = ShiftWithBreaks(shift, breaks)
                                        count++
                                        if (count == shifts.size) {
                                            onShiftsUpdated(shiftWithBreaksList.filterNotNull())
                                        }
                                    }
                                    .addOnFailureListener {
                                        shiftWithBreaksList[index] = ShiftWithBreaks(shift, emptyList())
                                        count++
                                        if (count == shifts.size) {
                                            onShiftsUpdated(shiftWithBreaksList.filterNotNull())
                                        }
                                    }
                            }
                        }
                        .addOnFailureListener {
                            shiftWithBreaksList[index] = ShiftWithBreaks(shift, emptyList())
                            count++
                            if (count == shifts.size) {
                                onShiftsUpdated(shiftWithBreaksList.filterNotNull())
                            }
                        }
                }
            }
    }

    override fun onCleared() {
        auth.removeAuthStateListener(authDropListener)
        stopSessionWatch()
        clearAllListeners()
        shiftListenerRegistration?.remove()
        branchUsersListener?.remove()
        branchActiveShiftsListener?.remove()
        super.onCleared()
    }

    // SINIFIN SONUNDA KALMALI: Kotlin alanları yazılış sırasıyla kurulur. Oturum açıkken checkCurrentUser() hemen
    // setupListenersForRole/clearAllListeners çağırır; init yukarıda olursa sonraki alanlar henüz null'dır ve
    // uygulama açılışta çöker (AppViewModelInitOrderTest).
    init {
        checkCurrentUser()
        if (com.example.utils.FeatureFlags.USER_ADMIN_V2_ENABLED) auth.addAuthStateListener(authDropListener)
    }
}

/** Firebase Task → askıya alan bekleme (kotlinx-coroutines-play-services bağımlılığı eklenmeden). */
private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitTask(): T =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        addOnCompleteListener { t ->
            val e = t.exception
            if (e != null) cont.resumeWith(Result.failure(e))
            else if (t.isCanceled) cont.cancel()
            else @Suppress("UNCHECKED_CAST") cont.resumeWith(Result.success(t.result as T))
        }
    }
