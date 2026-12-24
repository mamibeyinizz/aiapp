package com.example.ui

import com.example.ui.screenHeading
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*
import com.example.utils.ErrorUtils
import com.example.utils.Roles
import com.example.viewmodel.AppViewModel
import com.example.ui.components.okunurGenislik
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * Mutfak / bar / komi ana ekranı (F1 yer tutucu). Çalışan kısımlar: Vardiya/mola (garsonla aynı ekran)
 * ve Profil (duyurular, ayarlar, çıkış). "Ekranım" sekmesi F3/F4'te doldurulacak.
 * Bu roller çağrıları GÖRMEZ (kurallar reddeder); çağrı dinleyicisi başlatılmaz.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffMainScreen(
    viewModel: AppViewModel,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showAnnouncementsScreen by remember { mutableStateOf(false) }
    val role by viewModel.userRole.collectAsStateWithLifecycle()
    val branchId by viewModel.userBranchId.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // F8: fiş bildirimine dokunuldu → istasyon / komi ekranı (sekme 0).
    val pushTarget by viewModel.pushTarget.collectAsStateWithLifecycle()
    LaunchedEffect(pushTarget) {
        if (pushTarget != null && com.example.utils.FeatureFlags.ORDERS_ENABLED) {
            selectedTab = 0; showSettings = false; showAnnouncementsScreen = false
        }
        if (pushTarget != null) viewModel.consumePushTarget()
    }

    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(onBackClick = { showSettings = false }, modifier = modifier)
        return
    }
    if (showAnnouncementsScreen) {
        BackHandler { showAnnouncementsScreen = false }
        WaiterAnnouncementsScreen(
            viewModel = viewModel,
            onBackClick = { showAnnouncementsScreen = false },
            modifier = modifier
        )
        return
    }

    BackHandler {
        if (selectedTab != 0) selectedTab = 0 else showExitDialog = true
    }
    if (showExitDialog) {
        ExitConfirmDialog(
            onDismiss = { showExitDialog = false },
            onConfirmExit = {
                showExitDialog = false
                (context as? Activity)?.finish()
            }
        )
    }

    val tabs = listOf(
        Triple(0, Roles.label(role), Icons.Default.Restaurant),
        Triple(1, "Vardiyam", Icons.Default.AccessTime),
        Triple(2, "Profilim", Icons.Default.Person)
    )

    Scaffold(
        modifier = modifier.background(DarkBg),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (selectedTab) {
                            0 -> Roles.label(role)
                            1 -> "Vardiyam"
                            else -> "Profilim"
                        },
                        style = MaterialTheme.typography.headlineMedium, modifier = Modifier.screenHeading(),
                        color = TextPrimary
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBg)
            )
        },
        bottomBar = {
            CappedNavFontScale(tabs.map { it.second }) { labelsOnlySelected ->
                NavigationBar(containerColor = DarkSurface, modifier = Modifier.testTag("staff_bottom_nav")) {
                    tabs.forEach { (index, label, icon) ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { ErrorUtils.safeUiAction(context) { selectedTab = index } },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { NavLabel(label, Modifier.testTag("staff_nav_label_$index")) },
                            alwaysShowLabel = !labelsOnlySelected,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = BrandOffWhite,
                                selectedTextColor = BrandOffWhite,
                                indicatorColor = BrandGold.copy(alpha = 0.28f),
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary
                            ),
                            modifier = Modifier.testTag("staff_tab_$index")
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(DarkBg)
        ) {
            when (selectedTab) {
                // F3: mutfak/bar istasyon ekranı (bayrak açıkken); komi F4'e kadar, bayrak kapalıyken herkes "Yakında".
                0 -> if (com.example.utils.FeatureFlags.ORDERS_ENABLED && (role == Roles.MUTFAK || role == Roles.BAR) && branchId.isNotBlank())
                    StationBoardScreen(viewModel, branchId, role)
                else if (com.example.utils.FeatureFlags.ORDERS_ENABLED && role == Roles.KOMI && branchId.isNotBlank())
                    KomiScreen(viewModel, branchId)
                else StaffComingSoon(role)
                1 -> Box(Modifier.okunurGenislik().fillMaxHeight()) { WaiterShiftTab(viewModel) }
                else -> Box(Modifier.okunurGenislik().fillMaxHeight()) { WaiterProfileTab(
                    viewModel = viewModel,
                    onNavigateToAnnouncements = { showAnnouncementsScreen = true },
                    onNavigateToSettings = { showSettings = true }
                ) }
            }
        }
    }
}

/** F1 yer tutucu: rolün asıl ekranı sonraki aşamada gelir. */
@Composable
fun StaffComingSoon(role: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("staff_coming_soon"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = DarkSurface,
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Yakında", style = MaterialTheme.typography.headlineMedium, color = BrandGoldLight)
                Text(
                    text = "${Roles.label(role)} ekranı hazırlanıyor. Vardiya ve mola işlemleriniz şimdiden çalışır.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
