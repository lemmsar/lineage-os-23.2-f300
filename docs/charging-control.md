# Charging control

Keeps a permanently plugged-in phone at a set level with LineageOS's own charging control:
Settings > Battery > Charging control (automatic schedule, custom schedule or a charge limit).

## How

- `vendor.lineage.health-service.default` (hardware/lineage/interfaces/health) pauses and resumes
  charging through `/sys/devices/qpnp-charger-14/at_charge` (`0` pauses, `1` charges). On 23.2 the
  HAL reads soong config variables instead of the `TARGET_HEALTH_CHARGING_CONTROL_*` board
  variables (`device/lge/f300/BoardConfig.mk`):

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
- Reading `at_charge` returns the charge type; at 100 % the HAL sees charging as already stopped and
  does not write.

## Kernel (`drivers/power/qpnp-charger.c`, unchanged from 21.0)

1. While charging is held, the chg-gone interrupt is ignored. With the charge paused the PMIC raises
   it every second, and LG's handler would force the phone onto the battery (CHG_CTRL `0x41`).
2. The charge pause is cleared at probe, so a pause does not carry into the next boot or another ROM.
3. Status is NOT_CHARGING while charging is paused or disabled; `at_charge` writes notify userspace.
4. thermal-engine (an LG G2 binary) writes its charge-current mitigation to the SMB349 module
   parameter; qpnp-charger exposes that parameter and feeds the same limit.

## Checks

```sh
adb root
adb shell cat /sys/devices/qpnp-charger-14/at_charge          # 0 while holding
adb shell cat /sys/class/power_supply/battery/current_now     # near 0 while holding; negative = charging
adb shell 'dmesg | grep -E "\[Diag\] (stop|start) charging"'  # the HAL's writes
