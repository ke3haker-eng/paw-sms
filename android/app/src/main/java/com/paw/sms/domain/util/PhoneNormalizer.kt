package com.paw.sms.domain.util

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil

data class NormalizedPhoneResult(
    val raw: String,
    val normalized: String,
    val isValid: Boolean,
    val warning: String? = null
)

object PhoneNormalizer {

    private val phoneUtil: PhoneNumberUtil by lazy { PhoneNumberUtil.getInstance() }

    fun normalize(rawInput: String, defaultRegion: String = "PS"): NormalizedPhoneResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return NormalizedPhoneResult(
                raw = rawInput,
                normalized = "",
                isValid = false,
                warning = "Empty phone number"
            )
        }

        // Convert Arabic-Indic digits (٠-٩) and Extended Arabic-Indic digits (۰-۹) to ASCII digits
        val asciiDigits = buildString(trimmed.length) {
            for (ch in trimmed) {
                when (ch) {
                    in '\u0660'..'\u0669' -> append(('0'.code + (ch.code - 0x0660)).toChar())
                    in '\u06F0'..'\u06F9' -> append(('0'.code + (ch.code - 0x06F0)).toChar())
                    else -> append(ch)
                }
            }
        }.replace(Regex("[\\s\\-().]"), "")

        val candidate = if (asciiDigits.startsWith("00")) {
            "+" + asciiDigits.substring(2)
        } else {
            asciiDigits
        }

        return try {
            val parsed = phoneUtil.parse(candidate, defaultRegion.uppercase())
            val isPossible = phoneUtil.isPossibleNumber(parsed)
            val isValid = phoneUtil.isValidNumber(parsed)
            val e164 = phoneUtil.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164)

            when {
                isValid -> NormalizedPhoneResult(rawInput, e164, true, null)
                isPossible -> NormalizedPhoneResult(
                    rawInput,
                    e164,
                    false,
                    "Number is possible but failed strict regional validation"
                )
                else -> NormalizedPhoneResult(
                    rawInput,
                    candidate,
                    false,
                    "Invalid phone number format"
                )
            }
        } catch (e: NumberParseException) {
            NormalizedPhoneResult(
                raw = rawInput,
                normalized = candidate,
                isValid = false,
                warning = "Parse error: ${e.errorType.name}"
            )
        }
    }
}
