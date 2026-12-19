package com.example.utils

/**
 * Küçük JSON ayrıştırıcı (bağımlılıksız; JVM birim testlerinde org.json taslak olduğu için).
 * Nesne → Map<String, Any?>, dizi → List<Any?>, sayı → Long (tam) / Double, metin, Boolean, null.
 * Bozuk girdi → null.
 */
object MiniJson {
    fun parse(text: String?): Any? = try {
        if (text == null) null else P(text).run { val v = value(); ws(); if (i != s.length) null else v }
    } catch (_: Exception) { null }

    private class P(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? {
            ws()
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else error("beklenmeyen $c")
            }
        }
        fun lit(w: String, v: Any?): Any? { require(s.startsWith(w, i)); i += w.length; return v }
        fun obj(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>(); i++; ws()
            if (s[i] == '}') { i++; return m }
            while (true) {
                ws(); val k = str(); ws(); require(s[i] == ':'); i++
                m[k] = value(); ws()
                when (s[i]) { ',' -> i++; '}' -> { i++; return m }; else -> error("nesne") }
            }
        }
        fun arr(): List<Any?> {
            val l = ArrayList<Any?>(); i++; ws()
            if (s[i] == ']') { i++; return l }
            while (true) {
                l.add(value()); ws()
                when (s[i]) { ',' -> i++; ']' -> { i++; return l }; else -> error("dizi") }
            }
        }
        fun str(): String {
            require(s[i] == '"'); i++
            val sb = StringBuilder()
            while (true) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> when (val e = s[i++]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r'); 'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> sb.append(e)
                    }
                    else -> sb.append(c)
                }
            }
        }
        fun num(): Any {
            val st = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val t = s.substring(st, i)
            return t.toLongOrNull() ?: t.toDouble()
        }
    }
}

internal fun Map<*, *>.str(k: String): String = (this[k] as? String) ?: ""
internal fun Map<*, *>.long(k: String): Long = when (val v = this[k]) { is Long -> v; is Double -> v.toLong(); else -> 0L }
internal fun Map<*, *>.bool(k: String): Boolean = this[k] == true
internal fun Map<*, *>.maps(k: String): List<Map<*, *>> = (this[k] as? List<*>)?.filterIsInstance<Map<*, *>>() ?: emptyList()
internal fun Map<*, *>.strings(k: String): List<String> = (this[k] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
