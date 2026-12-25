package app.readingclock.domain

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The rules for automatic backups: what they are called, when a new one is due and
 * which old ones go. Copies are known by their id in the folder, listed oldest first as they were
 * written, so a wrong clock or another time zone can't make a new copy look old.
 */
object AutoCopies {
    const val KEEP = 4

    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss", Locale.US)
    /** Copies from before the app was renamed (1.0) count too, so they are still cleared away. */
    private val pattern = Regex("""(?:sessions|reading-clock)-auto-\d{4}-\d{2}-\d{2}-\d{6}\.zip""")

    fun isName(name: String): Boolean = pattern.matches(name)

    /** A name not in [taken], so the folder never has to make up a "(1)". */
    fun name(at: LocalDateTime, taken: Collection<String>): String =
        generateSequence(at) { it.plusSeconds(1) }
            .map { "sessions-auto-${it.format(stamp)}.zip" }
            .first { it !in taken }

    /** A copy is due when something changed since the last one, or the last one is no longer there. */
    fun due(written: List<String>, present: Set<String>, savedFingerprint: String?, fingerprint: String): Boolean =
        written.lastOrNull() !in present || savedFingerprint != fingerprint

    /**
     * The copies to delete. Only files this app wrote ([written]) that still have an automatic name
     * in [present] (id to name) count, so a file the user saved or renamed is neither deleted nor counted.
     */
    fun toDelete(written: List<String>, present: Map<String, String>): List<String> =
        written.filter { id -> present[id]?.let(::isName) == true }.dropLast(KEEP)
}

/** Why an automatic backup failed, as far as it helps the user. */
enum class BackupFailure {
    FOLDER, SPACE, OTHER;

    companion object {
        /** [folderOk]: whether the folder could still be opened after the failure. */
        fun of(error: Throwable, folderOk: Boolean): BackupFailure {
            val full = generateSequence(error) { it.cause }.take(10).any { e ->
                e.message.orEmpty().let { "ENOSPC" in it || "No space left" in it }
            }
            return if (full) SPACE else if (!folderOk) FOLDER else OTHER
        }
    }
}
