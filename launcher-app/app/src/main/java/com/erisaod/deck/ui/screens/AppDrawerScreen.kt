/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.erisaod.deck.model.AppCategory
import com.erisaod.deck.model.AppEntry
import com.erisaod.deck.ui.CyberdeckViewModel
import com.erisaod.deck.ui.theme.CyberButton
import com.erisaod.deck.ui.theme.CyberColors
import com.erisaod.deck.ui.theme.SectionHeader

@Composable
fun AppDrawerScreen(
    vm: CyberdeckViewModel,
    apps: List<AppEntry>
) {
    val searchQuery by vm.appSearchQuery.collectAsState()
    var selectedCategory by remember { mutableStateOf<AppCategory?>(null) }

    val filtered = remember(apps, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        apps.filter { app ->
            (selectedCategory == null || app.category == selectedCategory) &&
                (q.isEmpty() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp)
    ) {
        SectionHeader("APP DRAWER (QWERTY FILTER)", CyberColors.Cyan, "${filtered.size}/${apps.size}")

        // Search Box
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(CyberColors.BgSurface)
                .border(1.dp, CyberColors.Cyan.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("> ", color = CyberColors.Cyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            BasicTextField(
                value = searchQuery,
                onValueChange = { vm.updateAppSearch(it) },
                singleLine = true,
                textStyle = TextStyle(color = CyberColors.TextPrimary, fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                cursorBrush = SolidColor(CyberColors.Cyan),
                modifier = Modifier.weight(1f)
            )
            if (searchQuery.isNotEmpty()) {
                Text(
                    "CLR",
                    color = CyberColors.Amber,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    modifier = Modifier.clickable { vm.updateAppSearch("") }
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Category Filter Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            CyberButton(
                label = "ALL",
                accent = if (selectedCategory == null) CyberColors.Cyan else CyberColors.TextSecondary,
                filled = selectedCategory == null
            ) { selectedCategory = null }
            AppCategory.entries.forEach { cat ->
                val active = selectedCategory == cat
                CyberButton(
                    label = cat.label,
                    accent = if (active) CyberColors.Cyan else CyberColors.TextSecondary,
                    filled = active
                ) { selectedCategory = cat }
            }
        }

        Spacer(Modifier.height(6.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(filtered, key = { it.packageName }) { app ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(CyberColors.BgSurface)
                        .border(1.dp, CyberColors.BorderDim, RoundedCornerShape(6.dp))
                        .clickable { vm.launchApp(app.packageName) }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = app.label,
                            color = CyberColors.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = app.packageName,
                            color = CyberColors.TextMuted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (app.speedDialKey != null) {
                            Text(
                                text = "ALT+${app.speedDialKey}",
                                color = CyberColors.Amber,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp
                            )
                        }
                        Text(
                            text = app.category.label,
                            color = CyberColors.Cyan,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp
                        )
                    }
                }
            }
        }
    }
}
