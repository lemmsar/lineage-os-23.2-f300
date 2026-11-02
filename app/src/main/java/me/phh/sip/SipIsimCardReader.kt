// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import android.os.SystemProperties
import android.telephony.IccOpenLogicalChannelResponse
import android.telephony.Rlog
import android.telephony.TelephonyManager

/**
 * Reads the ISIM identity files straight from the card, for when telephony has
 * not loaded the ISIM records.
 *
 * Telephony only loads EF_IMPI/EF_DOMAIN/EF_IMPU/EF_PCSCF once the ISIM
 * application is READY in the card status. Some RILs (the LG F300 qcril) leave
 * the ISIM application in DETECTED, so the records never load. This opens a
 * logical channel on the ISIM application, SELECTs each EF (TS 31.103 4.2) and
 * READs it, then closes the channel.
 *
 * The ISIM AID is taken from persist.sys.phhims.isim_aid when set, else the
 * partial AID A0000000871004 (RID + ISIM application code), which a UICC
 * resolves to its ISIM.
 */
internal object SipIsimCardReader {
    const val PROP_ISIM_AID = "persist.sys.phhims.isim_aid"
    private const val PARTIAL_ISIM_AID = "A0000000871004"

    private const val EF_IMPI = 0x6F02
    private const val EF_DOMAIN = 0x6F03
    private const val EF_IMPU = 0x6F04
    private const val EF_PCSCF = 0x6F09

    private const val INS_SELECT = 0xA4
    private const val INS_READ_BINARY = 0xB0
    private const val INS_READ_RECORD = 0xB2
    private const val INS_GET_RESPONSE = 0xC0

    data class Records(
        val impi: String?,
        val domain: String?,
        val impus: List<String>,
        val pcscfs: List<String>,
    )

    private class ApduResult(val data: ByteArray, val sw1: Int, val sw2: Int) {
        val ok: Boolean get() = sw1 == 0x90 && sw2 == 0x00
        val sw: String get() = "%02X%02X".format(sw1, sw2)
    }

    private class FileInfo(val size: Int, val recordLength: Int, val records: Int)

    fun read(tag: String, telephonyManager: TelephonyManager): Records? {
        val aid = SystemProperties.get(PROP_ISIM_AID, "").trim().ifEmpty { PARTIAL_ISIM_AID }
        val open: IccOpenLogicalChannelResponse? = try {
            telephonyManager.iccOpenLogicalChannel(aid, 0x00)
        } catch (t: Throwable) {
            Rlog.w(tag, "ISIM card read: opening a logical channel to $aid failed", t)
            return null
        }
        val channel = open?.channel ?: IccOpenLogicalChannelResponse.INVALID_CHANNEL
        if (open == null ||
            open.status != IccOpenLogicalChannelResponse.STATUS_NO_ERROR ||
            channel == IccOpenLogicalChannelResponse.INVALID_CHANNEL
        ) {
            Rlog.w(tag, "ISIM card read: no logical channel to $aid: status=${open?.status}")
            return null
        }

        Rlog.i(tag, "ISIM card read: logical channel $channel open on $aid")
        try {
            val cla = classByte(channel)
            val impi = readTransparent(tag, telephonyManager, channel, cla, EF_IMPI, "EF_IMPI")
                ?.let(::tlvValue)?.let(::utf8)
            val domain = readTransparent(tag, telephonyManager, channel, cla, EF_DOMAIN, "EF_DOMAIN")
                ?.let(::tlvValue)?.let(::utf8)
            val impus = readLinearFixed(tag, telephonyManager, channel, cla, EF_IMPU, "EF_IMPU")
                .mapNotNull(::tlvValue)
                .map(::utf8)
            val pcscfs = readLinearFixed(tag, telephonyManager, channel, cla, EF_PCSCF, "EF_PCSCF")
                .mapNotNull(::tlvValue)
                // Same string shape as telephony's IsimUiccRecords: address type octet in front.
                .map { value -> String(CharArray(value.size) { (value[it].toInt() and 0xff).toChar() }) }
            Rlog.i(
                tag,
                "ISIM card read: impi=${impi != null} domain=$domain impus=${impus.size} " +
                    "pcscfs=${pcscfs.size}",
            )
            return Records(impi = impi, domain = domain, impus = impus, pcscfs = pcscfs)
        } catch (t: Throwable) {
            Rlog.w(tag, "ISIM card read failed on channel $channel", t)
            return null
        } finally {
            try {
                telephonyManager.iccCloseLogicalChannel(channel)
            } catch (t: Throwable) {
                Rlog.w(tag, "ISIM card read: closing logical channel $channel failed", t)
            }
        }
    }

    // ISO 7816-4 interindustry class byte with the logical channel number.
    private fun classByte(channel: Int): Int =
        if (channel in 1..3) channel else 0x40 or ((channel - 4) and 0x0f)

