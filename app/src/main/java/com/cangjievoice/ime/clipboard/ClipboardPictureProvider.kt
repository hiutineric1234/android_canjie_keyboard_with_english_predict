package com.cangjievoice.ime.clipboard

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.cangjievoice.ime.BuildConfig
import java.io.FileNotFoundException
import java.io.FileOutputStream

/** Non-exported. Android grants read access only to the exact selected image URI. */
class ClipboardPictureProvider : ContentProvider() {
    override fun onCreate() = true

    private fun name(uri: Uri): String? {
        if (BuildConfig.BUILD_TYPE == "offline") return null
        val id = uri.lastPathSegment ?: return null
        if (PictureRecord.mime(id) == null) return null
        val authority = requireNotNull(context).packageName + ".clipboard.pictures"
        return id.takeIf { uri.toString() == "content://$authority/$it" }
    }

    override fun getType(uri: Uri) = name(uri)?.let(PictureRecord::mime)

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?,
    ): Cursor? {
        val id = name(uri) ?: return null
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            val row = newRow()
            for (col in columns) {
                row.add(if (col == OpenableColumns.DISPLAY_NAME) "clipboard." + id.substringAfterLast('.') else null)
            }
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        val id = name(uri) ?: throw FileNotFoundException()
        return openPipeHelper(uri, requireNotNull(PictureRecord.mime(id)), null, id) { output, _, _, _, _ ->
            // openPipeHelper executes the writer off the caller's thread and owns the descriptor.
            try {
                val bytes = ClipboardPictures(requireNotNull(context)).original(id)
                try {
                    FileOutputStream(output.fileDescriptor).write(bytes)
                } finally {
                    bytes.fill(0)
                }
            } catch (_: Exception) {
                // A revoked or deleted image, unavailable key or canceled reader yields no further data.
            }
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
}
