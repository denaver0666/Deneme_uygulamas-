package com.yunusemredogan.veresiye.domain.backup

import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod

/**
 * Üçüncü parti kütüphane veya Android stub bağımlılığı olmadan çalışan,
 * 64-bit tam sayı (Long) duyarlıklı, tam RFC 8259 UTF-8 / emoji / kaçış karakteri
 * uyumlu saf Kotlin JSON kodlayıcı ve çözücüsü.
 */
object BackupJsonCodec {

    fun encode(payload: BackupPayload): String {
        val sb = StringBuilder(4096)
        sb.append('{')
        appendKey(sb, "backupFormatVersion")
        sb.append(payload.backupFormatVersion)
        sb.append(',')
        appendKey(sb, "schemaVersion")
        sb.append(payload.schemaVersion)
        sb.append(',')
        appendKey(sb, "exportedAtMillis")
        sb.append(payload.exportedAtMillis)
        sb.append(',')
        appendKey(sb, "appVersionName")
        appendString(sb, payload.appVersionName)
        sb.append(',')
        appendKey(sb, "customerGroups")
        sb.append('[')
        payload.customerGroups.forEachIndexed { index, group ->
            if (index > 0) sb.append(',')
            encodeGroup(sb, group)
        }
        sb.append(']')
        sb.append(',')
        appendKey(sb, "customers")
        sb.append('[')
        payload.customers.forEachIndexed { index, customer ->
            if (index > 0) sb.append(',')
            encodeCustomer(sb, customer)
        }
        sb.append(']')
        sb.append(',')
        appendKey(sb, "ledgerEntries")
        sb.append('[')
        payload.ledgerEntries.forEachIndexed { index, entry ->
            if (index > 0) sb.append(',')
            encodeEntry(sb, entry)
        }
        sb.append(']')
        sb.append('}')
        return sb.toString()
    }

    fun decode(json: String): BackupCryptoResult<BackupPayload> {
        return try {
            val parser = StrictJsonParser(json)
            val root = parser.parseRootObject()
            parser.expectEndOfInput()

            val formatVersion = root.requireInt("backupFormatVersion")
            val schemaVersion = root.requireInt("schemaVersion")
            val exportedAtMillis = root.requireLong("exportedAtMillis")
            val appVersionName = root.requireString("appVersionName")

            val groupNodes = root.optionalArray("customerGroups").orEmpty()
            val customerGroups = groupNodes.map { node ->
                val obj = node as? JsonObj
                    ?: throw JsonDecodeException("Grup öğesi nesne olmalıdır.")
                CustomerGroup(
                    id = obj.requireLong("id"),
                    name = obj.requireString("name"),
                    createdAtMillis = obj.requireLong("createdAtMillis"),
                )
            }

            val customerNodes = root.requireArray("customers")
            val customers = customerNodes.map { node ->
                val obj = node as? JsonObj
                    ?: throw JsonDecodeException("Müşteri öğesi nesne olmalıdır.")
                val rawAccountType = obj.optionalString("accountType")
                val accountType = if (rawAccountType == null) {
                    AccountType.INDIVIDUAL
                } else {
                    AccountType.fromStorageStrictOrNull(rawAccountType)
                        ?: throw JsonDecodeException("Bilinmeyen hesap türü: $rawAccountType")
                }
                Customer(
                    id = obj.requireLong("id"),
                    name = obj.requireString("name"),
                    phone = obj.optionalString("phone"),
                    isArchived = obj.requireBoolean("isArchived"),
                    createdAtMillis = obj.requireLong("createdAtMillis"),
                    updatedAtMillis = obj.requireLong("updatedAtMillis"),
                    accountType = accountType,
                    companyTitle = obj.optionalString("companyTitle"),
                    taxOffice = obj.optionalString("taxOffice"),
                    taxNumber = obj.optionalString("taxNumber"),
                    groupId = obj.optionalLong("groupId"),
                )
            }

            val entryNodes = root.requireArray("ledgerEntries")
            val entries = entryNodes.map { node ->
                val obj = node as? JsonObj
                    ?: throw JsonDecodeException("Hareket öğesi nesne olmalıdır.")
                val typeName = obj.requireString("entryType")
                val entryType = try {
                    LedgerEntryType.valueOf(typeName)
                } catch (_: IllegalArgumentException) {
                    throw JsonDecodeException("Bilinmeyen hareket türü: $typeName")
                }
                val rawPaymentMethod = obj.optionalString("paymentMethod")
                val paymentMethod = if (rawPaymentMethod == null) {
                    null
                } else {
                    PaymentMethod.fromStorageOrNull(rawPaymentMethod)
                        ?: throw JsonDecodeException("Bilinmeyen ödeme türü: $rawPaymentMethod")
                }
                LedgerEntry(
                    id = obj.requireLong("id"),
                    customerId = obj.requireLong("customerId"),
                    entryType = entryType,
                    signedAmountKurus = obj.requireLong("signedAmountKurus"),
                    entryDateMillis = obj.requireLong("entryDateMillis"),
                    dueDateMillis = obj.optionalLong("dueDateMillis"),
                    note = obj.optionalString("note"),
                    reversesEntryId = obj.optionalLong("reversesEntryId"),
                    createdAtMillis = obj.requireLong("createdAtMillis"),
                    paymentMethod = paymentMethod,
                )
            }

            BackupCryptoResult.Success(
                BackupPayload(
                    backupFormatVersion = formatVersion,
                    schemaVersion = schemaVersion,
                    exportedAtMillis = exportedAtMillis,
                    appVersionName = appVersionName,
                    customers = customers,
                    ledgerEntries = entries,
                    customerGroups = customerGroups,
                ),
            )
        } catch (_: JsonDecodeException) {
            BackupCryptoResult.Failure(BackupError.CorruptedPayload(PayloadCorruptionReason.INVALID_JSON))
        } catch (_: Throwable) {
            BackupCryptoResult.Failure(BackupError.CorruptedPayload(PayloadCorruptionReason.INVALID_JSON))
        }
    }

