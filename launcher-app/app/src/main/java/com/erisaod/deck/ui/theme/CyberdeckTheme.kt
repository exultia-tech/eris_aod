/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object CyberColors {
    val BgVoid = Color(0xFF070A0E)
    val BgSurface = Color(0xFF0E141C)
    val BgElevated = Color(0xFF151E29)
    val BorderDim = Color(0xFF223042)
    val BorderBright = Color(0xFF334B66)

    val Cyan = Color(0xFF00E5FF)
    val KaliGreen = Color(0xFF00E676)
    val FlipperOrange = Color(0xFFFF8200)
    val FlipperOledBg = Color(0xFFFF8C1A)
    val FlipperOledInk = Color(0xFF140B00)
    val Amber = Color(0xFFFFB300)
    val Crimson = Color(0xFFFF3D57)
    val Violet = Color(0xFFB388FF)

    val TextPrimary = Color(0xFFE6F0FA)
    val TextSecondary = Color(0xFF8AA0B8)
    val TextMuted = Color(0xFF566B82)
}

private val CyberDarkScheme = darkColorScheme(
    primary = CyberColors.Cyan,
    secondary = CyberColors.FlipperOrange,
    tertiary = CyberColors.KaliGreen,
    background = CyberColors.BgVoid,
    surface = CyberColors.BgSurface,
    surfaceVariant = CyberColors.BgElevated,
    onPrimary = CyberColors.BgVoid,
    onSecondary = CyberColors.BgVoid,
    onBackground = CyberColors.TextPrimary,
    onSurface = CyberColors.TextPrimary,
    error = CyberColors.Crimson
)

@Composable
fun CyberdeckTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CyberDarkScheme,
        content = content
    )
}

@Composable
fun CyberCard(
    modifier: Modifier = Modifier,
    borderColor: Color = CyberColors.BorderDim,
    bgColor: Color = CyberColors.BgSurface,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            content = content
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    accent: Color = CyberColors.Cyan,
    trailing: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(12.dp)
                    .background(accent, RoundedCornerShape(2.dp))
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = title,
                color = accent,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.sp
            )
        }
        if (trailing != null) {
            Text(
                text = trailing,
                color = CyberColors.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
fun StatusPill(
    label: String,
    active: Boolean,
    activeColor: Color = CyberColors.KaliGreen,
    inactiveColor: Color = CyberColors.TextMuted,
    onClick: (() -> Unit)? = null
) {
    val color = if (active) activeColor else inactiveColor
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            color = if (active) color else CyberColors.TextSecondary,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CyberButton(
    label: String,
    accent: Color = CyberColors.Cyan,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val bg = when {
        !enabled -> CyberColors.BgElevated.copy(alpha = 0.5f)
        filled -> accent.copy(alpha = 0.22f)
        else -> CyberColors.BgElevated
    }
    val border = if (enabled) accent.copy(alpha = if (filled) 0.9f else 0.45f) else CyberColors.BorderDim
    val textColor = if (enabled) accent else CyberColors.TextMuted
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
