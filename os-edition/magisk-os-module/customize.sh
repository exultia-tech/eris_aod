# ERIS_AOD — Unihertz Titan Slim Cyberdeck Platform
# Copyright (C) 2026 William Strika / Exultia Technologies, PBC.
# SPDX-License-Identifier: GPL-3.0-or-later
ui_print "========================================================"
ui_print "  ERIS_AOD // REV 1 — Unihertz Titan Slim Full OS"
ui_print "========================================================"
ui_print "- Replacing LineageOS Trebuchet with ERIS_AOD OS Shell"
ui_print "- Installing privapp-permissions for OS hardware controls"
ui_print "- Installing fixed Titan Slim keylayouts (Daily + Linux Deck)"
ui_print "- Enabling MediaTek ConfigFS USB HID + NetHunter integration"
ui_print "- Applying Gargoyle Titan Slim LTE/IMS/BT/320dpi fixes"

set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/system/bin/rumplestilzken_firstboot.sh" 0 2000 0755
set_perm "$MODPATH/system/bin/flipperctl.py" 0 2000 0755
set_perm "$MODPATH/system/bin/uhppote_bridge.py" 0 2000 0755