    private fun encodeGroup(sb: StringBuilder, group: CustomerGroup) {
        sb.append('{')
        appendKey(sb, "id"); sb.append(group.id); sb.append(',')
        appendKey(sb, "name"); appendString(sb, group.name); sb.append(',')
        appendKey(sb, "createdAtMillis"); sb.append(group.createdAtMillis)
        sb.append('}')
    }

    private fun encodeCustomer(sb: StringBuilder, customer: Customer) {
        sb.append('{')
        appendKey(sb, "id"); sb.append(customer.id); sb.append(',')
        appendKey(sb, "name"); appendString(sb, customer.name); sb.append(',')
        appendKey(sb, "phone"); appendNullableString(sb, customer.phone); sb.append(',')
        appendKey(sb, "isArchived"); sb.append(customer.isArchived); sb.append(',')
        appendKey(sb, "createdAtMillis"); sb.append(customer.createdAtMillis); sb.append(',')
        appendKey(sb, "updatedAtMillis"); sb.append(customer.updatedAtMillis); sb.append(',')
        appendKey(sb, "accountType"); appendString(sb, customer.accountType.name); sb.append(',')
        appendKey(sb, "companyTitle"); appendNullableString(sb, customer.companyTitle); sb.append(',')
        appendKey(sb, "taxOffice"); appendNullableString(sb, customer.taxOffice); sb.append(',')
        appendKey(sb, "taxNumber"); appendNullableString(sb, customer.taxNumber); sb.append(',')
        appendKey(sb, "groupId"); appendNullableLong(sb, customer.groupId)
        sb.append('}')
    }

    private fun encodeEntry(sb: StringBuilder, entry: LedgerEntry) {
        sb.append('{')
        appendKey(sb, "id"); sb.append(entry.id); sb.append(',')
        appendKey(sb, "customerId"); sb.append(entry.customerId); sb.append(',')
        appendKey(sb, "entryType"); appendString(sb, entry.entryType.name); sb.append(',')
        appendKey(sb, "signedAmountKurus"); sb.append(entry.signedAmountKurus); sb.append(',')
        appendKey(sb, "entryDateMillis"); sb.append(entry.entryDateMillis); sb.append(',')
        appendKey(sb, "dueDateMillis"); appendNullableLong(sb, entry.dueDateMillis); sb.append(',')
        appendKey(sb, "note"); appendNullableString(sb, entry.note); sb.append(',')
        appendKey(sb, "reversesEntryId"); appendNullableLong(sb, entry.reversesEntryId); sb.append(',')
        appendKey(sb, "createdAtMillis"); sb.append(entry.createdAtMillis); sb.append(',')
        appendKey(sb, "paymentMethod"); appendNullableString(sb, entry.paymentMethod?.name)
        sb.append('}')
    }

