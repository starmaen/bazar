package com.bazar.app.backup

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.bazar.app.data.AppDatabase
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BackupManager {

    fun exportsDir(context: Context): File {
        val dir = File(context.filesDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun stamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    /** Saves bytes to app internal exports folder and to public Downloads. Returns a readable location. */
    fun saveFile(context: Context, fileName: String, mime: String, bytes: ByteArray): String {
        val internal = File(exportsDir(context), fileName)
        internal.writeBytes(bytes)
        val publicLocation = try {
            saveToDownloads(context, fileName, mime, bytes)
        } catch (e: Exception) {
            null
        }
        return if (publicLocation != null) publicLocation else internal.absolutePath
    }

    private fun saveToDownloads(context: Context, fileName: String, mime: String, bytes: ByteArray): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Bazar")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return null
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            return "التنزيلات/Bazar/$fileName"
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Bazar")
            if (!dir.exists() && !dir.mkdirs()) return null
            val file = File(dir, fileName)
            file.writeBytes(bytes)
            return file.absolutePath
        }
    }

    fun shareFile(context: Context, file: File, mime: String, title: String) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareText(context: Context, text: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_SUBJECT, title)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    /** Writes a copy of the database bytes to app cache for sharing. */
    fun cacheFile(context: Context, fileName: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, "shared")
        if (!dir.exists()) dir.mkdirs()
        val f = File(dir, fileName)
        f.writeBytes(bytes)
        return f
    }

    // ---------------- Database backup / restore ----------------
    fun exportDatabase(context: Context, db: AppDatabase): File {
        try {
            db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        } catch (_: Exception) {
        }
        val dbFile = context.getDatabasePath(AppDatabase.DB_NAME)
        val bytes = dbFile.readBytes()
        val name = "bazar_backup_${stamp()}.db"
        internalCopy(context, name, bytes)
        try {
            saveToDownloads(context, name, "application/octet-stream", bytes)
        } catch (_: Exception) {
        }
        val out = File(exportsDir(context), name)
        out.writeBytes(bytes)
        return out
    }

    fun exportDatabaseBytes(context: Context, db: AppDatabase): ByteArray {
        try {
            db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        } catch (_: Exception) {
        }
        return context.getDatabasePath(AppDatabase.DB_NAME).readBytes()
    }

    private fun internalCopy(context: Context, name: String, bytes: ByteArray) {
        File(exportsDir(context), name).writeBytes(bytes)
    }

    fun validateDb(context: Context, bytes: ByteArray): String? {
        if (bytes.size < 100) return "الملف صغير جداً وليس نسخة قاعدة بيانات"
        val header = String(bytes, 0, 16, Charsets.US_ASCII)
        if (header != "SQLite format 3\u0000") return "الملف ليس نسخة قاعدة بيانات صالحة"
        val tmp = File(context.cacheDir, "restore_check_${System.currentTimeMillis()}.db")
        tmp.writeBytes(bytes)
        return try {
            val d = SQLiteDatabase.openDatabase(tmp.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            var ok = true
            d.rawQuery("PRAGMA integrity_check", null).use { c ->
                if (c.moveToFirst()) ok = c.getString(0).equals("ok", ignoreCase = true)
            }
            var hasTable = false
            d.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='invoices'", null).use { c ->
                hasTable = c.count > 0
            }
            d.close()
            when {
                !ok -> "النسخة الاحتياطية تالفة"
                !hasTable -> "الملف لا يحتوي على بيانات تطبيق بازار"
                else -> null
            }
        } catch (e: Exception) {
            "تعذر قراءة النسخة: ${e.message}"
        } finally {
            tmp.delete()
        }
    }

    /** Replaces the database file with the backup. The app must be restarted after this. */
    fun restoreDatabase(context: Context, bytes: ByteArray) {
        // keep safety copy of current DB
        try {
            val db = AppDatabase.get(context)
            val currentBytes = exportDatabaseBytes(context, db)
            File(exportsDir(context), "before_restore_${stamp()}.db").writeBytes(currentBytes)
        } catch (_: Exception) {
        }
        AppDatabase.close()
        val dbFile = context.getDatabasePath(AppDatabase.DB_NAME)
        dbFile.parentFile?.mkdirs()
        dbFile.writeBytes(bytes)
        File(dbFile.absolutePath + "-wal").delete()
        File(dbFile.absolutePath + "-shm").delete()
        AppDatabase.get(context) // reopen fresh
    }
}
