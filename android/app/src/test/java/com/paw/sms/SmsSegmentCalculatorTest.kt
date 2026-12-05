package com.paw.sms

import com.paw.sms.domain.util.SmsEncoding
import com.paw.sms.domain.util.SmsSegmentCalculator
import org.junit.Assert.assertEquals
import org.junit.Test

class SmsSegmentCalculatorTest {

    @Test
    fun `empty message returns zero segments`() {
        val info = SmsSegmentCalculator.analyze("")
        assertEquals(0, info.segmentCount)
        assertEquals(SmsEncoding.GSM_7, info.encoding)
    }

    @Test
    fun `160 gsm7 chars fit in 1 segment`() {
        val msg = "a".repeat(160)
        val info = SmsSegmentCalculator.analyze(msg)
        assertEquals(SmsEncoding.GSM_7, info.encoding)
        assertEquals(1, info.segmentCount)
        assertEquals(0, info.remainingInCurrentSegment)
    }

    @Test
    fun `161 gsm7 chars require 2 segments`() {
        val msg = "a".repeat(161)
        val info = SmsSegmentCalculator.analyze(msg)
        assertEquals(SmsEncoding.GSM_7, info.encoding)
        assertEquals(2, info.segmentCount)
    }

    @Test
    fun `gsm7 extended chars count as 2 septets`() {
        val msg = "€".repeat(80) // 160 septets
        val info = SmsSegmentCalculator.analyze(msg)
        assertEquals(SmsEncoding.GSM_7, info.encoding)
        assertEquals(160, info.unitCount)
        assertEquals(1, info.segmentCount)
    }

    @Test
    fun `arabic text triggers ucs2 with 70 char single limit`() {
        val msg = "م".repeat(70)
        val info = SmsSegmentCalculator.analyze(msg)
        assertEquals(SmsEncoding.UCS_2, info.encoding)
        assertEquals(1, info.segmentCount)
    }

    @Test
    fun `71 arabic chars require 2 ucs2 segments`() {
        val msg = "م".repeat(71)
        val info = SmsSegmentCalculator.analyze(msg)
        assertEquals(SmsEncoding.UCS_2, info.encoding)
        assertEquals(2, info.segmentCount)
    }
}
