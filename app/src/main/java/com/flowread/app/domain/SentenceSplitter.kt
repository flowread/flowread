package com.flowread.app.domain

/**
 * Splits imported English articles into speakable sentences.
 *
 * The splitter deliberately avoids a naive split on ".", because English text is full of
 * abbreviations (Dr., U.S., e.g., 3.14). Blank lines mark paragraph boundaries; single line
 * breaks inside a paragraph are treated as soft wraps.
 */
object SentenceSplitter {

    private val abbreviations = setOf(
        "mr", "mrs", "ms", "miss", "dr", "prof", "sr", "jr", "st", "vs", "etc",
        "eg", "ie", "am", "pm", "us", "uk", "un", "no", "fig", "inc", "ltd",
        "co", "corp", "dept", "est", "approx", "appt", "ave", "blvd", "rd",
        "mt", "capt", "col", "gen", "lt", "sgt", "rev", "hon", "gov", "sen",
        "rep", "pres", "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep",
        "sept", "oct", "nov", "dec", "vol", "pp", "al",
    )

    private val dottedAbbreviation = Regex("^[a-zA-Z](\\.[a-zA-Z])+$")

    private val sentenceEndingAbbreviations = setOf("etc", "p.m", "a.m")

    fun split(text: String): List<String> {
        val normalized = text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u00A0', ' ')
            .replace(Regex("[\\t ]+"), " ")
            .trim()

        if (normalized.isEmpty()) return emptyList()

        val sentences = mutableListOf<String>()
        // Blank lines separate paragraphs; single newlines inside are soft wraps.
        val paragraphs = normalized.split(Regex("\\n\\s*\\n"))
        for (rawParagraph in paragraphs) {
            val paragraph = rawParagraph
                .replace(Regex("\\s*\\n\\s*"), " ")
                .trim()
            if (paragraph.isEmpty()) continue
            sentences += splitParagraph(paragraph)
        }
        return sentences
            .map { it.trim() }
            .filter { sentence -> sentence.any { it.isLetterOrDigit() } }
    }

    private fun splitParagraph(paragraph: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var index = 0

        while (index < paragraph.length) {
            val char = paragraph[index]
            current.append(char)

            if (char == '.' || char == '!' || char == '?' || char == '…') {
                var next = index + 1
                // Absorb repeated terminal marks and trailing quotes / brackets.
                while (
                    next < paragraph.length &&
                    paragraph[next] in ".!?…\"'”’)]}"
                ) {
                    current.append(paragraph[next])
                    next++
                }

                val nextChar = paragraph.getOrNull(next)
                val hasBoundary = nextChar == null || nextChar == ' '
                if (hasBoundary) {
                    val word = lastWordBefore(current)
                    val nextNonSpace = paragraph
                        .substring(next)
                        .firstOrNull { !it.isWhitespace() }
                    val nextStartsSentence = nextNonSpace == null || !nextNonSpace.isLowerCase()
                    val isDot = char == '.'
                    val isAbbreviation = isDot && isAbbreviation(word, nextStartsSentence)
                    val isInitial = isDot && word.trimEnd('.').length == 1 &&
                        word.trimEnd('.').first().isUpperCase()
                    val isDecimal = isDot && nextChar != null && nextChar.isDigit()

                    if (
                        !isAbbreviation &&
                        !isInitial &&
                        !isDecimal &&
                        (nextStartsSentence || !isDot)
                    ) {
                        val sentence = current.toString().trim()
                        if (sentence.isNotEmpty()) result.add(sentence)
                        current.clear()
                    }
                }

                index = next
                continue
            }
            index++
        }

        val rest = current.toString().trim()
        if (rest.isNotEmpty()) result.add(rest)
        return result
    }

    private fun lastWordBefore(text: CharSequence): String {
        var end = text.length - 1
        while (end >= 0 && !text[end].isLetterOrDigit() && text[end] != '.') {
            end--
        }
        var start = end
        while (
            start >= 0 &&
            (text[start].isLetterOrDigit() || text[start] == '.' ||
                text[start] == '\'' || text[start] == '’')
        ) {
            start--
        }
        if (end < 0) return ""
        return text.substring(start + 1, end + 1)
    }

    private fun isAbbreviation(raw: String, nextStartsSentence: Boolean): Boolean {
        val word = raw
            .trim()
            .trim('"', '\'', '“', '”', '’', '(', ')', '[', ']')
            .lowercase()
        if (word.isEmpty()) return false

        val core = word.trimEnd('.')
        if (core.isEmpty()) return false
        if (core in abbreviations) return true
        // "p.m." / "a.m." / "etc." can legitimately end a sentence.
        if (core in sentenceEndingAbbreviations && nextStartsSentence) return false
        // U.S / e.g / a.m / i.e
        if (dottedAbbreviation.matches(core)) return true
        return false
    }
}
