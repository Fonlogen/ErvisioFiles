package it.ervisio.files.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import it.ervisio.files.domain.FileKind
import it.ervisio.files.domain.FileTypes
import java.io.File

object FileOpener {
    /** Kinds shown by the built-in viewer. */
    fun hasInternalViewer(name: String): Boolean = when (FileTypes.kindOf(name)) {
        FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO, FileKind.TEXT, FileKind.CODE, FileKind.PDF -> true
        else -> false
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)

    /** Opens a local file with an external app. Returns false when no app can handle it. */
    fun openExternal(context: Context, file: File): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uriFor(context, file), FileTypes.mimeOf(file.name))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(Intent.createChooser(intent, "Apri con").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
        } catch (e: ActivityNotFoundException) { false }
    }

    fun share(context: Context, files: List<File>) {
        if (files.isEmpty()) return
        val uris = ArrayList(files.map { uriFor(context, it) })
        val mime = files.map { FileTypes.mimeOf(it.name) }.distinct().let { if (it.size == 1) it[0] else "*/*" }
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris[0]) }
        else Intent(Intent.ACTION_SEND_MULTIPLE).apply { putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) }
        intent.type = mime
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, "Condividi").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
