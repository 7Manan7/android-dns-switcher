package com.veildns.app.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.veildns.app.data.model.ConnectionState
import com.veildns.app.ui.theme.AmberAccent
import com.veildns.app.ui.theme.CoralError
import com.veildns.app.ui.theme.EmeraldAccent

@Composable
fun AnimatedPowerOrb(
    connectionState: ConnectionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isConnected = connectionState is ConnectionState.Connected
    val isConnecting = connectionState is ConnectionState.Connecting
    val isError = connectionState is ConnectionState.Error

    val targetAccent = when {
        isConnected -> EmeraldAccent
        isConnecting -> AmberAccent
        isError -> CoralError
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    }

    val accentColor by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 360),
        label = "orbAccent",
    )

    val containerColor = MaterialTheme.colorScheme.surfaceContainer

    val transition = rememberInfiniteTransition(label = "orbPulse")
    val pulseProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseProgress",
    )

    val breatheAlpha by transition.animateFloat(
        initialValue = 0.20f,
        targetValue = 0.42f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breatheAlpha",
    )

    val statusHint = when {
        isConnected -> "Tap to disconnect"
        isConnecting -> "Connecting…"
        isError -> "Tap to retry"
        else -> "Tap to protect"
    }

    val a11yLabel = when {
        isConnected -> "Disconnect VeilDNS"
        isConnecting -> "Connecting VeilDNS"
        else -> "Connect VeilDNS"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(236.dp),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val center = this.center
            val maxRadius = size.minDimension / 2f
            val coreRadius = maxRadius * 0.60f

            if (isConnecting) {
                // Expanding amber pulse rings
                val ring1Radius = coreRadius + (maxRadius - coreRadius) * pulseProgress
                val ring1Alpha = (1f - pulseProgress) * 0.45f
                drawCircle(
                    color = accentColor.copy(alpha = ring1Alpha),
                    radius = ring1Radius,
                    center = center,
                    style = Stroke(width = 3.dp.toPx()),
                )

                val offsetProgress = (pulseProgress + 0.5f) % 1f
                val ring2Radius = coreRadius + (maxRadius - coreRadius) * offsetProgress
                val ring2Alpha = (1f - offsetProgress) * 0.35f
                drawCircle(
                    color = accentColor.copy(alpha = ring2Alpha),
                    radius = ring2Radius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx()),
                )
            } else if (isConnected) {
                // Steady subtle emerald radial glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = breatheAlpha),
                            accentColor.copy(alpha = 0.08f),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = maxRadius,
                    ),
                    radius = maxRadius,
                    center = center,
                )
            }

            // Outer soft halo ring
            drawCircle(
                color = accentColor.copy(alpha = if (isConnected || isConnecting) 0.25f else 0.12f),
                radius = coreRadius + 10.dp.toPx(),
                center = center,
                style = Stroke(width = 1.5.dp.toPx()),
            )

            // Main tactile button surface
            drawCircle(
                color = containerColor,
                radius = coreRadius,
                center = center,
            )

            // Crisp inner accent ring
            drawCircle(
                color = accentColor.copy(alpha = if (isConnected || isConnecting) 0.9f else 0.45f),
                radius = coreRadius,
                center = center,
                style = Stroke(width = if (isConnected || isConnecting) 3.dp.toPx() else 2.dp.toPx()),
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(142.dp)
                .clip(CircleShape)
                .semantics { contentDescription = a11yLabel }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(44.dp),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = statusHint,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isConnected || isConnecting || isError) {
                        accentColor
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}
