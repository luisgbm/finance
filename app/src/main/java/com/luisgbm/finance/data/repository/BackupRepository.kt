package com.luisgbm.finance.data.repository

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.room.RoomDatabase
import com.luisgbm.finance.data.local.BackupFileReader
import com.luisgbm.finance.data.local.DatabaseContents
import com.luisgbm.finance.data.local.FinanceDatabase
import com.luisgbm.finance.data.local.InvalidBackupException
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Saves the whole database to a file the user chooses, and loads it back. */
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: FinanceDatabase,
    private val reportOptions: ReportOptionsRepository,
    private val collapsedGroups: CollapsedGroupsRepository,
) {
    /** Writes a complete SQLite database to [target], replacing what it held. */
    suspend fun export(target: Uri) = withTempFile { file ->
        // Copying the live file could miss recent changes, which SQLite keeps in a separate log.
        val copy = Room.databaseBuilder(context, FinanceDatabase::class.java, file.path)
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .build()
        try {
            copy.backupDao().replaceAll(database.backupDao().readAll())
        } finally {
            copy.close()
        }
        val output = context.contentResolver.openOutputStream(target, "wt") ?: throw FileNotFoundException("$target")
        output.use { out -> file.inputStream().use { it.copyTo(out) } }
    }

    /** Reads and checks [source] without changing anything. Throws [InvalidBackupException] if it is unusable. */
    suspend fun read(source: Uri): DatabaseContents = withTempFile { file ->
        val input = context.contentResolver.openInputStream(source) ?: throw FileNotFoundException("$source")
        input.use { it.copyDatabaseTo(file) }
        BackupFileReader(file).read()
    }

    /** Replaces everything in the app with [contents]. */
    suspend fun restore(contents: DatabaseContents) = withContext(NonCancellable) {
        try {
            database.backupDao().replaceAll(contents)
        } catch (e: SQLiteConstraintException) {
            throw InvalidBackupException(BackupFileReader.DAMAGED, e)
        }
        // These refer to the ids of the accounts, categories and groups that were just replaced.
        reportOptions.clear()
        collapsedGroups.clear()
    }

    /** Checks the start of the file first, so that picking a huge video by mistake doesn't copy it. */
    private fun InputStream.copyDatabaseTo(file: File) {
        val header = ByteArray(SQLITE_HEADER.size)
        var read = 0
        while (read < header.size) {
            val count = read(header, read, header.size - read)
            if (count < 0) break
            read += count
        }
        if (!header.contentEquals(SQLITE_HEADER)) throw InvalidBackupException(BackupFileReader.NOT_A_BACKUP)
        file.outputStream().use {
            it.write(header)
            copyTo(it)
        }
    }

    /** Finishes even if the user leaves the screen, so an export is never cut short. */
    private suspend fun <T> withTempFile(block: suspend (File) -> T): T = withContext(NonCancellable + Dispatchers.IO) {
        val file = File.createTempFile("backup", ".db", context.cacheDir)
        try {
            block(file)
        } finally {
            SQLiteDatabase.deleteDatabase(file)
        }
    }

    private companion object {
        val SQLITE_HEADER = "SQLite format 3\u0000".toByteArray()
    }
}
