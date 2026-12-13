# Charging control

Keeps a permanently plugged-in phone at a set level with LineageOS's own charging control:
Settings > Battery > Charging control (automatic schedule, custom schedule or a charge limit).

## How

- `vendor.lineage.health-service.default` (hardware/lineage/interfaces/health) pauses and resumes
  charging through `/sys/devices/qpnp-charger-14/at_charge` (`0` pauses, `1` charges). The HAL
  reads soong config variables, not the older `TARGET_HEALTH_CHARGING_CONTROL_*` board variables
  (`device/lge/g2-common/BoardConfigCommon.mk`):

  ```make
  $(call soong_config_set,lineage_health,charging_control_charging_path,/sys/devices/qpnp-charger-14/at_charge)
  $(call soong_config_set,lineage_health,charging_control_charging_enabled,1)
  $(call soong_config_set,lineage_health,charging_control_charging_disabled,0)
  $(call soong_config_set_bool,lineage_health,charging_control_supports_bypass,true)
  ```

- hardware/lineage/interfaces needs one fix for 32-bit builds (`patches/hardware/lineage/interfaces`:
  the fast charge modes are printed with `PRId64`).
- A paused charger keeps powering the phone (bypass): PMIC CHG_CTRL reads `0xC0` (CHG_EN + CHG_PAUSE)
  and the battery current stays near zero.
- `at_charge` is labelled `sysfs_charging_control`; init (`init.g2.rc`) hands it to `system`, and the
  health HAL domain may read and write it.
- Reading `at_charge` returns `0` while charging is paused and `1` otherwise. The HAL reads it back
  and writes only a different value, so it resumes charging below the limit while plugged in.

## Kernel (`drivers/power/qpnp-charger.c`)

1. chg-gone, the PMIC's charger-gone interrupt, is checked while charging is held too: the handler
   runs the phone on the battery for a second (CHG_CTRL `0x41`), and a charger without power then
   drops usbin. A charger that loses power with the cable attached (a car charger after the engine
   stops) raises chg-gone once and otherwise stays "present", with the phone awake on the battery.
   While charging is held the check runs at most once a minute, because chg-gone has repeated every
   second on a held charger that stayed present.
2. The charge pause is cleared at probe, so a pause does not carry into the next boot or another ROM.
3. Status is NOT_CHARGING while charging is paused or disabled; `at_charge` writes notify userspace.
   The limit and the hold for a hot or cold battery are separate reasons: charging runs only when
   neither is set, and one ending does not lift the other. `at_charge` reads back the limit's
   request, not the temperature hold.
4. thermal-engine (an LG G2 binary) writes its charge-current mitigation to the SMB349 module
   parameter; qpnp-charger exposes that parameter and feeds the same limit.

## Checks

```sh
adb root
adb shell cat /sys/devices/qpnp-charger-14/at_charge          # 0 while holding
adb shell cat /sys/class/power_supply/battery/current_now     # near 0 while holding; negative = charging
adb shell 'dmesg | grep -E "\[Diag\] (stop|start) charging"'  # the HAL's writes
adb shell 'dmesg | grep -E "chg_gone|usbin-valid"'            # charger loss
