package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.NearCompanyFooter
import com.example.ui.theme.SplashObsidian
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    isProfileLoaded: Boolean,
    onboardingCompleted: Boolean,
    onNavigateNext: (destinationIsHome: Boolean) -> Unit,
) {
    val currentProfileLoaded by rememberUpdatedState(isProfileLoaded)
    val currentOnboardingCompleted by rememberUpdatedState(onboardingCompleted)
    val currentOnNavigateNext by rememberUpdatedState(onNavigateNext)
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        alpha.animateTo(targetValue = 1f, animationSpec = tween(durationMillis = 450))
        delay(1550L)
        while (!currentProfileLoaded) {
            delay(35L)
        }
        currentOnNavigateNext(currentOnboardingCompleted)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SplashObsidian)
            .safeDrawingPadding()
            .testTag("splash_screen"),
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_near_talk_logo),
            contentDescription = "NEAR TALK Logo",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .align(Alignment.Center)
                .size(96.dp)
                .alpha(alpha.value),
        )

        NearCompanyFooter(
            darkBackground = true,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp)
                .alpha(alpha.value),
        )
    }
}
