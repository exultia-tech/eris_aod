/*
 * ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
 * Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * See LICENSE and NOTICE in the project root for full terms.
 */

package com.erisaod.deck

object CyberdeckEdition {
    val isOsEdition: Boolean get() = BuildConfig.IS_OS_EDITION
    val editionName: String get() = BuildConfig.EDITION_NAME
    val versionLabel: String get() = "v${BuildConfig.VERSION_NAME}"
    const val DEVICE_CODENAME = "gargoyle_slim"
    const val DEVICE_NAME = "Unihertz Titan Slim"
    const val DISPLAY_SPEC = "768x1280 @ 320dpi"
    const val KERNEL_TARGET = "4.14.186 MT6771"
}
