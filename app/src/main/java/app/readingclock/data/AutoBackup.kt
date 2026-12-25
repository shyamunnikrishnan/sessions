package app.readingclock.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.readingclock.ReadingClockApp
import app.readingclock.domain.AutoCopies
import app.readingclock.domain.BackupFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * Saves a backup to a folder the user picked, about once a week and only when something changed.
 * The files are the same as those from "Save a backup".
 */
class AutoBackup(private val context: Context, private val prefs: AppPrefs, private val backup: Backup) {
    /** One run or change of folder at a time. */
    private val mutex = Mutex()
    private val resolver get() = context.contentResolver

    /** Switches to [folder] and saves the first copy there. False if that copy failed; Settings then says why. */
    suspend fun turnOn(folder: Uri): Boolean = exclusive {
        // Before anything else changes: if the folder can't be kept, the old one stays.
        resolver.takePersistableUriPermission(folder, ACCESS)
        val old = prefs.autoBackup.first().folder
        prefs.setAutoBackupFolder(folder.toString(), folderName(folder))
        if (old != null && old != folder.toString()) release(old)
        schedule()
        save()
    }

    /** The files already saved stay where they are. */
    suspend fun turnOff() = exclusive {
        val old = prefs.autoBackup.first().folder
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        prefs.setAutoBackupFolder(null, null)
        old?.let(::release)
    }

    /** Saves a copy if one is due. False if that failed; the failure is kept for Settings and Today. */
    suspend fun run(): Boolean = exclusive { save() }

    private suspend fun save(): Boolean {
        val state = prefs.autoBackup.first()
        val folder = state.folder?.let(Uri::parse) ?: return true
        try {
            // Also when nothing changed, so a folder that has gone is noticed.
            var files = files(folder)
            state.unfinished?.let { id ->
                // A run that was cut off left half a file with the name of a good one.
                if (files[id]?.let(AutoCopies::isName) == true) delete(id)
                files = files - id
            }
            val fingerprint = backup.fingerprint()
            if (AutoCopies.due(state.copies, files.keys, state.fingerprint, fingerprint)) {
                val parent = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
                val target = DocumentsContract.createDocument(
                    resolver, parent, "application/zip", AutoCopies.name(LocalDateTime.now(), files.values),
                ) ?: throw IOException("Couldn't make the file")
                prefs.setAutoBackupUnfinished(target.toString())
                val saved = backup.save(target, readBack = true)
                prefs.autoBackupSaved(target.toString(), System.currentTimeMillis(), saved.fingerprint)
            } else {
                prefs.autoBackupUpToDate()
            }
        } catch (e: Exception) {
            val folderOk = runCatching { files(folder) }.isSuccess
            prefs.autoBackupFailed(BackupFailure.of(e, folderOk))
            return false
        }
        // The new copy is safe. If an old one can't be deleted now, the next run tries again.
        runCatching { AutoCopies.toDelete(prefs.autoBackup.first().copies, files(folder)).forEach(::delete) }
        return true
    }

    /** The files in the folder: document URI to name. Throws if the folder can't be read. */
    private fun files(folder: Uri): Map<String, String> {
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        val cursor = resolver.query(children, columns, null, null, null) ?: throw IOException("Couldn't open the folder")
        return cursor.use {
            buildMap {
                while (it.moveToNext()) {
                    put(DocumentsContract.buildDocumentUriUsingTree(folder, it.getString(0)).toString(), it.getString(1).orEmpty())
                }
            }
        }
    }

    private fun delete(id: String) {
        runCatching { DocumentsContract.deleteDocument(resolver, Uri.parse(id)) }
    }

    private fun folderName(folder: Uri): String? = runCatching {
        val doc = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        resolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    /** Fails harmlessly when the permission is already gone, as after deleting the folder. */
    private fun release(folder: String) {
        runCatching { resolver.releasePersistableUriPermission(Uri.parse(folder), ACCESS) }
    }

    private fun schedule() {
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(7, TimeUnit.DAYS)
            .setInitialDelay(7, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.REPLACE, request)
    }

    /** Never cut short halfway by the caller or by WorkManager: it takes a second or two. */
    private suspend fun <T> exclusive(block: suspend () -> T): T =
        withContext(Dispatchers.IO + NonCancellable) { mutex.withLock { block() } }

    companion object {
        const val WORK = "auto-backup"
        private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}

/** A failed run isn't retried early: it is shown in the app, and the next week's run tries again. */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as ReadingClockApp).portability.autoBackup.run()
        return Result.success()
    }
}
