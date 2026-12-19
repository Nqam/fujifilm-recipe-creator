package com.fujirecipe.manager.cameraprotocol

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Parses Fujifilm MakerNote tag 0x1438 (ImageCount / shutter actuations)
 * from original Fujifilm JPEG or RAF files without external dependencies.
 */
object FujiMakerNotesParser {
    private const val TAG_EXIF_IFD = 0x8769
    private const val TAG_MAKER_NOTE = 0x927C
    private const val TAG_FUJI_IMAGE_COUNT = 0x1438

    fun parseImageCountFromStream(stream: InputStream): Int? {
        val prefix = ByteArray(128)
        val prefixRead = readFullyUpTo(stream, prefix)
        if (prefixRead < 16) return null

        // Check if RAF ("FUJIFILMCCD-RAW ")
        val isRaf = prefixRead >= 92 &&
            String(prefix, 0, 16, Charsets.US_ASCII) == "FUJIFILMCCD-RAW "

        if (isRaf) {
            val jpegOffset = readU32BE(prefix, 0x54).toLong()
            if (jpegOffset < 16 || jpegOffset > 64L * 1024L * 1024L) return null
            if (jpegOffset < prefixRead) {
                val tailLen = prefixRead - jpegOffset.toInt()
                val jpegHeader = ByteArray(256 * 1024)
                System.arraycopy(prefix, jpegOffset.toInt(), jpegHeader, 0, tailLen)
                val extra = ByteArray(jpegHeader.size - tailLen)
                val extraRead = readFullyUpTo(stream, extra)
                System.arraycopy(extra, 0, jpegHeader, tailLen, extraRead)
                val totalLen = tailLen + extraRead
                if (totalLen < 32) return null
                return parseFromJpegBytes(jpegHeader, totalLen)
            }
            var remainingToSkip = jpegOffset - prefixRead
            while (remainingToSkip > 0) {
                val skipped = stream.skip(remainingToSkip)
                if (skipped <= 0) {
                    if (stream.read() == -1) return null
                    remainingToSkip--
                } else {
                    remainingToSkip -= skipped
                }
            }
            val jpegHeader = ByteArray(256 * 1024)
            val jpegRead = readFullyUpTo(stream, jpegHeader)
            if (jpegRead < 32) return null
            return parseFromJpegBytes(jpegHeader, jpegRead)
        }

        // Otherwise JPEG (or small buffer)
        val out = ByteArrayOutputStream(256 * 1024)
        out.write(prefix, 0, prefixRead)
        val buf = ByteArray(16 * 1024)
        var total = prefixRead
        while (total < 256 * 1024) {
            val n = stream.read(buf, 0, minOf(buf.size, 256 * 1024 - total))
            if (n <= 0) break
            out.write(buf, 0, n)
            total += n
        }
        val bytes = out.toByteArray()
        return parseFromJpegBytes(bytes, bytes.size)
    }

    fun parseImageCountFromBytes(bytes: ByteArray): Int? {
        if (bytes.size >= 92 && String(bytes, 0, 16, Charsets.US_ASCII) == "FUJIFILMCCD-RAW ") {
            val jpegOffset = readU32BE(bytes, 0x54).toInt()
            if (jpegOffset > 0 && jpegOffset < bytes.size - 16) {
                return parseFromJpegBytes(bytes.copyOfRange(jpegOffset, bytes.size), bytes.size - jpegOffset)
            }
            return null
        }
        return parseFromJpegBytes(bytes, bytes.size)
    }

    private fun parseFromJpegBytes(data: ByteArray, length: Int): Int? {
        if (length < 16 || (data[0].toInt() and 0xFF) != 0xFF || (data[1].toInt() and 0xFF) != 0xD8) {
            return null
        }
        var pos = 2
        while (pos + 4 <= length) {
            if ((data[pos].toInt() and 0xFF) != 0xFF) break
            val marker = data[pos + 1].toInt() and 0xFF
            pos += 2
            if (marker == 0xDA || marker == 0xD9) break // SOS or EOI
            if (marker == 0x00 || marker in 0xD0..0xD7 || marker == 0x01) continue
            if (pos + 2 > length) break
            val segLen = readU16BE(data, pos)
            if (segLen < 2 || pos + segLen > length) break
            if (marker == 0xE1 && segLen >= 8) {
                val header = String(data, pos + 2, 6, Charsets.US_ASCII)
                if (header == "Exif\u0000\u0000") {
                    val tiffStart = pos + 8
                    val tiffLen = segLen - 8
                    return parseTiffForFujiImageCount(data, tiffStart, tiffStart + tiffLen)
                }
            }
            pos += segLen
        }
        return null
    }

