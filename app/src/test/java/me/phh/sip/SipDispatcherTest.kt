// SPDX-License-Identifier: GPL-2.0
package me.phh.sip

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Test

class SipDispatcherTest {
    private fun response(callId: String, cseq: String): SipResponse = SipResponse(
        statusCode = 200,
        statusString = "OK",
        headersParam = mapOf(
            "call-id" to listOf(callId),
            "cseq" to listOf(cseq),
        ),
        autofill = false,
    )

    @Test
    fun `completed callback does not remove replacement`() {
        val dispatcher = SipDispatcher("test", userAgent = { "test UA" })
        var replacementCalled = false
        dispatcher.setResponseCallback("dialog") {
            dispatcher.setResponseCallback("dialog") {
                replacementCalled = true
                true
            }
            true
        }

        dispatcher.handleResponse(response("dialog", "1 OPTIONS"))
        dispatcher.handleResponse(response("dialog", "2 OPTIONS"))

        require(replacementCalled)
    }

    @Test
    fun `transaction callback requires exact cseq and method`() {
        val dispatcher = SipDispatcher("test", userAgent = { "test UA" })
        var fallbackCalls = 0
        var transactionCalls = 0
        dispatcher.setResponseCallback("dialog") {
            fallbackCalls++
            false
        }
        dispatcher.setResponseCallback("dialog", 7, SipMethod.INVITE) {
            transactionCalls++
            true
        }

        dispatcher.handleResponse(response("dialog", "6 INVITE"))
        dispatcher.handleResponse(response("dialog", "7 UPDATE"))
        dispatcher.handleResponse(response("dialog", "7 INVITE"))

        require(fallbackCalls == 2)
        require(transactionCalls == 1)
    }

    @Test
    fun `response hook sees responses without a callback`() {
        val seen = mutableListOf<Int>()
        val dispatcher = SipDispatcher("test", userAgent = { "test UA" }, onResponse = { seen += it.statusCode })

        require(dispatcher.handleResponse(response("gone", "2 INVITE")))
        require(seen == listOf(200))
    }

    @Test
    fun `closed transport drops only its request writers`() {
        val dispatcher = SipDispatcher("test", userAgent = { "test UA" })
        val firstWriter = ByteArrayOutputStream()
        val secondWriter = ByteArrayOutputStream()
        val firstRequest = "OPTIONS sip:test@example.test SIP/2.0\r\n" +
            "Call-ID: first\r\nCSeq: 1 OPTIONS\r\nContent-Length: 0\r\n\r\n"
        val secondRequest = "OPTIONS sip:test@example.test SIP/2.0\r\n" +
            "Call-ID: second\r\nCSeq: 2 OPTIONS\r\nContent-Length: 0\r\n\r\n"

        dispatcher.parseMessage(
            ByteArrayInputStream(firstRequest.toByteArray()).sipReader(),
            firstWriter,
        )
        dispatcher.parseMessage(
            ByteArrayInputStream(secondRequest.toByteArray()).sipReader(),
            secondWriter,
        )
        dispatcher.removeWritersFor(firstWriter)

        require(!dispatcher.hasWriterForCallId("first"))
        require(dispatcher.hasWriterForCallId("second"))
    }

    @Test
    fun `automatic replies carry the User-Agent of their dispatcher`() {
        val request = "OPTIONS sip:test@example.test SIP/2.0\r\n" +
            "Call-ID: ua\r\nCSeq: 1 OPTIONS\r\nContent-Length: 0\r\n\r\n"
        val replies = listOf("UA one", "UA two").map { userAgent ->
            ByteArrayOutputStream().also { writer ->
                SipDispatcher("test", userAgent = { userAgent }).parseMessage(
                    ByteArrayInputStream(request.toByteArray()).sipReader(),
                    writer,
                )
            }.toString(Charsets.US_ASCII.name())
        }

        require(replies[0].startsWith("SIP/2.0 200 OK\r\n"))
        require(replies[0].contains("\r\nUser-Agent: UA one\r\n"))
        require(replies[1].contains("\r\nUser-Agent: UA two\r\n"))
    }
}
