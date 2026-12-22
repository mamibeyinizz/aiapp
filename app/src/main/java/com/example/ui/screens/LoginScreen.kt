package com.example.ui


import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.*
import com.example.utils.ErrorUtils
import com.example.ui.theme.*
import com.example.viewmodel.AppViewModel
import com.example.viewmodel.LoginState

// --- 5.1 LOGIN SCREEN ---
private data class GoldParticle(
    val xRatio: Float,
    val initialYRatio: Float,
    val speed: Float,
    val radiusDp: Float,
    val alpha: Float,
    val swayPhase: Float
)

private val loginGoldParticles = listOf(
    GoldParticle(0.08f, 0.05f, 0.8f, 2.8f, 0.26f, 0.1f),
    GoldParticle(0.16f, 0.42f, 1.1f, 3.0f, 0.24f, 0.8f),
    GoldParticle(0.22f, 0.85f, 0.7f, 2.4f, 0.18f, 2.1f),
    GoldParticle(0.32f, 0.15f, 0.9f, 1.8f, 0.10f, 1.4f),
    GoldParticle(0.41f, 0.65f, 0.8f, 1.6f, 0.08f, 3.2f),
    GoldParticle(0.48f, 0.28f, 1.0f, 1.8f, 0.09f, 0.5f),
    GoldParticle(0.55f, 0.90f, 0.6f, 1.8f, 0.10f, 1.9f),
    GoldParticle(0.62f, 0.48f, 0.9f, 1.6f, 0.08f, 2.7f),
    GoldParticle(0.68f, 0.10f, 0.8f, 1.8f, 0.11f, 0.3f),
    GoldParticle(0.78f, 0.75f, 1.1f, 2.8f, 0.24f, 1.1f),
    GoldParticle(0.85f, 0.35f, 0.8f, 3.0f, 0.26f, 2.4f),
    GoldParticle(0.92f, 0.58f, 1.0f, 2.6f, 0.24f, 0.9f),
    GoldParticle(0.12f, 0.72f, 0.9f, 3.2f, 0.27f, 1.7f),
    GoldParticle(0.36f, 0.93f, 1.0f, 2.0f, 0.12f, 2.9f),
    GoldParticle(0.58f, 0.08f, 0.8f, 2.2f, 0.14f, 0.6f),
    GoldParticle(0.66f, 0.82f, 1.1f, 2.4f, 0.18f, 1.2f),
    GoldParticle(0.76f, 0.22f, 0.7f, 3.0f, 0.26f, 2.3f),
    GoldParticle(0.88f, 0.02f, 0.9f, 2.6f, 0.22f, 3.0f)
)

/** Başlık altı ayraç: uçlara doğru sönen altın çizgi, ortada küçük baklava. Süsleme, erişilebilirlik ağacında yok. */
@Composable
internal fun LoginGoldDivider(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.width(200.dp).height(10.dp)) {
        val y = size.height / 2
        val cx = size.width / 2
        val gap = 12.dp.toPx()
        val stroke = 1.2.dp.toPx()
        drawLine(
            Brush.horizontalGradient(listOf(Color.Transparent, BrandGold, BrandGoldLight), startX = 0f, endX = cx - gap),
            Offset(0f, y), Offset(cx - gap, y), stroke
        )
        drawLine(
            Brush.horizontalGradient(listOf(BrandGoldLight, BrandGold, Color.Transparent), startX = cx + gap, endX = size.width),
            Offset(cx + gap, y), Offset(size.width, y), stroke
        )
        val r = 4.dp.toPx()
        drawPath(
            Path().apply { moveTo(cx, y - r); lineTo(cx + r, y); lineTo(cx, y + r); lineTo(cx - r, y); close() },
            BrandGoldLight
        )
    }
}

private const val SNAKE_KATMAN = 24
private const val SNAKE_UZUNLUK = 0.28f

/**
 * Kenarlıkta dolaşan altın "yılan": başı parlak, kuyruğu söner. İlerleme yalnızca çizim aşamasında okunur
 * (yeniden kompozisyon yok). [enabled] false (sistemde animasyonlar kapalı) ise hiçbir şey çizmez.
 */
