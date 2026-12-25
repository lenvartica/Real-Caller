package com.example.telephony

import android.content.Context
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import java.util.Locale

object PhoneNumberHelper {

    fun getDeviceCountryIso(context: Context): String {
        val tm = runCatching {
            context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        }.getOrNull()
        val networkCountry = runCatching { tm?.networkCountryIso?.takeIf { it.length == 2 } }.getOrNull()
        val simCountry = runCatching { tm?.simCountryIso?.takeIf { it.length == 2 } }.getOrNull()
        val localeCountry = runCatching { Locale.getDefault().country.takeIf { it.length == 2 } }.getOrNull()
        return (networkCountry ?: simCountry ?: localeCountry ?: "US").uppercase(Locale.US)
    }

    fun formatForDisplay(rawNumber: String, countryIso: String = Locale.getDefault().country.ifBlank { "US" }): String {
        val trimmed = rawNumber.trim()
        if (trimmed.isEmpty()) return ""
        // Keep short codes / USSD / DTMF sequences untouched
        if (trimmed.contains("*") || trimmed.contains("#")) return trimmed
        if (trimmed.length <= 5) return trimmed
        return runCatching {
            PhoneNumberUtils.formatNumber(trimmed, countryIso) ?: trimmed
        }.getOrDefault(trimmed)
    }

    /**
     * Ultra-fast pure-Kotlin key for HashMap lookups across large call logs and contact lists.
     * Avoids expensive native libphonenumber/ICU binder overhead per row.
     */
    fun fastMatchKey(rawNumber: String): String {
        if (rawNumber.isEmpty()) return ""
        val digits = StringBuilder(rawNumber.length)
        for (ch in rawNumber) {
            if (ch in '0'..'9') digits.append(ch)
        }
        val len = digits.length
        return when {
            len == 0 -> rawNumber.trim()
            len >= 9 -> digits.substring(len - 9)
            else -> digits.toString()
        }
    }

    fun normalizeNumber(rawNumber: String): String {
        val stripped = rawNumber.trim()
        if (stripped.isEmpty()) return ""
        val e164 = runCatching {
            PhoneNumberUtils.formatNumberToE164(stripped, Locale.getDefault().country.ifBlank { "US" })
        }.getOrNull()
        if (!e164.isNullOrBlank()) return e164
        val normalized = runCatching { PhoneNumberUtils.normalizeNumber(stripped) }.getOrNull()
        return normalized?.ifBlank { stripped } ?: stripped
    }

    fun numbersMatch(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        if (a == b) return true
        return runCatching { PhoneNumberUtils.compare(a, b) }.getOrDefault(false)
    }

    fun t9DigitsFor(name: String): String {
        val sb = StringBuilder(name.length)
        for (ch in name.uppercase(Locale.US)) {
            when (ch) {
                'A', 'B', 'C' -> sb.append('2')
                'D', 'E', 'F' -> sb.append('3')
                'G', 'H', 'I' -> sb.append('4')
                'J', 'K', 'L' -> sb.append('5')
                'M', 'N', 'O' -> sb.append('6')
                'P', 'Q', 'R', 'S' -> sb.append('7')
                'T', 'U', 'V' -> sb.append('8')
                'W', 'X', 'Y', 'Z' -> sb.append('9')
                in '0'..'9' -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun matchesDialQuery(displayName: String, phoneNumbers: List<String>, queryDigitsOrText: String): Boolean {
        if (queryDigitsOrText.isBlank()) return true
        val cleanedQuery = queryDigitsOrText.trim()
        if (displayName.contains(cleanedQuery, ignoreCase = true)) return true

        val strippedQueryDigits = buildString(cleanedQuery.length) {
            for (ch in cleanedQuery) if (ch.isDigit() || ch == '+') append(ch)
        }
        if (strippedQueryDigits.isNotEmpty()) {
            val onlyDigits = strippedQueryDigits.filter { it.isDigit() }
            if (onlyDigits.isNotEmpty() && t9DigitsFor(displayName).contains(onlyDigits)) return true
            for (num in phoneNumbers) {
                val strippedNum = buildString(num.length) {
                    for (ch in num) if (ch.isDigit() || ch == '+') append(ch)
                }
                if (strippedNum.contains(strippedQueryDigits) ||
                    (onlyDigits.isNotEmpty() && strippedNum.contains(onlyDigits))
                ) {
                    return true
                }
            }
        }
        return false
    }
}
