package com.paw.sms.domain.util

enum class SmsEncoding {
    GSM_7,
    UCS_2
}

data class SmsSegmentInfo(
    val encoding: SmsEncoding,
    val characterCount: Int,
    val unitCount: Int,
    val segmentCount: Int,
    val maxPerSingleSegment: Int,
    val maxPerMultiSegment: Int,
    val remainingInCurrentSegment: Int
)

object SmsSegmentCalculator {

    private const val GSM7_BASIC =
        "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞ\u001BÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡" +
            "ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà"

    private const val GSM7_EXTENDED = "^{}\\[~]|€"

    private val basicSet: Set<Char> = GSM7_BASIC.toSet()
    private val extendedSet: Set<Char> = GSM7_EXTENDED.toSet()

    fun analyze(text: String): SmsSegmentInfo {
        if (text.isEmpty()) {
            return SmsSegmentInfo(
                encoding = SmsEncoding.GSM_7,
                characterCount = 0,
                unitCount = 0,
                segmentCount = 0,
                maxPerSingleSegment = 160,
                maxPerMultiSegment = 153,
                remainingInCurrentSegment = 160
            )
        }

        var isGsm7 = true
        var septets = 0
        for (ch in text) {
            when {
                ch in basicSet -> septets += 1
                ch in extendedSet -> septets += 2
                else -> {
                    isGsm7 = false
                    break
                }
            }
        }

        return if (isGsm7) {
            val singleMax = 160
            val multiMax = 153
            val segments = if (septets <= singleMax) 1 else (septets + multiMax - 1) / multiMax
            val limit = if (segments <= 1) singleMax else segments * multiMax
            SmsSegmentInfo(
                encoding = SmsEncoding.GSM_7,
                characterCount = text.length,
                unitCount = septets,
                segmentCount = segments,
                maxPerSingleSegment = singleMax,
                maxPerMultiSegment = multiMax,
                remainingInCurrentSegment = (limit - septets).coerceAtLeast(0)
            )
        } else {
            val singleMax = 70
            val multiMax = 67
            val units = text.length // UTF-16 code units
            val segments = if (units <= singleMax) 1 else (units + multiMax - 1) / multiMax
            val limit = if (segments <= 1) singleMax else segments * multiMax
            SmsSegmentInfo(
                encoding = SmsEncoding.UCS_2,
                characterCount = text.length,
                unitCount = units,
                segmentCount = segments,
                maxPerSingleSegment = singleMax,
                maxPerMultiSegment = multiMax,
                remainingInCurrentSegment = (limit - units).coerceAtLeast(0)
            )
        }
    }
}
