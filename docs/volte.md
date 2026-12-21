# VoLTE

VoLTE runs on PhhIms, an open-source IMS service that does IMS in an app, without the vendor IMS
stack. It is part of the build and on by default for SK Telecom (SKT, MCC/MNC 450/05) SIMs, the
only network this ROM configures.

## Status

| | |
|---|---|
| IMS registration | with sec-agree (IPsec) at the P-CSCF 172.28.109.141 ([below](#sk-telecom)); refreshed every 50 minutes on new security associations |
| Outgoing calls | over VoLTE: two-way audio |
| Incoming calls | over VoLTE, also after hours of idle, without keep-alives: two-way audio |
| SMS | over CS (SGs), both ways; SMS over IMS is off for SKT |
| A second call during a VoLTE call | a second outgoing call was refused by SKT in every test (603); the first call then resumes by itself |
| Hold and resume | works |
| VoLTE switch off | de-REGISTER; incoming calls then come over 3G |
| Emergency calls | CS only, by configuration |
| Video calling, Wi-Fi calling | not available |
| Other networks | not configured |

Untested: two connected outgoing calls, DTMF, Bluetooth audio in a VoLTE call, a registration kept
over days, roaming.

## PhhIms

`packages/apps/PhhIms`, branch `phhims` of this repository: the `hammerhead` branch of
[acroreiser/ims](https://github.com/acroreiser/ims) (a fork of
[phhusson/ims](https://github.com/phhusson/ims), the branch of the hammerhead port) at 4c8006cca3b4,
imported as one commit, and the f300 commits on top.

PhhIms (`me.phh.ims`, a privileged system app signed with the platform key) is an MMTEL
`ImsService`. It asks telephony for the IMS PDN, registers with SIP and IMS AKA (the SIM computes
the AKA answer through the RIL), and carries calls itself: SIP, AMR and AMR-WB over RTP, encoded
and decoded in the app, with audio through Android's VoIP path (`MODE_IN_COMMUNICATION`). Echo
cancellation (WebRTC AEC3) is built in but off unless `persist.phh.ims.webrtc_aec_delay_ms` is above
0. The rnnoise library is in the app but nothing calls it: the app does no noise suppression of its
own. Its git submodules are projects of
their own in `manifests/pinned.xml`, at the commits the gitlinks name: `app/jni/rnnoise`
(amikhasenko/rnnoise), `app/jni/webrtc-aec3` (ewan-xu/AEC3) and `app/jni/webrtc-aec3/base/abseil`
(abseil/abseil-cpp).

The f300 commits on `phhims`:

- a master switch, `persist.sys.phhims.enabled` (on by default), and telephony's
  `enableIms`/`disableIms`, so the VoLTE switch of the SIM starts and stops SIP;
- the User-Agent from CarrierConfig `ims.ims_user_agent_string`; `a=maxptime` and the AMR-WB
  `b=AS` from the carrier policy;
- ISIM identities and P-CSCFs: from telephony's ISIM records, else (carriers with
  `require_isim_identity`) read from the card, as the RIL can leave the ISIM application unready
  until an ISIM AUTHENTICATE wakes it, else the last ISIM identity seen for this SIM; the address
  type octet of the P-CSCF records is decoded and the names are resolved on the IMS network;
- the VoIP audio mode for every call;
- the serving LTE cell in `P-Access-Network-Info` of the REGISTER;
- SIP fixes: each UDP datagram parsed as one message, non-2xx final answers to our INVITEs
  acknowledged, unanswered REGISTERs and INVITEs resent over UDP (RFC 3261 timers A, B, E and F) and
  late copies of their answers skipped, stale reconnect retries dropped;
- a call on hold resumes by itself when the second call fails or the other side ends it;
- an answered call ends after 20 seconds without downlink RTP, while the call is not on hold and
  both sides offered sendrecv, as when the network releases it without a BYE that reaches the
  phone (the other side sends comfort noise in silence, every 160 ms on SKT); telephony gets it as
  a release by the other side;
- AMR in both RFC 4867 payload formats (bandwidth-efficient and octet-aligned), offered,
  received and sent;
- a P-CSCF from the carrier policy (`pcscf_address`) when the network gives none in PCO;
- sec-agree: periodic refreshes register again on new security associations (TS 33.203 wants
  new SPIs at each re-registration), and `udp_response_flow_policy=PROTECTED_CLIENT` also works
  with UDP control (answers to the P-CSCF's requests on the protected client flow);
- a de-REGISTER when IMS is switched off; ringing, waiting and connected calls are ended in
  telephony when the IMS connection drops, so the next call can be answered;
- no MMTEL SMS capability when the carrier policy turns SMS over IP off;
- `sys.phhims.volte_call` for the modem ([below](#device-side));
- the SKT carrier policy ([below](#sk-telecom)) and the [runtime switches](#runtime-switches).

## Device side

`device` branch: the `android.hardware.telephony.ims` feature, PhhIms with its privileged
permissions (including `SCHEDULE_EXACT_ALARM` for the REGISTER refresh alarm), a framework overlay
(`config_device_volte_available` true, no video or Wi-Fi calling, `config_use_voip_mode_for_ims`
true) and `CarrierConfigOverlayF300` (an entry for every carrier: SUPL port, LPP profile,
emergency calls over CS; and the SKT values). The g2-common RIL wrapper fills in the
MCC/MNC of the LTE cell, which `P-Access-Network-Info` needs.

`vss_volte_state` tells the modem whether a VoLTE call is active, as the stock firmware did: the
LG VSS QMI request 0x0609 with item `LGE_MODEM_INFO_SKT_VTCALL_STATE` (0x6002D), "1" or "0". PhhIms
sets `sys.phhims.volte_call` to 1 when the first call becomes active and to 0 when the last one
ends or IMS starts; init runs the helper on every change.

## SK Telecom

The SKT policy is in `app/src/main/res/xml/sip_carrier_policies.xml` of PhhIms (`mccmnc="450005"`),
the CarrierConfig values in `rro_overlays/CarrierConfigOverlay` of the device tree.

- **P-CSCF and sec-agree.** The network gives no P-CSCF in PCO on the IMS PDN: the modem does not
  ask for one (qcril writes the IMS data profile with "P-CSCF address using PCO" off). The ISIM
  P-CSCFs do not fit: mss.nate.com takes a registration in clear but never answers ESP, and it
  delivers incoming calls only right after the phone has sent on the registered flow;
  abc.sktelecom.com does not answer on the IMS PDN. The IPsec P-CSCF 172.28.109.141 accepts
  sec-agree (hmac-sha-1-96 and aes-cbc, its ports 5062 client and 5061 server) and delivers
  incoming calls without keep-alives. The policy sets `pcscf_address=172.28.109.141` and
  `ipsec_supported=true`.
- **Answers on the protected client flow.** This P-CSCF sends its requests (INVITE, BYE) from its
  client port to our server port, but takes our answers only on the protected client flow (our
  client port to its server port): `udp_response_flow_policy=PROTECTED_CLIENT`.
- **Re-registration on new security associations.** A refresh that repeats the `Security-Client`
  of the first registration is rejected (500 `ABSF-3/ARC:SPI DUPLICATED`). The periodic refresh
  registers again on new SAs; telephony keeps the registration meanwhile, and during a call the
  refresh waits for the end of the call.
- **A lost REGISTER.** PhhIms sends a REGISTER again when its answer is late (timer E: after 0.5,
  1.5, 3.5 seconds and then every 4), both the first, unprotected one and the one over IPsec. When
  nothing answers within 32 seconds (timer F), or two seconds after its sockets were closed, it
  retries with a growing delay from 30 seconds. With the answers to the first REGISTER dropped for
  1.5 seconds on the phone, a re-registration took 64 seconds before and 4 now. SKT answers the
  REGISTER over IPsec in about 0.56 seconds, so it often goes out a second time and gets two 200s;
  the second one is ignored.
- **Session timer of 900 seconds.** SKT puts `Session-Expires: 900` in the INVITEs of incoming
  calls. PhhIms answers it in the 200 OK (`refresher=uac` when the caller supports the timer), and
  the network then refreshes with an UPDATE every 450 seconds. Without that answer nobody refreshed
  and the network released incoming calls at 15 minutes, without a BYE to the phone.
- **Releases without a BYE.** When the network drops a call and no BYE reaches the phone, the
  downlink RTP stops; PhhIms ends the call 20 seconds later. A far end that sends no RTP at all for
  20 seconds during a live call (no comfort noise in silence) would also be cut; none was seen.
- **Registration of one hour** (`Expires: 3600`). PhhIms refreshes on a 50 minute alarm; the stock
  client's 600 s would lapse in between.
- **SMS over CS.** SKT answers a SIP MESSAGE with 500 and delivers incoming SMS over SGs:
  `enable_service_smsip=false`.
- **ISIM identity only.** SKT answers 403 to the identity derived from the IMSI; it needs the IMPI,
  IMPU and home domain of the ISIM (`require_isim_identity=true`). After a 403 there is no retry
  timer (`registration_403_pcscf_policy=PERMANENT_STOP`, as the stock profile).
- **TTA-VoLTE User-Agent.** SKT requires the User-Agent of the Korean TTA VoLTE profile:
  `TTA-VoLTE/3.0 LG-F300S/F300S20m Device-Type/Android_Phone SKT` (F300S20m is the stock software
  version of the build fingerprint), set through CarrierConfig `ims.ims_user_agent_string`.
- **Octet-aligned AMR.** The network uses octet-aligned AMR, also when the SDP says
  `octet-align=0`, and rejects offers with the bandwidth-efficient format only (488). PhhIms offers
  each codec in both formats (98 AMR-WB, 99 AMR-WB octet-aligned, 97 AMR, 96 AMR octet-aligned),
  reads both and sends the format the call uses.
- Also in the policy: UDP for SIP, no reg-event SUBSCRIBE, the LTE cell identity in
  `P-Access-Network-Info`, `a=maxptime:120` (TTA profile) and `b=AS:49` for AMR-WB (stock client).
- CarrierConfig: emergency calls not over IMS (on every carrier), the VoLTE switch shown, editable
  and on by default, no video or Wi-Fi calling, the SUPL server of the stock firmware
  ([gps.md](gps.md)).

## Turning VoLTE off

- **The SIM's VoLTE switch** (Settings > Network & internet > SIMs > the SIM > VoLTE): off sends a
  de-REGISTER, stops SIP and releases the IMS PDN (telephony calls `disableIms`); calls and SMS go
  over CS. On again registers. From the shell: `adb shell cmd phone ims disable -s 0` (`enable`
  to undo).
- **The whole IMS stack:** `persist.sys.phhims.enabled` set to 0 keeps the MMTEL feature
  unavailable, so telephony never uses PhhIms (no IMS PDN, no REGISTER, no refresh alarm). It is
  read when the service starts:

  ```sh
  adb root
  adb shell setprop persist.sys.phhims.enabled 0    # 1 to turn it on again
  adb reboot
  ```

## Runtime switches

System properties, set with `adb root` on this userdebug build. `enabled` is read when the service
starts (reboot after changing it); the others when SIP connects.

| Property | Default | Effect |
|---|---|---|
| `persist.sys.phhims.enabled` | on | master switch (above) |
| `persist.sys.phhims.ipsec` | policy | `0`: no sec-agree, `1`: sec-agree (overrides the carrier policy) |
| `persist.sys.phhims.pcscf` | unset | a numeric P-CSCF address to register with (overrides PCO, the policy's `pcscf_address` and the ISIM list) |
| `persist.sys.phhims.ipsec_debug` | 0 | `1`: the security associations, the AKA answer layout, key lengths, the headers of each REGISTER and of non-2xx answers to it; `2` also logs RES, CK and IK in full: test SIMs only |
| `persist.ims.pcscf_fallback` | unset | P-CSCF address or name (resolved on the IMS network) when neither the network nor the ISIM gives one |
| `persist.sys.phhims.uplink_gain_q8`, `persist.phh.ims.webrtc_aec_delay_ms`, `persist.phh.ims.webrtc_aec_strength_pct` | upstream | microphone gain; echo canceller delay (0, the default: the canceller is off) and strength |

Logs go to the radio buffer:

```sh
adb logcat -b radio -b main -s "PHH ImsService" "PHH MmTelFeature" "PHH SipHandler" \
  "PHH CarrierPolicy" "PHH CarrierPolicyXml" "PHH SipChallenge" RILJ
```

Policy values (`sip_carrier_policies.xml`, documented in PhhIms' `docs/carrier-policies.md`) are
built into the app: change them on the `phhims` branch, `m PhhIms`, then
`adb install -r out/target/product/f300/system/priv-app/PhhIms/PhhIms.apk` (same platform key) and
reboot.

## Known issues

- **The P-CSCF is fixed in the policy.** If SKT moves it, registration fails and calls and SMS go
  over CS until the policy is updated.
- **No IMS emergency calls.** Emergency calls go over CS on every carrier
  (`carrier_use_ims_first_for_emergency_bool=false`).
- **Long calls.** With sec-agree the 50 minute re-registration waits for the end of a call, so a
  call can outlast the one hour registration; whether SKT then releases the call is untested.
- **No SRVCC.** A VoLTE call is not handed over to 3G: it drops when the phone leaves LTE.
- The media is plain RTP (`RTP/AVP`), as usual for VoLTE; SIP is protected by IPsec.
- PhhIms refreshes the registration every 50 minutes whatever expiry the network grants.
- This ROM configures only SKT. On other networks PhhIms falls back to its generic profile, and
  whether telephony enables IMS there depends on the carrier's own CarrierConfig.
