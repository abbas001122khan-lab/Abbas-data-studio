package com.example.ui.screens

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.R
import com.example.ui.theme.StudioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val SPLASH_BLANK_DURATION_MS = 1_000L
const val SPLASH_LOGO_DURATION_MS = 5_000L

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val strings = StudioTheme.strings
    val blankColor = colorResource(id = R.color.splash_background)
    var showLogoPhase by remember { mutableStateOf(false) }

    val logoScale = remember { Animatable(0.68f) }
    val logoAlpha = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }
    val titleOffsetDp = remember { Animatable(18f) }
    val footerAlpha = remember { Animatable(0f) }
    val progressBar = remember { Animatable(0f) }

    // Keep system bar icons light against the dark splash background
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        // Phase 1: Pure blank screen for exactly 1 second
        delay(SPLASH_BLANK_DURATION_MS)
        showLogoPhase = true

        // Phase 2: Animated logo screen for exactly 5 seconds total
        launch {
            logoAlpha.animateTo(1f, animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing))
        }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
        launch {
            delay(320L)
            titleAlpha.animateTo(1f, animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing))
        }
        launch {
            delay(320L)
            titleOffsetDp.animateTo(0f, animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing))
        }
        launch {
            delay(700L)
            footerAlpha.animateTo(1f, animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing))
        }

        // Exact 5-second visual timer bar driving transition into Home
        progressBar.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = SPLASH_LOGO_DURATION_MS.toInt(),
                easing = LinearEasing
            )
        )
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(blankColor)
            .testTag(if (showLogoPhase) "splash_logo_screen" else "splash_blank_screen")
    ) {
        AnimatedVisibility(
            visible = showLogoPhase,
            enter = fadeIn(animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize()
        ) {
            val infinite = rememberInfiniteTransition(label = "splash_ambient")
            val haloRotation by infinite.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 5_000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "halo_rotation"
            )
            val pulseScale by infinite.animateFloat(
                initialValue = 0.96f,
                targetValue = 1.06f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1_650, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "pulse_scale"
            )
            val ringAlpha by infinite.animateFloat(
                initialValue = 0.16f,
                targetValue = 0.42f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1_650, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "ring_alpha"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF4742DC), Color(0xFF312E81), Color(0xFF0B1220))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(28.dp)
            ) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Animated Logo Mark with pulsing halo & rotating orbital arc
                    Box(
                        modifier = Modifier
                            .size(196.dp)
                            .alpha(logoAlpha.value),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val outerR = size.minDimension * 0.46f * pulseScale
                            val innerR = size.minDimension * 0.36f

                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFA5B4FC).copy(alpha = ringAlpha * 0.7f),
                                        Color.Transparent
                                    ),
                                    center = center,
                                    radius = outerR * 1.15f
                                ),
                                radius = outerR * 1.15f,
                                center = center
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = ringAlpha * 0.45f),
                                radius = outerR,
                                center = center,
                                style = Stroke(width = 2.dp.toPx())
                            )
                            rotate(degrees = haloRotation, pivot = center) {
                                drawArc(
                                    color = Color(0xFFC7D2FE).copy(alpha = 0.85f),
                                    startAngle = 0f,
                                    sweepAngle = 78f,
                                    useCenter = false,
                                    topLeft = Offset(center.x - innerR, center.y - innerR),
                                    size = Size(innerR * 2f, innerR * 2f),
                                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                                )
                                drawArc(
                                    color = Color(0xFF818CF8).copy(alpha = 0.65f),
                                    startAngle = 180f,
                                    sweepAngle = 64f,
                                    useCenter = false,
                                    topLeft = Offset(center.x - innerR, center.y - innerR),
                                    size = Size(innerR * 2f, innerR * 2f),
                                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            shadowElevation = 16.dp,
                            color = Color(0xFF4742DC),
                            modifier = Modifier
                                .scale(logoScale.value * (0.985f + (pulseScale - 0.96f) * 0.25f))
                                .border(
                                    width = 1.5.dp,
                                    color = Color.White.copy(alpha = 0.28f),
                                    shape = RoundedCornerShape(28.dp)
                                )
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_app_foreground_1798449840655),
                                contentDescription = strings.appName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(108.dp)
                                    .clip(RoundedCornerShape(28.dp))
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .offset(y = titleOffsetDp.value.dp)
                            .alpha(titleAlpha.value)
                    ) {
                        Text(
                            text = strings.appName,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 29.sp
                            ),
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = strings.tagline,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFFC7D2FE),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Bottom progress indicator & developer credit
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp)
                        .alpha(footerAlpha.value),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(148.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.18f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressBar.value.coerceIn(0f, 1f))
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(Color(0xFFA5B4FC), Color.White)
                                    )
                                )
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = strings.devCredit,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.92f)
                    )
                }
            }
        }
    }
}
