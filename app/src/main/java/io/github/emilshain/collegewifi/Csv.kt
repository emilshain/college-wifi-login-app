package io.github.emilshain.collegewifi

/** Reads and writes accounts as CSV: one "username,password" row per account. */
object Csv {
    fun encode(accounts: List<Account>): String = buildString {
        appendLine("username,password")
        for (a in accounts) {
            appendLine("${quote(a.username)},${quote(a.password)}")
        }
    }

    fun parse(text: String): List<Account> {
        val out = mutableListOf<Account>()
        for (row in parseRows(text)) {
            if (row.size < 2) continue
            val u = row[0].trim()
            val p = row[1]
            if (u.isBlank() || p.isBlank()) continue
            if (u.equals("username", ignoreCase = true) && p.trim().equals("password", ignoreCase = true)) continue
            out.add(Account(u, p))
        }
        return out
    }

    private fun quote(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else {
            s
        }

    private fun parseRows(input: String): List<List<String>> {
        val text = if (input.startsWith("\uFEFF")) input.substring(1) else input
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endRow() {
            row.add(field.toString())
            field.setLength(0)
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = mutableListOf()
        }
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {}
                    '\n' -> endRow()
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}