    private fun parseTiffForFujiImageCount(data: ByteArray, tiffStart: Int, tiffEnd: Int): Int? {
        if (tiffStart + 8 > tiffEnd) return null
        val byteOrder = String(data, tiffStart, 2, Charsets.US_ASCII)
        val le = when (byteOrder) {
            "II" -> true
            "MM" -> false
            else -> return null
        }
        if (readU16(data, tiffStart + 2, le) != 42) return null
        val ifd0Rel = readU32(data, tiffStart + 4, le).toInt()
        val ifd0 = tiffStart + ifd0Rel
        val exifIfdRel = findIfdTagOffsetOrValue(data, ifd0, tiffEnd, le, TAG_EXIF_IFD) ?: return null
        val exifIfd = tiffStart + exifIfdRel
        val makerEntry = findIfdTagEntry(data, exifIfd, tiffEnd, le, TAG_MAKER_NOTE) ?: return null
        val makerCount = makerEntry.second
        val makerRel = makerEntry.third
        if (makerCount < 14) return null
        val makerStart = tiffStart + makerRel
        if (makerStart < tiffStart || makerStart + 14 > tiffEnd) return null

        val magic = String(data, makerStart, 8, Charsets.US_ASCII)
        if (magic != "FUJIFILM") return null

        // Fujifilm MakerNote IFD is always little-endian, offset relative to makerStart
        val fujiIfdRel = readU32(data, makerStart + 8, true).toInt()
        val fujiIfd = makerStart + fujiIfdRel
        val imageCount = findIfdTagIntValue(data, fujiIfd, tiffEnd, true, TAG_FUJI_IMAGE_COUNT)
        return if (imageCount != null && imageCount > 0) imageCount else null
    }

    private fun findIfdTagOffsetOrValue(data: ByteArray, ifdStart: Int, limit: Int, le: Boolean, targetTag: Int): Int? {
        val entry = findIfdTagEntry(data, ifdStart, limit, le, targetTag) ?: return null
        return entry.third
    }

    private fun findIfdTagIntValue(data: ByteArray, ifdStart: Int, limit: Int, le: Boolean, targetTag: Int): Int? {
        if (ifdStart < 0 || ifdStart + 2 > limit) return null
        val count = readU16(data, ifdStart, le)
        var pos = ifdStart + 2
        for (i in 0 until count) {
            if (pos + 12 > limit) break
            val tag = readU16(data, pos, le)
            if (tag == targetTag) {
                val type = readU16(data, pos + 2, le)
                return when (type) {
                    3 -> readU16(data, pos + 8, le)
                    4 -> readU32(data, pos + 8, le).toInt()
                    else -> null
                }
            }
            pos += 12
        }
        return null
    }

    // Returns Triple(type, count, valueOrOffset)
    private fun findIfdTagEntry(data: ByteArray, ifdStart: Int, limit: Int, le: Boolean, targetTag: Int): Triple<Int, Int, Int>? {
        if (ifdStart < 0 || ifdStart + 2 > limit) return null
        val count = readU16(data, ifdStart, le)
        var pos = ifdStart + 2
        for (i in 0 until count) {
            if (pos + 12 > limit) break
            val tag = readU16(data, pos, le)
            if (tag == targetTag) {
                val type = readU16(data, pos + 2, le)
                val valCount = readU32(data, pos + 4, le).toInt()
                val valOffset = readU32(data, pos + 8, le).toInt()
                return Triple(type, valCount, valOffset)
            }
            pos += 12
        }
        return null
    }

    private fun readFullyUpTo(stream: InputStream, dest: ByteArray): Int {
        var offset = 0
        while (offset < dest.size) {
            val n = stream.read(dest, offset, dest.size - offset)
            if (n <= 0) break
            offset += n
        }
        return offset
    }

    private fun readU16BE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readU32BE(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)

    private fun readU16(data: ByteArray, offset: Int, le: Boolean): Int {
        val b0 = data[offset].toInt() and 0xFF
        val b1 = data[offset + 1].toInt() and 0xFF
        return if (le) (b1 shl 8) or b0 else (b0 shl 8) or b1
    }

    private fun readU32(data: ByteArray, offset: Int, le: Boolean): Long {
        val b0 = data[offset].toLong() and 0xFF
        val b1 = data[offset + 1].toLong() and 0xFF
        val b2 = data[offset + 2].toLong() and 0xFF
        val b3 = data[offset + 3].toLong() and 0xFF
        return if (le) (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
        else (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
    }
}
