package com.cangjievoice.ime.currency

import java.io.InputStream
import java.io.StringReader
import java.math.BigDecimal
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

internal const val ECB_DAILY = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml"

internal object EcbDaily {
    const val MAX_BYTES = 16 * 1024
    private const val GESMES = "http://www.gesmes.org/xml/2002-08-01"
    private const val ECB = "http://www.ecb.int/vocabulary/2002-08-01/eurofxref"

    fun read(stream: InputStream, started: Long = System.nanoTime()): String {
        val bytes = ByteArray(MAX_BYTES + 1)
        var size = 0
        while (true) {
            check(System.nanoTime() - started < 9_000_000_000L)
            val n = stream.read(bytes, size, bytes.size - size)
            if (n < 0) break
            require(n > 0 && size + n <= MAX_BYTES)
            size += n
        }
        return String(bytes, 0, size, Charsets.UTF_8)
    }

    fun parse(xml: String, previous: RateTable, today: String = RateTable.utcToday()): RateTable {
        // A fixed character stream avoids XML encoding autodetection. The ECB feed uses
        // plain ASCII, with no DTD, CDATA, comments, references or external entities.
        require(xml.length in 1..MAX_BYTES && "<!" !in xml && '&' !in xml)
        require(xml.all { it in ' '..'~' || it in "\r\n\t" })
        val handler = RatesHandler()
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
        }
        factory.newSAXParser().parse(InputSource(StringReader(xml)), handler)
        require(handler.date in previous.date..today)
        return RateTable(handler.date, handler.rates.toMap())
    }

    private class RatesHandler : DefaultHandler() {
        var date = ""
        val rates = mutableMapOf("EUR" to BigDecimal.ONE)
        private val seen = mutableSetOf<String>()
        private val stack = mutableListOf<String>()

        override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
            error("External resources are forbidden")

        override fun startElement(uri: String, name: String, qName: String, attrs: Attributes) {
            val parent = stack.lastOrNull()
            when {
                parent == null -> require(uri == GESMES && name == "Envelope")
                parent == "Envelope" && uri == GESMES -> require(name == "subject" || name == "Sender")
                parent == "Sender" -> require(uri == GESMES && name == "name")
                parent == "Envelope" -> require(uri == ECB && name == "Cube" && attrs.length == 0 && date.isEmpty())
                parent == "Cube" && stack.size == 2 -> {
                    require(uri == ECB && name == "Cube" && attrs.length == 1 && date.isEmpty())
                    date = requireNotNull(attrs.getValue("", "time"))
                    require(date.isNotEmpty())
                }
                parent == "Cube" && stack.size == 3 -> {
                    require(uri == ECB && name == "Cube" && attrs.length == 2)
                    val code = requireNotNull(attrs.getValue("", "currency"))
                    require(code.length == 3 && code.all { it in 'A'..'Z' } && code != "EUR" && seen.add(code))
                    val value = RateTable.parseRate(requireNotNull(attrs.getValue("", "rate")))
                    if (code in RateTable.codes) rates[code] = value
                }
                else -> error("Unexpected element in ECB feed")
            }
            stack.add(name)
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (stack.lastOrNull() !in listOf("subject", "name")) {
                for (i in start until start + length) require(ch[i].isWhitespace())
            }
        }

        override fun endElement(uri: String, name: String, qName: String) {
            stack.removeAt(stack.lastIndex)
        }
    }
}