    private fun appendKey(sb: StringBuilder, key: String) {
        appendString(sb, key)
        sb.append(':')
    }

    private fun appendNullableString(sb: StringBuilder, value: String?) {
        if (value == null) sb.append("null") else appendString(sb, value)
    }

    private fun appendNullableLong(sb: StringBuilder, value: Long?) {
        if (value == null) sb.append("null") else sb.append(value)
    }

    private fun appendString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u")
                        sb.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private class JsonDecodeException(message: String) : Exception(message)

    private sealed interface JsonVal
    private data class JsonObj(val fields: Map<String, JsonVal>) : JsonVal
    private data class JsonArr(val elements: List<JsonVal>) : JsonVal
    private data class JsonStr(val value: String) : JsonVal
    private data class JsonLong(val value: Long) : JsonVal
    private data class JsonBool(val value: Boolean) : JsonVal
    private data object JsonNull : JsonVal

    private fun JsonObj.requireLong(key: String): Long {
        val value = fields[key] as? JsonLong
            ?: throw JsonDecodeException("Eksik veya geçersiz sayı alanı: $key")
        return value.value
    }

    private fun JsonObj.optionalLong(key: String): Long? {
        return when (val value = fields[key]) {
            null, JsonNull -> null
            is JsonLong -> value.value
            else -> throw JsonDecodeException("Geçersiz isteğe bağlı sayı alanı: $key")
        }
    }

    private fun JsonObj.requireInt(key: String): Int {
        val longVal = requireLong(key)
        if (longVal < Int.MIN_VALUE || longVal > Int.MAX_VALUE) {
            throw JsonDecodeException("Tamsayı sınır dışı: $key")
        }
        return longVal.toInt()
    }

    private fun JsonObj.requireString(key: String): String {
        val value = fields[key] as? JsonStr
            ?: throw JsonDecodeException("Eksik veya geçersiz metin alanı: $key")
        return value.value
    }

    private fun JsonObj.optionalString(key: String): String? {
        return when (val value = fields[key]) {
            null, JsonNull -> null
            is JsonStr -> value.value
            else -> throw JsonDecodeException("Geçersiz isteğe bağlı metin alanı: $key")
        }
    }

    private fun JsonObj.requireBoolean(key: String): Boolean {
        val value = fields[key] as? JsonBool
            ?: throw JsonDecodeException("Eksik veya geçersiz mantıksal alan: $key")
        return value.value
    }

    private fun JsonObj.requireArray(key: String): List<JsonVal> {
        val value = fields[key] as? JsonArr
            ?: throw JsonDecodeException("Eksik veya geçersiz dizi alanı: $key")
        return value.elements
    }

    private fun JsonObj.optionalArray(key: String): List<JsonVal>? {
        return when (val value = fields[key]) {
            null, JsonNull -> null
            is JsonArr -> value.elements
            else -> throw JsonDecodeException("Geçersiz isteğe bağlı dizi alanı: $key")
        }
    }

    private class StrictJsonParser(private val input: String) {
        private var pos = 0
        private var depth = 0

        fun parseRootObject(): JsonObj {
            skipWhitespace()
            val obj = parseObject()
            skipWhitespace()
            return obj
        }

        fun expectEndOfInput() {
            skipWhitespace()
            if (pos != input.length) {
                throw JsonDecodeException("JSON sonunda beklenmeyen karakter.")
            }
        }

