package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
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
import com.example.R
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

    LaunchedEffect(Unit) {
        delay(2000L)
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
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_near_talk_logo),
            contentDescription = "NEAR TALK from NEAR",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(0.62f),
        )
    }
}
