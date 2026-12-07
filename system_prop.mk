# System properties that every G2 device shares; g2.mk includes this file.

# Audio
PRODUCT_PROPERTY_OVERRIDES += \
    af.fast_track_multiplier=1 \
    vendor.audio_hal.period_size=192 \
    vendor.voice.path.for.pcm.voip=true \
    ro.config.vc_call_vol_steps=12

PRODUCT_PROPERTY_OVERRIDES += \
    persist.vendor.audio.fluence.audiorec=false \
    persist.vendor.audio.fluence.speaker=false \
    persist.vendor.audio.fluence.voicecall=true \
    persist.vendor.audio.fluence.voicerec=false \
    ro.vendor.audio.sdk.fluencetype=fluence

# The Bluetooth audio provider the audio service loads registers with servicemanager
PRODUCT_PROPERTY_OVERRIDES += \
    ro.vendor.audio.service.vndbinder=false

# Compress offload playback is off: it does not work.
PRODUCT_PROPERTY_OVERRIDES += \
    audio.offload.disable=true \
    audio.offload.buffer.size.kb=32 \
    audio.offload.gapless.enabled=true \
    audio.offload.video=true

# Bluetooth
PRODUCT_PROPERTY_OVERRIDES += \
    ro.bt.bdaddr_path=/data/misc/bluetooth/bdaddr

PRODUCT_PROPERTY_OVERRIDES += \
    bluetooth.profile.a2dp.source.enabled=true \
    bluetooth.profile.avrcp.target.enabled=true \
    bluetooth.profile.gatt.enabled=true \
    bluetooth.profile.hfp.ag.enabled=true \
    bluetooth.profile.hid.device.enabled=true \
    bluetooth.profile.hid.host.enabled=true \
    bluetooth.profile.map.server.enabled=true \
    bluetooth.profile.opp.enabled=true \
    bluetooth.profile.pan.nap.enabled=true \
    bluetooth.profile.pan.panu.enabled=true \
    bluetooth.profile.pbap.server.enabled=true

# The SoC has no A2DP offload.
PRODUCT_SYSTEM_PROPERTIES += \
    persist.bluetooth.a2dp_offload.disabled=true \
    ro.bluetooth.a2dp_offload.supported=false

# Dalvik heap
PRODUCT_PROPERTY_OVERRIDES += \
    dalvik.vm.heapstartsize=16m \
    dalvik.vm.heapgrowthlimit=192m \
    dalvik.vm.heapsize=512m \
    dalvik.vm.heaptargetutilization=0.75 \
    dalvik.vm.heapminfree=2m \
    dalvik.vm.heapmaxfree=8m

# Display
PRODUCT_PROPERTY_OVERRIDES += \
    persist.hwc.mdpcomp.enable=true \
    ro.opengles.version=196608 \
    debug.hwui.use_buffer_age=false \
    debug.sf.disable_backpressure=1 \
    debug.renderengine.backend=threaded \
    ro.surface_flinger.supports_background_blur=0

# EGL driver of the blobs; the Adreno 330 has no Vulkan driver.
PRODUCT_SYSTEM_PROPERTIES += \
    ro.hardware.egl=adreno \
    ro.vulkan.stub_incompatible_driver=true

# Graphics memory: free buffer slots as soon as a layer gets a new buffer
# (https://source.android.com/docs/core/graphics/reduce-consumption)
PRODUCT_PROPERTY_OVERRIDES += \
    ro.surface_flinger.clear_slots_with_set_layer_buffer=true

# DRM
PRODUCT_PROPERTY_OVERRIDES += \
    drm.service.enabled=true

# Fastbootd
PRODUCT_PROPERTY_OVERRIDES += \
    ro.fastbootd.available=true

# Kernel: netd and the BPF loaders require kernel 5.4; the kernel carries the eBPF backport
# they use.
PRODUCT_SYSTEM_PROPERTIES += \
    ro.bpf.kver_override=5.4.300

# Media codecs
PRODUCT_PROPERTY_OVERRIDES += \
    debug.stagefright.omx_default_rank.sw-audio=1 \
    debug.stagefright.omx_default_rank=0

# NFC (system properties: vendor_init may not set nfc_prop)
PRODUCT_SYSTEM_PROPERTIES += \
    nfc.app_log_level=2 \
    nfc.enable_protocol_log=0

# Perf client library that the power HAL loads for hint sessions
PRODUCT_PROPERTY_OVERRIDES += \
    ro.vendor.extension_library=/vendor/lib/libqti-perfd-client.so

# QMI
PRODUCT_PROPERTY_OVERRIDES += \
    persist.data.netmgrd.qos.enable=false \
    persist.data.qmi.adb_logmask=0 \
    persist.qcril.disable_retry=true \
    vendor.rild.libpath=/vendor/lib/libril-qc-qmi-1.so

# Radio (system properties: vendor_init may not set radio_prop; rild still reads them)
PRODUCT_SYSTEM_PROPERTIES += \
    persist.radio.apm_sim_not_pwdn=1 \
    ril.subscription.types=NV,RUIM

# Sensors
PRODUCT_PROPERTY_OVERRIDES += \
    ro.qti.sdk.sensors.gestures=true \
    ro.qti.sensors.amd=true \
    ro.qti.sensors.game_rv=true \
    ro.qti.sensors.georv=true \
    ro.qti.sensors.pam=true \
    ro.qti.sensors.pedometer=true \
    ro.qti.sensors.rmd=true \
    ro.qti.sensors.smd=true \
    ro.qti.sensors.step_counter=true \
    ro.qti.sensors.step_detector=true \
    ro.qti.sensors.tilt_detector=true \
    ro.qti.sensors.cmc=false \
    ro.qti.sensors.facing=false \
    ro.qti.sensors.gtap=false \
    ro.qti.sensors.tap=false \
    ro.qti.sensors.tilt=false \
    ro.qti.sensors.vmd=false \
    ro.qti.sensors.wu=false

# Sensor log levels: errors only
PRODUCT_PROPERTY_OVERRIDES += \
    debug.qualcomm.sns.daemon=e \
    debug.qualcomm.sns.libsensor1=e

# System properties: vendor_init may not set persist_debug_prop; the HALs can read it.
PRODUCT_SYSTEM_PROPERTIES += \
    persist.debug.sensors.hal=e \
    persist.debug.ar.hal=e

# Subsystem restart: init.g2.rc writes this to the enable_debug parameter of subsystem_restart.
PRODUCT_PROPERTY_OVERRIDES += \
    persist.sys.ssr.enable_debug=0

# Vendor security patch level
PRODUCT_PROPERTY_OVERRIDES += \
    ro.lineage.build.vendor_security_patch=2015-12-01

# USB
ifneq ($(TARGET_BUILD_VARIANT),user)
PRODUCT_SYSTEM_PROPERTIES += \
    persist.sys.usb.config=adb
endif

# Wifi: init.g2.rc enlarges the TCP receive window when ro.data.large_tcp_window_size is true.
PRODUCT_PROPERTY_OVERRIDES += \
    ro.data.large_tcp_window_size=true \
    wifi.interface=wlan0