        private fun parseValue(): JsonVal {
            skipWhitespace()
            if (pos >= input.length) throw JsonDecodeException("Beklenmeyen JSON sonu.")
            return when (input[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonStr(parseString())
                't' -> parseTrue()
                'f' -> parseFalse()
                'n' -> parseNull()
                '-', in '0'..'9' -> JsonLong(parseLong())
                else -> throw JsonDecodeException("Geçersiz JSON belirteci: ${input[pos]}")
            }
        }

        private fun parseObject(): JsonObj {
            enterNesting()
            expectChar('{')
            skipWhitespace()
            val map = LinkedHashMap<String, JsonVal>()
            if (peek('}')) {
                pos++
                depth--
                return JsonObj(map)
            }
            while (true) {
                skipWhitespace()
                if (pos >= input.length || input[pos] != '"') {
                    throw JsonDecodeException("Nesne anahtarı bekleniyordu.")
                }
                val key = parseString()
                if (map.containsKey(key)) {
                    throw JsonDecodeException("Yinelenen JSON anahtarı: $key")
                }
                skipWhitespace()
                expectChar(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek('}') -> {
                        pos++
                        depth--
                        return JsonObj(map)
                    }
                    else -> throw JsonDecodeException("',' veya '}' bekleniyordu.")
                }
            }
        }

        private fun parseArray(): JsonArr {
            enterNesting()
            expectChar('[')
            skipWhitespace()
            val list = ArrayList<JsonVal>()
            if (peek(']')) {
                pos++
                depth--
                return JsonArr(list)
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek(']') -> {
                        pos++
                        depth--
                        return JsonArr(list)
                    }
                    else -> throw JsonDecodeException("',' veya ']' bekleniyordu.")
                }
            }
        }

        private fun parseString(): String {
            expectChar('"')
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when {
                    ch == '"' -> return sb.toString()
                    ch == '\\' -> {
                        if (pos >= input.length) throw JsonDecodeException("Tamamlanmamış kaçış dizisi.")
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > input.length) {
                                    throw JsonDecodeException("Geçersiz unicode kaçışı.")
                                }
                                val hex = input.substring(pos, pos + 4)
                                val codeUnit = hex.toIntOrNull(16)
                                    ?: throw JsonDecodeException("Geçersiz unicode hex: $hex")
                                pos += 4
                                sb.append(codeUnit.toChar())
                            }
                            else -> throw JsonDecodeException("Bilinmeyen kaçış karakteri: $esc")
                        }
                    }
                    ch.code < 0x20 -> throw JsonDecodeException("Kaçışsız kontrol karakteri.")
                    else -> sb.append(ch)
                }
            }
            throw JsonDecodeException("Kapanmamış metin.")
        }

        private fun parseLong(): Long {
            val start = pos
            if (peek('-')) pos++
            if (pos >= input.length || input[pos] !in '0'..'9') {
                throw JsonDecodeException("Geçersiz sayı.")
            }
            if (input[pos] == '0') {
                pos++
                if (pos < input.length && input[pos] in '0'..'9') {
                    throw JsonDecodeException("Sıfırla başlayan geçersiz JSON sayısı.")
                }
            } else {
                while (pos < input.length && input[pos] in '0'..'9') {
                    pos++
                }
            }
            if (pos < input.length && (input[pos] == '.' || input[pos] == 'e' || input[pos] == 'E')) {
                throw JsonDecodeException("Yedek verisinde ondalıklı sayı desteklenmez.")
            }
            val token = input.substring(start, pos)
            return token.toLongOrNull() ?: throw JsonDecodeException("64-bit sınır dışı sayı: $token")
        }

        private fun parseTrue(): JsonBool {
            expectLiteral("true")
            return JsonBool(true)
        }

        private fun parseFalse(): JsonBool {
            expectLiteral("false")
            return JsonBool(false)
        }

        private fun parseNull(): JsonNull {
            expectLiteral("null")
            return JsonNull
        }

        private fun expectLiteral(literal: String) {
            if (!input.startsWith(literal, pos)) {
                throw JsonDecodeException("Beklenen değer: $literal")
            }
            pos += literal.length
        }

        private fun expectChar(expected: Char) {
            if (pos >= input.length || input[pos] != expected) {
                throw JsonDecodeException("Beklenen karakter: $expected")
            }
            pos++
        }

        private fun peek(expected: Char): Boolean = pos < input.length && input[pos] == expected

        private fun skipWhitespace() {
            while (pos < input.length) {
                when (input[pos]) {
                    ' ', '\n', '\r', '\t' -> pos++
                    else -> return
                }
            }
        }

        private fun enterNesting() {
            depth++
            if (depth > MAX_NESTING_DEPTH) {
                throw JsonDecodeException("JSON derinlik sınırı aşıldı.")
            }
        }

        companion object {
            private const val MAX_NESTING_DEPTH = 16
        }
    }
}
