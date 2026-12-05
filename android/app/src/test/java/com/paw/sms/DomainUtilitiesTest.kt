package com.paw.sms

import com.paw.sms.domain.util.CsvParser
import com.paw.sms.domain.util.MessagePersonalizer
import com.paw.sms.domain.util.PhoneNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainUtilitiesTest {

    @Test
    fun `personalizer substitutes name phone and custom columns`() {
        val result = MessagePersonalizer.personalize(
            template = "مرحبا {name}، رقمك {phone} وطلبك {order_id}",
            name = "أحمد",
            phone = "+970599123456",
            customFields = mapOf("order_id" to "INV-42")
        )
        assertEquals("مرحبا أحمد، رقمك +970599123456 وطلبك INV-42", result)
    }

    @Test
    fun `csv parser handles utf8 bom quoted fields and custom columns`() {
        val csv = "\uFEFFname,phone,group,city\n\"Ali, Hassan\",+970599111222,VIP,Gaza\nSara,0599333444,,Nablus"
        val rows = CsvParser.parseCsv(csv)
        assertEquals(2, rows.size)
        assertEquals("Ali, Hassan", rows[0].name)
        assertEquals("VIP", rows[0].group)
        assertEquals("Gaza", rows[0].customFields["city"])
        assertEquals("Default", rows[1].group)
    }

    @Test
    fun `phone normalizer converts arabic digits and formats e164`() {
        val res = PhoneNormalizer.normalize("٠٥٩٩١٢٣٤٥٦", "PS")
        assertTrue(res.isValid)
        assertEquals("+970599123456", res.normalized)
    }

    @Test
    fun `phone normalizer flags invalid short numbers`() {
        val res = PhoneNormalizer.normalize("123", "PS")
        assertFalse(res.isValid)
    }
}
