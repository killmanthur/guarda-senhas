package br.app.guardasenhas.csv

/** CSV como o do Chrome (RFC 4180): campos entre aspas podem ter vírgula, aspas dobradas e quebra de linha. */
object Csv {
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0

        fun endField() {
            row.add(field.toString())
            field.clear()
        }

        fun endRow() {
            endField()
            if (row.size > 1 || row[0].isNotEmpty()) rows.add(row)
            row = mutableListOf()
        }

        while (i < text.length) {
            val char = text[i]
            when {
                quoted && char == '"' && text.getOrNull(i + 1) == '"' -> {
                    field.append('"')
                    i++
                }
                char == '"' && (quoted || field.isEmpty()) -> quoted = !quoted
                quoted -> field.append(char)
                char == ',' -> endField()
                char == '\n' -> endRow()
                char == '\r' -> Unit
                else -> field.append(char)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    fun write(rows: List<List<String>>): String = rows.joinToString("") { row ->
        row.joinToString(",", postfix = "\n") { value ->
            val plain = value.none { it in ",\"\r\n" } && value == value.trim()
            if (plain) value else "\"" + value.replace("\"", "\"\"") + "\""
        }
    }
}
