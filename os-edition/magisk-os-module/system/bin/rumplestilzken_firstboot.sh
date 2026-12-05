#!/system/bin/sh

# Wait until Settings provider is ready
tries=0
while [ "$(settings get global device_provisioned 2>/dev/null)" = "" ] && [ $tries -lt 30 ]; do
    sleep 2
    tries=$((tries + 1))
done

# Always ensure persistent hardware properties are set via setprop (not settings put system)
# VoLTE / IMS
setprop persist.dbg.ims_volte_enable 1
setprop persist.dbg.volte_avail_ovr 1
setprop persist.dbg.vt_avail_ovr 0
setprop persist.dbg.wfc_avail_ovr 1
setprop persist.radio.rat_on combine
setprop persist.radio.data_ltd_sys_ind 1
setprop persist.radio.data_con_rprt 1
setprop persist.radio.calls.on.ims 1
setprop persist.vendor.mtk.volte.enable 3
setprop persist.vendor.mims_support 2
setprop persist.vendor.ims_support 1
setprop persist.vendor.volte_support 1
setprop persist.vendor.vilte_support 0
setprop persist.vendor.mtk.vilte.enable 0
setprop persist.vendor.viwifi_support 0
setprop persist.vendor.mtk.viwifi.enable 0

# MediaTek Bluetooth workarounds & Android 13 System-Wide BT Audio HAL
setprop persist.sys.bt.unsupport.features 00000000
setprop persist.sys.bt.unsupport.states 00000000
setprop persist.sys.bt.unsupport.stdfeatures 000001
setprop persist.bluetooth.system_audio_hal.enabled true
setprop persist.sys.phh.disable_a2dp_offload 1

# Headphone / USB-C Audio Jack detection
setprop persist.sys.overlay.devinputjack true

# Assign primary radio capability dynamically (Slot 2 only if Slot 1 is empty and Slot 2 has a SIM; default Slot 1)
sim_state="$(getprop gsm.sim.state 2>/dev/null)"
primary_slot=1
case "$sim_state" in
    ABSENT,READY|ABSENT,LOADED|ABSENT,PIN_REQUIRED|ABSENT,PUK_REQUIRED|ABSENT,NETWORK_LOCKED)
        primary_slot=2
        ;;
esac
setprop persist.vendor.radio.simswitch "$primary_slot"
setprop persist.vendor.radio.c_capability_slot "$primary_slot"
if [ "$(getprop sys.boot_completed)" = "1" ]; then
    settings put global mobile_data 1
    settings put global mobile_data1 1
    settings put global mobile_data2 1
    settings put global mobile_data_always_on 1
    settings put global preferred_network_mode 9,9
    settings put global preferred_network_mode1 9
    settings put global preferred_network_mode2 9
fi

rumplestilzken_settings_enabled="$(settings get global persist.rumplestilzken.settings 2>/dev/null)"
if [ "$rumplestilzken_settings_enabled" = "true" ]; then
    echo "rumplestilzken.settings exist" > /dev/kmsg 2>/dev/null
    exit 0
fi

echo "writing rumplestilzken.settings" > /dev/kmsg 2>/dev/null

# Allow networking & keep mobile data ready for fast fallback/LTE connectivity
settings put global restricted_networking_mode 0
settings put global mobile_data_always_on 1

# Display & Navigation defaults for Titan Slim
settings put system screen_off_timeout 600000
settings put system display_density_forced 320
settings put system navigation_mode 2
settings put system --lineage navigation_bar_hint 0
setprop persist.sys.phh.mainkeys 1
settings put secure show_ime_with_hard_keyboard 1

# Enable Kika physical keyboard IME on first setup
pm enable com.iqqijni.bbkeyboard 2>/dev/null
ime enable com.iqqijni.bbkeyboard/.keyboard_service.view.HDKeyboardService 2>/dev/null
ime set com.iqqijni.bbkeyboard/.keyboard_service.view.HDKeyboardService 2>/dev/null

settings put global persist.rumplestilzken.settings true
