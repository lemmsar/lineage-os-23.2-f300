/*
 * Copyright (C) 2024 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

#include "Helpers.h"
#include <cstdlib>
#include <mutex>
#include <regex>
#include <vector>
using namespace android::hardware::radio;

/*
 * MCC and MNC of the registered network, from the numeric operator name (getOperator),
 * which keeps the digits of the MNC. The G2 family has one SIM slot.
 */
static std::mutex sPlmnLock;
static std::string sRegisteredMcc;
static std::string sRegisteredMnc;

static bool IsDigits(const std::string& s) {
    return !s.empty() && s.find_first_not_of("0123456789") == std::string::npos;
}

void SetRegisteredPlmn(const std::string& numeric) {
    std::lock_guard<std::mutex> lock(sPlmnLock);
    if ((numeric.length() == 5 || numeric.length() == 6) && IsDigits(numeric)) {
        sRegisteredMcc = numeric.substr(0, 3);
        sRegisteredMnc = numeric.substr(3);
    } else {
        sRegisteredMcc.clear();
        sRegisteredMnc.clear();
    }
}

/*
 * The qcril (RIL version 10) gives the MCC and MNC as integers, or not at all:
 * - in the registration states (strings, RIL < 15) libril finds no MCC/MNC for LTE voice
 *   registration and for data registrations with fewer than 13 strings, and leaves both
 *   empty;
 * - where it has them (cell info), libril turns the MNC 05 into "5", which telephony
 *   rejects ("invalid MNC format"), so CellIdentity has no PLMN.
 * Give the serving cell the registered PLMN when it has none, and write MNCs with the
 * digits of the registered MNC (else at least two digits).
 */
void FixPlmn(hidl_string& mcc, hidl_string& mnc, bool servingCell) {
    std::string registeredMcc, registeredMnc;
    {
        std::lock_guard<std::mutex> lock(sPlmnLock);
        registeredMcc = sRegisteredMcc;
        registeredMnc = sRegisteredMnc;
    }

    std::string cellMcc = mcc.c_str();
    std::string cellMnc = mnc.c_str();

    if (servingCell && !registeredMcc.empty() && (cellMcc.empty() || cellMcc == registeredMcc) &&
            (cellMnc.empty() || (IsDigits(cellMnc) &&
                    atoi(cellMnc.c_str()) == atoi(registeredMnc.c_str())))) {
        mcc = registeredMcc;
        mnc = registeredMnc;
        return;
    }

    if (!cellMcc.empty() && cellMcc == registeredMcc && IsDigits(cellMnc) &&
            atoi(cellMnc.c_str()) == atoi(registeredMnc.c_str())) {
        mnc = registeredMnc;
    } else if (cellMnc.length() == 1 && IsDigits(cellMnc)) {
        mnc = "0" + cellMnc;
    }
}

V1_4::SignalStrength Create1_4SignalStrength(const V1_0::SignalStrength& sigStrength){

    V1_4::SignalStrength newSigStrength = {};
    newSigStrength.gsm = sigStrength.gw;
    newSigStrength.cdma = sigStrength.cdma;
    newSigStrength.evdo = sigStrength.evdo;
    newSigStrength.lte = sigStrength.lte;

    newSigStrength.tdscdma.signalStrength = INT_MAX;
    newSigStrength.tdscdma.bitErrorRate = INT_MAX;
    newSigStrength.tdscdma.rscp = sigStrength.tdScdma.rscp != INT_MAX ?
        -sigStrength.tdScdma.rscp + 120 : INT_MAX;

    newSigStrength.wcdma.base.signalStrength = INT_MAX;
    newSigStrength.wcdma.base.bitErrorRate = INT_MAX;
    newSigStrength.wcdma.rscp = INT_MAX;
    newSigStrength.wcdma.ecno = INT_MAX;

    newSigStrength.nr.ssRsrp = INT_MAX;
    newSigStrength.nr.ssRsrq = INT_MAX;
    newSigStrength.nr.ssSinr = INT_MAX;
    newSigStrength.nr.csiRsrp = INT_MAX;
    newSigStrength.nr.csiRsrq = INT_MAX;
    newSigStrength.nr.csiSinr = INT_MAX;

    if (newSigStrength.lte.signalStrength == 99 && newSigStrength.gsm.signalStrength != 99) {
        newSigStrength.lte.signalStrength = INT_MAX;
        newSigStrength.lte.rsrq = INT_MAX;
        newSigStrength.lte.rssnr = INT_MAX;
        newSigStrength.lte.cqi = INT_MAX;
        newSigStrength.lte.timingAdvance = INT_MAX;
    }

    return newSigStrength;
}

