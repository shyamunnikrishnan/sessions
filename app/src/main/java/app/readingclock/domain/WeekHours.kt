package app.readingclock.domain

/** Hours a week as typed, such as "1.5" or "1,5", and the whole minutes they are kept as. */
object WeekHours {
    /** What can be kept: half an hour to 99 hours. */
    val MINUTES = 30..99 * 60

    private val TYPED = Regex("""\d{0,2}([.,]\d{0,2})?""")

    /** Whether the field takes [text]: up to two digits, and up to two more after a point or a comma. */
    fun fits(text: String): Boolean = TYPED.matches(text) && text.all { it.code < 128 }

    /** The minutes [text] stands for, to the nearest one; null when it is no number, or less or more than can be kept. */
    fun minutes(text: String): Int? {
        if (!fits(text) || text.none { it.isDigit() }) return null
        val parts = text.split('.', ',')
        val hundredths = parts[0].ifEmpty { "0" }.toInt() * 100 + parts.getOrElse(1) { "" }.padEnd(2, '0').toInt()
        return ((hundredths * 60 + 50) / 100).takeIf { it in MINUTES }
    }

    /** [minutes] in hours for the field, without needless zeros: "4", "1.5". */
    fun text(minutes: Int, separator: Char = '.'): String {
        val hundredths = (minutes * 100 + 30) / 60
        val decimals = "${hundredths % 100}".padStart(2, '0').trimEnd('0')
        return "${hundredths / 100}" + if (decimals.isEmpty()) "" else "$separator$decimals"
    }

    /** For backups, which apps up to 2.0.1 read in whole hours from 1 to 99. */
    fun wholeHours(minutes: Int): Int = ((minutes + 30) / 60).coerceIn(1, 99)
}
