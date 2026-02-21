package com.yap.ui

import android.util.Log
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.sin

@Composable
fun VoiceInputView(
    isRecording: Boolean,
    audioLevel: Float,
    onToggle: () -> Unit,
    onSwitchKeyboard: () -> Unit
) {
    // Diagnostic Log
    SideEffect {
        Log.d("YapUI", "VoiceInputView Render: recording=$isRecording, level=$audioLevel")
    }

    YapTheme {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp) // Explicit height for the pill container
                .padding(horizontal = 12.dp, vertical = 8.dp),
            shape = RoundedCornerShape(40.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 4.dp
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Mic Button
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(
                            if (isRecording) MaterialTheme.colorScheme.primaryContainer 
                            else MaterialTheme.colorScheme.surface
                        )
                        .clickable { 
                            Log.d("YapUI", "Mic Clicked")
                            onToggle() 
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = null,
                        tint = if (isRecording) MaterialTheme.colorScheme.primary 
                               else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }

                // Waveform visualizer
                Waveform(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .padding(horizontal = 20.dp),
                    isActive = isRecording,
                    level = audioLevel
                )

                // Switch Keyboard Button
                IconButton(
                    onClick = {
                        Log.d("YapUI", "Switch Clicked")
                        onSwitchKeyboard()
                    },
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Keyboard,
                        contentDescription = "Switch Keyboard",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun Waveform(
    modifier: Modifier = Modifier,
    isActive: Boolean,
    level: Float
) {
    val color = MaterialTheme.colorScheme.primary
    val barCount = 15
    val animValues = remember { List(barCount) { Animatable(0.1f) } }

    LaunchedEffect(isActive, level) {
        if (isActive) {
            animValues.forEachIndexed { index, anim ->
                val variation = (sin(System.currentTimeMillis().toDouble() / 100.0 + index)).toFloat() * 0.1f
                val target = (level * 0.9f + variation).coerceIn(0.1f, 1f)
                anim.animateTo(target, tween(80))
            }
        } else {
            animValues.forEach { it.animateTo(0.1f, tween(300)) }
        }
    }

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        val barWidth = 6.dp.toPx()
        val gap = (width - (barWidth * barCount)) / (barCount - 1)

        for (i in 0 until barCount) {
            val barHeight = height * animValues[i].value
            val x = i * (barWidth + gap)
            val y = (height - barHeight) / 2
            
            drawRoundRect(
                color = color,
                topLeft = androidx.compose.ui.geometry.Offset(x, y),
                size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2)
            )
        }
    }
}