V1_4::SignalStrength Create1_4SignalStrength(const V1_2::SignalStrength& sigStrength){

    V1_4::SignalStrength newSigStrength = {};
    newSigStrength.gsm = sigStrength.gsm;
    newSigStrength.cdma = sigStrength.cdma;
    newSigStrength.evdo = sigStrength.evdo;
    newSigStrength.lte = sigStrength.lte;
    newSigStrength.wcdma = sigStrength.wcdma;

    newSigStrength.tdscdma.signalStrength = INT_MAX;
    newSigStrength.tdscdma.bitErrorRate = INT_MAX;
    newSigStrength.tdscdma.rscp = sigStrength.tdScdma.rscp != INT_MAX ?
        -sigStrength.tdScdma.rscp + 120 : INT_MAX;

    newSigStrength.nr.ssRsrp = INT_MAX;
    newSigStrength.nr.ssRsrq = INT_MAX;
    newSigStrength.nr.ssSinr = INT_MAX;
    newSigStrength.nr.csiRsrp = INT_MAX;
    newSigStrength.nr.csiRsrq = INT_MAX;
    newSigStrength.nr.csiSinr = INT_MAX;

    return newSigStrength;
}

/*
 * The qcril is RIL version 10: its cell info records are RIL_CellInfo, whose GSM, WCDMA and
 * LTE cell identities end before the arfcn/bsic, uarfcn and earfcn fields of the v12
 * structs. libril reads every record as RIL_CellInfo_v12 (the same 72 bytes), so from
 * those fields on each value sits one field later than libril assumes: LTE earfcn holds
 * the signal strength (ASU), signalStrength the RSRP, rsrp the RSRQ, and so on. Take the
 * values from where they are and report the channel numbers as unknown.
 */
hidl_vec<V1_4::CellInfo> Create1_4CellInfoList(const hidl_vec<V1_0::CellInfo>& cellInfo) {
    hidl_vec<V1_4::CellInfo> newCI;
    newCI.resize(cellInfo.size());

    for(int x = 0; x < cellInfo.size(); ++x){
        newCI[x].isRegistered = cellInfo[x].registered;
        newCI[x].connectionStatus = (V1_2::CellConnectionStatus) INT_MAX;
        if(cellInfo[x].gsm.size() == 1){
            const V1_0::CellInfoGsm& legacy = cellInfo[x].gsm[0];
            V1_2::CellInfoGsm GsmInfo = {};
            GsmInfo.cellIdentityGsm.base = legacy.cellIdentityGsm;
            GsmInfo.cellIdentityGsm.base.arfcn = INT_MAX;
            GsmInfo.cellIdentityGsm.base.bsic = 0xFF;
            FixPlmn(GsmInfo.cellIdentityGsm.base.mcc, GsmInfo.cellIdentityGsm.base.mnc,
                    newCI[x].isRegistered);
            GsmInfo.signalStrengthGsm.signalStrength = legacy.cellIdentityGsm.arfcn;
            GsmInfo.signalStrengthGsm.bitErrorRate = legacy.cellIdentityGsm.bsic;
            GsmInfo.signalStrengthGsm.timingAdvance = INT_MAX;
            newCI[x].info.gsm(GsmInfo);
        }
        else if(cellInfo[x].cdma.size() == 1){
            V1_2::CellInfoCdma CdmaInfo = {};
            CdmaInfo.cellIdentityCdma.base = cellInfo[x].cdma[0].cellIdentityCdma;
            CdmaInfo.signalStrengthCdma = cellInfo[x].cdma[0].signalStrengthCdma;
            CdmaInfo.signalStrengthEvdo = cellInfo[x].cdma[0].signalStrengthEvdo;
            newCI[x].info.cdma(CdmaInfo);
        }
        else if(cellInfo[x].lte.size() == 1){
            const V1_0::CellInfoLte& legacy = cellInfo[x].lte[0];
            V1_4::CellInfoLte LteInfo = {};
            LteInfo.base.cellIdentityLte.base = legacy.cellIdentityLte;
            LteInfo.base.cellIdentityLte.base.earfcn = INT_MAX;
            LteInfo.base.cellIdentityLte.bandwidth = INT_MAX;
            FixPlmn(LteInfo.base.cellIdentityLte.base.mcc, LteInfo.base.cellIdentityLte.base.mnc,
                    newCI[x].isRegistered);
            LteInfo.cellConfig.isEndcAvailable = false;
            LteInfo.base.signalStrengthLte.signalStrength = legacy.cellIdentityLte.earfcn;
            LteInfo.base.signalStrengthLte.rsrp = legacy.signalStrengthLte.signalStrength;
            LteInfo.base.signalStrengthLte.rsrq = legacy.signalStrengthLte.rsrp;
            LteInfo.base.signalStrengthLte.rssnr = legacy.signalStrengthLte.rsrq;
            LteInfo.base.signalStrengthLte.cqi = legacy.signalStrengthLte.rssnr;
            LteInfo.base.signalStrengthLte.timingAdvance = legacy.signalStrengthLte.cqi;
            newCI[x].info.lte(LteInfo);
        }
        else if(cellInfo[x].wcdma.size() == 1){
            const V1_0::CellInfoWcdma& legacy = cellInfo[x].wcdma[0];
            V1_2::CellInfoWcdma WcdmaInfo = {};
            WcdmaInfo.cellIdentityWcdma.base = legacy.cellIdentityWcdma;
            WcdmaInfo.cellIdentityWcdma.base.uarfcn = INT_MAX;
            FixPlmn(WcdmaInfo.cellIdentityWcdma.base.mcc, WcdmaInfo.cellIdentityWcdma.base.mnc,
                    newCI[x].isRegistered);
            WcdmaInfo.signalStrengthWcdma.base.signalStrength = legacy.cellIdentityWcdma.uarfcn;
            WcdmaInfo.signalStrengthWcdma.base.bitErrorRate = legacy.signalStrengthWcdma.signalStrength;
            WcdmaInfo.signalStrengthWcdma.rscp = INT_MAX;
            WcdmaInfo.signalStrengthWcdma.ecno = INT_MAX;
            newCI[x].info.wcdma(WcdmaInfo);
        }
        else if(cellInfo[x].tdscdma.size() == 1){
            V1_2::CellInfoTdscdma TdscdmaInfo = {};
            TdscdmaInfo.cellIdentityTdscdma.base = cellInfo[x].tdscdma[0].cellIdentityTdscdma;
            TdscdmaInfo.cellIdentityTdscdma.uarfcn = INT_MAX;
            TdscdmaInfo.signalStrengthTdscdma.signalStrength = INT_MAX;
            TdscdmaInfo.signalStrengthTdscdma.bitErrorRate = INT_MAX;
            TdscdmaInfo.signalStrengthTdscdma.rscp = cellInfo[x].tdscdma[0].signalStrengthTdscdma.rscp != INT_MAX ?
                -cellInfo[x].tdscdma[0].signalStrengthTdscdma.rscp + 120 : INT_MAX;
            newCI[x].info.tdscdma(TdscdmaInfo);
        }
    }

    return newCI;
}

