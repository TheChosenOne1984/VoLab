package de.volab.app.ui.common

/**
 * Numbers 1–999 written out in words, for the grown-up check before links out of the app ([ParentHurdle]): reading
 * "dreihundertvierundfünfzig" and typing 354 is easy for adults and a real hurdle for young children.
 */
object NumberWords {
    const val MIN = 1
    const val MAX = 999

    /** German if [language] is "de", otherwise English. */
    fun of(n: Int, language: String): String = if (language == "de") german(n) else english(n)

    fun german(n: Int): String {
        require(n in MIN..MAX)
        val hundreds = n / 100
        val rest = n % 100
        val head = if (hundreds > 0) DE_UNITS_JOINED[hundreds] + "hundert" else ""
        val tail = when {
            rest == 0 -> ""
            rest == 1 -> "eins"
            rest < 20 -> DE_SMALL[rest]
            rest % 10 == 0 -> DE_TENS[rest / 10]
            else -> DE_UNITS_JOINED[rest % 10] + "und" + DE_TENS[rest / 10]
        }
        return head + tail
    }

    fun english(n: Int): String {
        require(n in MIN..MAX)
        val hundreds = n / 100
        val rest = n % 100
        val tail = when {
            rest == 0 -> ""
            rest < 20 -> EN_SMALL[rest]
            rest % 10 == 0 -> EN_TENS[rest / 10]
            else -> EN_TENS[rest / 10] + "-" + EN_SMALL[rest % 10]
        }
        return when {
            hundreds == 0 -> tail
            tail.isEmpty() -> EN_SMALL[hundreds] + " hundred"
            else -> EN_SMALL[hundreds] + " hundred " + tail
        }
    }

    // "ein" inside a word (einhundert, einundzwanzig), "eins" on its own.
    private val DE_UNITS_JOINED = listOf("", "ein", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun")
    private val DE_SMALL = listOf(
        "", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun",
        "zehn", "elf", "zwölf", "dreizehn", "vierzehn", "fünfzehn", "sechzehn", "siebzehn", "achtzehn", "neunzehn",
    )
    private val DE_TENS = listOf("", "zehn", "zwanzig", "dreißig", "vierzig", "fünfzig", "sechzig", "siebzig", "achtzig", "neunzig")
    private val EN_SMALL = listOf(
        "", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    private val EN_TENS = listOf("", "ten", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
}