@Composable
internal fun Modifier.snakeBorder(enabled: Boolean, cornerRadius: Dp): Modifier {
    if (!enabled) return this
    val progress = rememberInfiniteTransition(label = "snakeBorder").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 3600, easing = LinearEasing), RepeatMode.Restart),
        label = "snakeProgress"
    )
    return drawWithCache {
        val w = 2.2.dp.toPx()
        val outline = Path().apply {
            addRoundRect(RoundRect(Rect(Offset.Zero, size).deflate(w / 2), CornerRadius(cornerRadius.toPx() - w / 2)))
        }
        val measure = PathMeasure().apply { setPath(outline, true) }
        val length = measure.length
        val stroke = Stroke(w, cap = StrokeCap.Round)
        val segment = Path()
        onDrawWithContent {
            drawContent()
            if (length > 0f) {
                // Hepsi başta biten, giderek kısalan yarı saydam katmanlar: üst üste binince kuyruk eksiz söner.
                val tail = progress.value * length
                val head = tail + length * SNAKE_UZUNLUK
                for (i in 0 until SNAKE_KATMAN) {
                    val from = tail + (head - tail) * i / SNAKE_KATMAN
                    segment.reset()
                    if (from < length) measure.getSegment(from, head.coerceAtMost(length), segment, true)
                    if (head > length) measure.getSegment((from - length).coerceAtLeast(0f), head - length, segment, true)
                    drawPath(segment, BrandGoldLight.copy(alpha = 0.12f), style = stroke)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    viewModel: AppViewModel,
    modifier: Modifier = Modifier
) {
    var username by remember { mutableStateOf("") }
    // Faz D: opsiyonel işletme kodu; cihazda son başarılı değer hatırlanır, değiştirilebilir.
    var businessCode by remember { mutableStateOf(viewModel.rememberedBusinessCode()) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val passwordFocusRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val loginState by viewModel.loginState.collectAsStateWithLifecycle()

    // Reduced motion accessibility check
    val isReducedMotion = remember(context) {
        try {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            ) == 0.0f
        } catch (_: Exception) {
            false
        }
    }

    // Refined, calm gold shimmer sweep for title:
    // 6.0s total cycle: 2.4s slow, silky light sweep across the letters + 3.6s tranquil resting pause
    val shimmerTransition = rememberInfiniteTransition(label = "titleShimmer")
    val shimmerProgress by shimmerTransition.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 6000
                -0.3f at 0
                1.3f at 2400 using FastOutSlowInEasing
                1.3f at 6000
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerProgress"
    )

    var titleWidthPx by remember { mutableFloatStateOf(0f) }

    val titleBrush = remember(shimmerProgress, titleWidthPx, isReducedMotion) {
        if (isReducedMotion || titleWidthPx <= 0f || shimmerProgress >= 1.25f || shimmerProgress <= -0.25f) {
            Brush.linearGradient(
                colors = listOf(
                    BrandOffWhite,
                    BrandOffWhite
                )
            )
        } else {
            val currentX = titleWidthPx * shimmerProgress
            val band = titleWidthPx * 0.40f
            Brush.linearGradient(
                colors = listOf(
                    BrandOffWhite,
                    BrandOffWhite,
                    BrandGoldLight.copy(alpha = 0.85f),
                    BrandOffWhite,
                    BrandOffWhite
                ),
                start = Offset((currentX - band).coerceAtLeast(0f), 0f),
                end = Offset((currentX + band).coerceAtMost(titleWidthPx), 0f)
            )
        }
    }

    BackHandler {
        showExitDialog = true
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

    // Soft entrance animation state
    var isVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isVisible = true
    }

    val entranceAlpha by animateFloatAsState(
        targetValue = if (isVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "entranceAlpha"
    )

    val entranceTranslationY by animateFloatAsState(
        targetValue = if (isVisible) 0f else 18f,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "entranceTranslationY"
    )

    // GPU-friendly ambient animations: subtle forest beam sway & gold ember particles loop
    val infiniteTransition = rememberInfiniteTransition(label = "loginAmbient")

    val beamSway by infiniteTransition.animateFloat(
        initialValue = -0.15f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 10000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beamSway"
    )

    val particleProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 20000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "particleProgress"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BrandDeepForest)
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    focusManager.clearFocus()
                })
            }
    ) {
        // GPU-Optimized Background Layers: Deep Forest Ambient Glow + Warm Gold Dust
        Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            val w = size.width
            val h = size.height
            val maxDim = kotlin.math.hypot(w.toDouble(), h.toDouble()).toFloat()

            // Layer 1: Forest & Dark Gradient Atmosphere
            val beamCenterX = w * (0.5f + beamSway)
            val beamCenterY = h * 0.45f

            // Full-screen radial depth towards darker background
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        BrandSecondaryForest.copy(alpha = 0.50f),
                        BrandDeepForest,
                        BrandDarkBg.copy(alpha = 0.85f)
                    ),
                    center = Offset(beamCenterX, beamCenterY),
                    radius = maxDim * 0.80f
                )
            )

            // Full-height diagonal linear gradient beam (subtle emerald-sage shimmer)
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        BrandGreenHover.copy(alpha = 0.15f),
                        BrandSecondaryForest.copy(alpha = 0.10f),
                        BrandDarkBg.copy(alpha = 0.05f)
                    ),
                    start = Offset(beamCenterX - w * 0.5f, 0f),
                    end = Offset(beamCenterX + w * 0.5f, h)
                )
            )

            // Layer 2: Floating Micro Gold Embers
            val totalHeightRange = h + 120.dp.toPx()

            loginGoldParticles.forEach { p ->
                val currentYProgress = (p.initialYRatio + particleProgress * p.speed) % 1.0f
                val yPos = currentYProgress * totalHeightRange - 60.dp.toPx()
                val swayPx = kotlin.math.sin((particleProgress * 2 * Math.PI + p.swayPhase).toDouble()).toFloat() * 12.dp.toPx()
                val xPos = p.xRatio * w + swayPx

                drawCircle(
                    color = BrandGold.copy(alpha = p.alpha * 0.65f),
                    radius = p.radiusDp.dp.toPx(),
                    center = Offset(xPos, yPos)
                )
            }
        }

        // Safe Area Foreground Container with dynamic keyboard accommodation
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize()
        ) {
            val viewportHeight = maxHeight

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    // Form + alt bilgi tek grup olarak ortalanır; sığmazsa (klavye, küçük pencere) kaydırılır.
                    .heightIn(min = viewportHeight)
                    .padding(horizontal = 28.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                // Center Login Content Card with Entrance Animation
                Column(
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = entranceAlpha
                            translationY = entranceTranslationY.dp.toPx()
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // App Context Title with calm gold light sweep
                    Text(
                        text = "Operasyon Yönetimi",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            brush = titleBrush,
                            textAlign = TextAlign.Center
                        ),
                        modifier = Modifier
                            .testTag("app_title")
                            .onSizeChanged { titleWidthPx = it.width.toFloat() }
                    )

                    LoginGoldDivider(modifier = Modifier.padding(vertical = 12.dp))

                    // Subtitle with clear hierarchy
                    Text(
                        text = "Yönetim · Servis · Operasyon",
                        color = BrandTextMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                        // Username input
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it.lowercase().trim() },
                            label = { Text("Kullanıcı Adı") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("username_input"),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = BrandGold,
                                unfocusedBorderColor = BrandInputBorderUnfocused,
                                focusedLabelColor = BrandGoldLight,
                                unfocusedLabelColor = BrandTextMuted,
                                focusedLeadingIconColor = BrandGold,
                                unfocusedLeadingIconColor = BrandTextMuted,
                                focusedContainerColor = BrandGreenHover.copy(alpha = 0.50f),
                                unfocusedContainerColor = BrandSecondaryForest.copy(alpha = 0.40f),
                                focusedTextColor = BrandOffWhite,
                                unfocusedTextColor = BrandOffWhite,
                                cursorColor = BrandGold
                            ),
                            leadingIcon = {
                                Icon(Icons.Default.Person, contentDescription = null)
                            }
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // Faz D: işletme kodu (opsiyonel). "mehmet@kafeadi" kullanıcı adı alanında da çözülür (bayraktan bağımsız).
                        if (com.example.utils.FeatureFlags.ISLETME_KODU_ENABLED) OutlinedTextField(
                            value = businessCode,
                            onValueChange = { businessCode = it.lowercase().filterNot { c -> c.isWhitespace() }.take(com.example.utils.IsletmeKodu.MAX_UZUNLUK) },
                            label = { Text("İşletme kodu (varsa)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("business_code_input"),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { passwordFocusRequester.requestFocus() }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = BrandGold,
                                unfocusedBorderColor = BrandInputBorderUnfocused,
                                focusedLabelColor = BrandGoldLight,
                                unfocusedLabelColor = BrandTextMuted,
                                focusedLeadingIconColor = BrandGold,
                                unfocusedLeadingIconColor = BrandTextMuted,
                                focusedContainerColor = BrandGreenHover.copy(alpha = 0.50f),
                                unfocusedContainerColor = BrandSecondaryForest.copy(alpha = 0.40f),
                                focusedTextColor = BrandOffWhite,
                                unfocusedTextColor = BrandOffWhite,
                                cursorColor = BrandGold
                            ),
                            leadingIcon = {
                                Icon(Icons.Default.Store, contentDescription = null)
                            }
                        )

                        if (com.example.utils.FeatureFlags.ISLETME_KODU_ENABLED) Spacer(modifier = Modifier.height(14.dp))

                        // Password input
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Şifre") },
                            singleLine = true,
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(passwordFocusRequester)
                                .testTag("password_input"),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    ErrorUtils.safeUiAction(context, "Giriş yapılamadı") {
                                        focusManager.clearFocus()
                                        if (loginState !is LoginState.Loading) {
                                            viewModel.login(username, password, if (com.example.utils.FeatureFlags.ISLETME_KODU_ENABLED) businessCode else "")
                                        }
                                    }
                                }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = BrandGold,
                                unfocusedBorderColor = BrandInputBorderUnfocused,
                                focusedLabelColor = BrandGoldLight,
                                unfocusedLabelColor = BrandTextMuted,
                                focusedLeadingIconColor = BrandGold,
                                unfocusedLeadingIconColor = BrandTextMuted,
                                focusedTrailingIconColor = BrandGold,
                                unfocusedTrailingIconColor = BrandTextMuted,
                                focusedContainerColor = BrandGreenHover.copy(alpha = 0.50f),
                                unfocusedContainerColor = BrandSecondaryForest.copy(alpha = 0.40f),
                                focusedTextColor = BrandOffWhite,
                                unfocusedTextColor = BrandOffWhite,
                                cursorColor = BrandGold
                            ),
                            leadingIcon = {
                                Icon(Icons.Default.Lock, contentDescription = null)
                            },
                            trailingIcon = {
                                val icon = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff
                                val accessibilityLabel = if (passwordVisible) "Şifreyi gizle" else "Şifreyi göster"
                                IconButton(
                                    onClick = {
                                        ErrorUtils.safeUiAction(context) {
                                            passwordVisible = !passwordVisible
                                        }
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = accessibilityLabel,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(22.dp))

                        // Primary Brand CTA Button
                        Button(
                            onClick = {
                                ErrorUtils.safeUiAction(context, "Giriş yapılamadı") {
                                    focusManager.clearFocus()
                                    viewModel.login(username, password, if (com.example.utils.FeatureFlags.ISLETME_KODU_ENABLED) businessCode else "")
                                }
                            },
                            enabled = loginState !is LoginState.Loading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .snakeBorder(enabled = !isReducedMotion, cornerRadius = 12.dp)
                                .testTag("login_button")
                                .semantics {
                                    if (loginState is LoginState.Loading) {
                                        contentDescription = "Giriş yapılıyor, lütfen bekleyin"
                                    }
                                },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandSecondaryForest,
                                contentColor = BrandOffWhite,
                                disabledContainerColor = BrandSecondaryForest.copy(alpha = 0.50f),
                                disabledContentColor = BrandOffWhite.copy(alpha = 0.50f)
                            ),
                            border = BorderStroke(1.2.dp, BrandGold.copy(alpha = if (isReducedMotion) 0.85f else 0.35f)),
                            shape = RoundedCornerShape(12.dp),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp)
                        ) {
                            if (loginState is LoginState.Loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .semantics { contentDescription = "Giriş yapılıyor..." },
                                    color = BrandGold,
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Text(
                                    text = "Giriş Yap",
                                    color = BrandOffWhite,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }

                        // Error Text
                        if (loginState is LoginState.Error) {
                            Text(
                                text = (loginState as LoginState.Error).message,
                                color = StatusRedText,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .padding(top = 10.dp)
                                    .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
                                    .testTag("login_error_text")
                            )
                        }
                }

                Spacer(modifier = Modifier.height(24.dp))

                val politikaContext = androidx.compose.ui.platform.LocalContext.current
                TextButton(
                    onClick = { com.example.utils.Gizlilik.politikayiAc(politikaContext) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("login_privacy_link")
                ) {
                    Text(com.example.utils.Gizlilik.POLITIKA_ETIKETI, color = BrandTextMuted, style = MaterialTheme.typography.labelSmall)
                }

                // Bottom Footer Branding Text
                Text(
                    text = "QRMENUOFFICIAL",
                    color = BrandTextMuted.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
