package com.rotalex.videostudio.core.engine.mediakit

/**
 * Minimal deterministic PDF writer: one A4 page, Helvetica base
 * fonts, fixed object order and no dates anywhere, so identical
 * input always produces identical bytes. Strings are WinAnsi
 * encoded; characters outside WinAnsi degrade to `?` (the legacy
 * writer embeds DejaVu and handles full Unicode — documented
 * deviation for script/display glyphs beyond Latin-1).
 */
object SimplePdf {

    fun build(
        title: String,
        author: String,
        subject: String,
        creator: String,
        contentStream: String,
    ): ByteArray {
        val streamBytes = contentStream.toWinAnsiBytes()
        val objects = mutableListOf<ByteArray>()
        objects += "<< /Type /Catalog /Pages 2 0 R >>".toWinAnsiBytes()
        objects += "<< /Type /Pages /Kids [3 0 R] /Count 1 >>".toWinAnsiBytes()
        objects += (
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
                "/Resources << /Font << /F1 4 0 R /F2 5 0 R >> >> /Contents 6 0 R >>"
            ).toWinAnsiBytes()
        objects += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"
            .toWinAnsiBytes()
        objects += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>"
            .toWinAnsiBytes()
        val streamObject = (
            "<< /Length ${streamBytes.size} >>\nstream\n".toWinAnsiBytes() +
                streamBytes + "\nendstream".toWinAnsiBytes()
            )
        objects += streamObject
        objects += (
            "<< /Title (${escapePdfString(title)}) /Author (${escapePdfString(author)}) " +
                "/Subject (${escapePdfString(subject)}) /Creator (${escapePdfString(creator)}) >>"
            ).toWinAnsiBytes()

        val out = mutableListOf<Byte>()
        fun append(bytes: ByteArray) {
            out.addAll(bytes.toList())
        }
        fun appendAscii(text: String) = append(text.toWinAnsiBytes())

        appendAscii("%PDF-1.4\n")
        val offsets = mutableListOf<Int>()
        for ((index, body) in objects.withIndex()) {
            offsets += out.size
            appendAscii("${index + 1} 0 obj\n")
            append(body)
            appendAscii("\nendobj\n")
        }
        val xrefStart = out.size
        appendAscii("xref\n0 ${objects.size + 1}\n")
        appendAscii("0000000000 65535 f \n")
        for (offset in offsets) {
            appendAscii("%010d 00000 n \n".format(offset))
        }
        appendAscii(
            "trailer\n<< /Size ${objects.size + 1} /Root 1 0 R /Info 7 0 R >>\n" +
                "startxref\n$xrefStart\n%%EOF\n",
        )
        return out.toByteArray()
    }

    /** Escapes a PDF literal string body. */
    fun escapePdfString(text: String): String {
        val out = StringBuilder()
        for (ch in text) {
            when (ch) {
                '\\' -> out.append("\\\\")
                '(' -> out.append("\\(")
                ')' -> out.append("\\)")
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    private fun String.toWinAnsiBytes(): ByteArray {
        val bytes = ByteArray(length)
        for ((index, ch) in withIndex()) {
            bytes[index] = when {
                ch.code in 0..255 && ch.code != 0xAD.toChar().code -> ch.code.toByte()
                ch in WINANSI_MAP -> WINANSI_MAP.getValue(ch).toByte()
                else -> '?'.code.toByte()
            }
        }
        return bytes
    }

    // WinAnsi positions (0x80-0x9F) for common Spanish punctuation/quotes.
    private val WINANSI_MAP = mapOf(
        '€' to 0x80,
        '‚' to 0x82,
        'ƒ' to 0x83,
        '„' to 0x84,
        '…' to 0x85,
        '†' to 0x86,
        '‡' to 0x87,
        'ˆ' to 0x88,
        '‰' to 0x89,
        'Š' to 0x8A,
        '‹' to 0x8B,
        'Œ' to 0x8C,
        'Ž' to 0x8E,
        '‘' to 0x91,
        '’' to 0x92,
        '“' to 0x93,
        '”' to 0x94,
        '•' to 0x95,
        '–' to 0x96,
        '—' to 0x97,
        '˜' to 0x98,
        '™' to 0x99,
        'š' to 0x9A,
        '›' to 0x9B,
        'œ' to 0x9C,
        'ž' to 0x9E,
        'Ÿ' to 0x9F,
        '¡' to 0xA1,
        '«' to 0xAB,
        '»' to 0xBB,
        '¿' to 0xBF,
    )
}