hidl_vec<V1_4::CellInfo> Create1_4CellInfoList(const hidl_vec<V1_2::CellInfo>& cellInfo) {
    hidl_vec<V1_4::CellInfo> newCI;
    newCI.resize(cellInfo.size());

    for(int x = 0; x < cellInfo.size(); ++x){
        newCI[x].isRegistered = cellInfo[x].registered;
        newCI[x].connectionStatus = cellInfo[x].connectionStatus;
        if(cellInfo[x].gsm.size() == 1)
            newCI[x].info.gsm(cellInfo[x].gsm[0]);

        else if(cellInfo[x].cdma.size() == 1)
            newCI[x].info.cdma(cellInfo[x].cdma[0]);

        else if(cellInfo[x].lte.size() == 1){
            V1_4::CellInfoLte LteInfo = {};
            LteInfo.base = cellInfo[x].lte[0];
            LteInfo.cellConfig.isEndcAvailable = false;
            newCI[x].info.lte(LteInfo);
        }
        else if(cellInfo[x].wcdma.size() == 1)
            newCI[x].info.wcdma(cellInfo[x].wcdma[0]);

        else if(cellInfo[x].tdscdma.size() == 1)
            newCI[x].info.tdscdma(cellInfo[x].tdscdma[0]);
    }

    return newCI;
}

hidl_vec<hidl_string> DelimitedStrToVec(std::string delimitedStr){
    std::regex rgx("\\s+");
    std::sregex_token_iterator iter(delimitedStr.begin(), delimitedStr.end(), rgx, -1);
    std::sregex_token_iterator end;

    std::vector<hidl_string> tokens;
    for ( ; iter != end; ++iter)
        tokens.push_back(hidl_string(*iter));

    return hidl_vec(tokens);
}

V1_4::SetupDataCallResult Create1_4SetupDataCallResult(const V1_0::SetupDataCallResult& dcResponse){
    V1_4::SetupDataCallResult newDCR = {};
    newDCR.cause = (V1_4::DataCallFailCause) dcResponse.status;
    newDCR.suggestedRetryTime = dcResponse.suggestedRetryTime;
    newDCR.cid = dcResponse.cid;
    newDCR.active = (V1_4::DataConnActiveStatus) dcResponse.active;
    newDCR.ifname = dcResponse.ifname;
    newDCR.mtu = dcResponse.mtu;
    newDCR.addresses = DelimitedStrToVec(dcResponse.addresses);
    newDCR.dnses = DelimitedStrToVec(dcResponse.dnses);
    newDCR.gateways = DelimitedStrToVec(dcResponse.gateways);
    newDCR.pcscf = DelimitedStrToVec(dcResponse.pcscf);
    if(dcResponse.type == std::string("IP"))
        newDCR.type= V1_4::PdpProtocolType::IP;
    else if(dcResponse.type == std::string("IPV6"))
        newDCR.type= V1_4::PdpProtocolType::IPV6;
    else if(dcResponse.type == std::string("IPV4V6"))
        newDCR.type= V1_4::PdpProtocolType::IPV4V6;
    else if(dcResponse.type == std::string("PPP"))
        newDCR.type= V1_4::PdpProtocolType::PPP;
    else if(dcResponse.type == std::string("NON-IP"))
        newDCR.type= V1_4::PdpProtocolType::NON_IP;
    else if(dcResponse.type == std::string("UNSTRUCTURED"))
        newDCR.type= V1_4::PdpProtocolType::UNSTRUCTURED;
    else
        newDCR.type= V1_4::PdpProtocolType::UNKNOWN;

    return newDCR;
}
