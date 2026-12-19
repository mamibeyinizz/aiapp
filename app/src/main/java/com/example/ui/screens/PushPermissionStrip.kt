package com.example.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.BrandOffWhite
import com.example.ui.theme.StatusRed
import com.example.utils.AppForeground

/**
 * F8: istasyon / komi / garson ekranı — uygulama içi ses kaynağı kaydı (ön plan bastırması) ve
 * bildirim izni yoksa KALICI uyarı satırı. İkinci sistem istemi YOK (giriş isteği + MainActivity banner'ı mevcut).
 */
@Composable
fun RegisterInAppTicketSound(type: String) {
    DisposableEffect(type) {
        val unregister = AppForeground.register(type)
        onDispose { unregister() }
    }
}

@Composable
fun PushPermissionStrip() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var enabled by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    if (enabled) return
    Row(
        Modifier.fillMaxWidth().background(StatusRed).padding(start = 16.dp, end = 8.dp).testTag("push_permission_strip"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Bildirim izni kapalı: uygulama arka plandayken yeni/hazır fişi duyamazsınız.",
            style = MaterialTheme.typography.labelLarge, color = BrandOffWhite,
            modifier = Modifier.weight(1f).padding(vertical = 12.dp),
        )
        TextButton(onClick = { openNotificationSettings(context) }, modifier = Modifier.heightIn(min = 48.dp).testTag("push_permission_settings")) {
            Text("Ayarlar", style = MaterialTheme.typography.labelLarge, color = BrandOffWhite)
        }
    }
}

private fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
    }
    try { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
}
