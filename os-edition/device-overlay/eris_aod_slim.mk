# Unihertz Titan Slim — Full Cyberdeck OS Replacement (LineageOS 20 / Gargoyle Overlay)
# Drop this directory under `device/unihertz/eris_aod_slim` alongside `device_unihertz_gargoyle`
# and build target `lineage_eris_aod_slim_bgN-userdebug`.

$(call inherit-product, device/unihertz/lineage_gargoyle_slim_bgN.mk)

PRODUCT_NAME := lineage_eris_aod_slim_bgN
PRODUCT_DEVICE := gargoyle_slim
PRODUCT_BRAND := Unihertz
PRODUCT_MODEL := ERIS_AOD_SLIM

# Replace stock LineageOS Trebuchet with privileged ErisAodOS Shell
PRODUCT_PACKAGE_OVERRIDES += \
    TrebuchetQuickstep \
    Launcher3QuickStep \
    Launcher3

PRODUCT_PACKAGES += \
    ErisAodOS

# Framework overlay setting ErisAodOS as default system HOME component
DEVICE_PACKAGE_OVERLAYS += device/unihertz/eris_aod_slim/overlay

# Embed privileged permissions, init services, fixed Titan Slim keylayouts, flipperctl, and ERIS_RFID uhppote_bridge
PRODUCT_COPY_FILES += \
    device/unihertz/eris_aod_slim/init/init.eris_aod.rc:$(TARGET_COPY_OUT_SYSTEM)/etc/init/init.eris_aod.rc \
    device/unihertz/eris_aod_slim/prebuilt/privapp-permissions-com.erisaod.deck.os.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/privapp-permissions-com.erisaod.deck.os.xml \
    device/unihertz/eris_aod_slim/prebuilt/flipperctl.py:$(TARGET_COPY_OUT_SYSTEM)/bin/flipperctl.py \
    device/unihertz/eris_aod_slim/prebuilt/uhppote_bridge.py:$(TARGET_COPY_OUT_SYSTEM)/bin/uhppote_bridge.py

PRODUCT_SYSTEM_DEFAULT_PROPERTIES += \
    persist.eris_aod.edition=os \
    persist.eris_aod.device=gargoyle_slim \
    persist.eris_aod.keymap=daily \
    persist.sys.phh.mainkeys=1 \
    persist.bluetooth.system_audio_hal.enabled=true \
    persist.sys.overlay.devinputjack=true
