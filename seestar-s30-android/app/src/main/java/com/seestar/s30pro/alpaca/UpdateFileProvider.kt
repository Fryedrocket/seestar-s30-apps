package com.seestar.s30pro.alpaca

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Minimal zero-dependency ContentProvider to share the downloaded update APK
 * with Android's system Package Installer without requiring AndroidX FileProvider.
 */
class UpdateFileProvider : ContentProvider() {
    companion object {
        const val UPDATE_DIR_NAME = "updates"
        const val UPDATE_APK_NAME = "update.apk"
        const val APK_MIME = "application/vnd.android.package-archive"

        fun apkUri(authority: String): Uri =
            Uri.parse("content://$authority/$UPDATE_DIR_NAME/$UPDATE_APK_NAME")
    }

    override fun onCreate(): Boolean = true

    private fun resolveUpdateFile(uri: Uri): File {
        val ctx = context ?: throw FileNotFoundException("Missing context")
        if (uri.path != "/$UPDATE_DIR_NAME/$UPDATE_APK_NAME") {
            throw FileNotFoundException("Unsupported update URI")
        }
        val base = File(ctx.cacheDir, UPDATE_DIR_NAME).canonicalFile
        val target = File(base, UPDATE_APK_NAME).canonicalFile
        if (target.parentFile != base || !target.exists() || !target.isFile) {
            throw FileNotFoundException("Update APK not found")
        }
        return target
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val file = resolveUpdateFile(uri)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols, 1)
        val row = Array<Any?>(cols.size) { idx ->
            when (cols[idx]) {
                OpenableColumns.DISPLAY_NAME -> UPDATE_APK_NAME
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    override fun getType(uri: Uri): String = APK_MIME

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Read-only provider")
        val file = resolveUpdateFile(uri)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