    private fun transmit(
        telephonyManager: TelephonyManager,
        channel: Int,
        cla: Int,
        ins: Int,
        p1: Int,
        p2: Int,
        p3: Int,
        data: String,
    ): ApduResult {
        var response = parse(
            telephonyManager.iccTransmitApduLogicalChannel(channel, cla, ins, p1, p2, p3, data),
        )
        if (response.sw1 == 0x6C) {
            // Wrong Le: repeat with the length the card asks for.
            response = parse(
                telephonyManager.iccTransmitApduLogicalChannel(
                    channel, cla, ins, p1, p2, response.sw2, data,
                ),
            )
        }
        var collected = response.data
        var getResponses = 0
        while (response.sw1 == 0x61 && getResponses++ < 8) {
            response = parse(
                telephonyManager.iccTransmitApduLogicalChannel(
                    channel, cla, INS_GET_RESPONSE, 0, 0, response.sw2, "",
                ),
            )
            collected += response.data
        }
        return ApduResult(collected, response.sw1, response.sw2)
    }

    private fun parse(hex: String?): ApduResult {
        val clean = hex.orEmpty().trim()
        if (clean.length < 4 || clean.length % 2 != 0) return ApduResult(ByteArray(0), 0x6F, 0x00)
        val bytes = ByteArray(clean.length / 2) {
            clean.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
        return ApduResult(
            bytes.copyOfRange(0, bytes.size - 2),
            bytes[bytes.size - 2].toInt() and 0xff,
            bytes[bytes.size - 1].toInt() and 0xff,
        )
    }

    private fun select(
        tag: String,
        telephonyManager: TelephonyManager,
        channel: Int,
        cla: Int,
        fid: Int,
        name: String,
    ): FileInfo? {
        val result = transmit(
            telephonyManager, channel, cla, INS_SELECT, 0x00, 0x04, 0x02, "%04X".format(fid),
        )
        if (!result.ok) {
            Rlog.w(tag, "ISIM card read: SELECT $name: SW ${result.sw}")
            return null
        }
        return parseFcp(result.data).also {
            if (it == null) Rlog.w(tag, "ISIM card read: SELECT $name: no usable FCP")
        }
    }

    /*
     * FCP template (TS 102 221 11.1.1.3): 0x82 file descriptor (byte 0 structure,
     * bytes 2-3 record length, byte 4 number of records), 0x80 file size.
     */
    private fun parseFcp(fcp: ByteArray): FileInfo? {
        if (fcp.size < 2 || (fcp[0].toInt() and 0xff) != 0x62) return null
        var size = -1
        var recordLength = 0
        var records = 0
        var i = 2
        while (i + 1 < fcp.size) {
            val t = fcp[i].toInt() and 0xff
            val l = fcp[i + 1].toInt() and 0xff
            val v = i + 2
            if (v + l > fcp.size) break
            when (t) {
                0x80 -> if (l >= 2) {
                    size = ((fcp[v].toInt() and 0xff) shl 8) or (fcp[v + 1].toInt() and 0xff)
                }
                0x82 -> if (l >= 5) {
                    recordLength = ((fcp[v + 2].toInt() and 0xff) shl 8) or
                        (fcp[v + 3].toInt() and 0xff)
                    records = fcp[v + 4].toInt() and 0xff
                }
            }
            i = v + l
        }
        return FileInfo(size = size, recordLength = recordLength, records = records)
    }

    private fun readTransparent(
        tag: String,
        telephonyManager: TelephonyManager,
        channel: Int,
        cla: Int,
        fid: Int,
        name: String,
    ): ByteArray? {
        val info = select(tag, telephonyManager, channel, cla, fid, name) ?: return null
        val length = if (info.size in 1..255) info.size else 0
        val result = transmit(
            telephonyManager, channel, cla, INS_READ_BINARY, 0x00, 0x00, length, "",
        )
        if (!result.ok) {
            Rlog.w(tag, "ISIM card read: READ BINARY $name: SW ${result.sw}")
            return null
        }
        return result.data
    }

    private fun readLinearFixed(
        tag: String,
        telephonyManager: TelephonyManager,
        channel: Int,
        cla: Int,
        fid: Int,
        name: String,
    ): List<ByteArray> {
        val info = select(tag, telephonyManager, channel, cla, fid, name) ?: return emptyList()
        if (info.recordLength !in 1..255 || info.records <= 0) {
            Rlog.w(tag, "ISIM card read: $name is not a linear fixed EF")
            return emptyList()
        }
        return (1..info.records).mapNotNull { record ->
            val result = transmit(
                telephonyManager, channel, cla, INS_READ_RECORD, record, 0x04,
                info.recordLength, "",
            )
            if (result.ok) {
                result.data
            } else {
                Rlog.w(tag, "ISIM card read: READ RECORD $name #$record: SW ${result.sw}")
                null
            }
        }
    }

    // Value of the first 0x80 TLV of a record (TS 31.103 4.2.2/4.2.3/4.2.4/4.2.8).
    private fun tlvValue(record: ByteArray): ByteArray? {
        if (record.size < 2 || (record[0].toInt() and 0xff) != 0x80) return null
        var length = record[1].toInt() and 0xff
        var start = 2
        if (length == 0x81 && record.size >= 3) {
            length = record[2].toInt() and 0xff
            start = 3
        }
        if (length == 0 || start + length > record.size) return null
        return record.copyOfRange(start, start + length)
    }

    private fun utf8(value: ByteArray): String = String(value, Charsets.UTF_8)
}
