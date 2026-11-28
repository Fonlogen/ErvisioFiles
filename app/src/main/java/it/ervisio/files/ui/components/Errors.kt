package it.ervisio.files.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import it.ervisio.files.R
import it.ervisio.files.vfs.VfsError
import it.ervisio.files.vfs.VfsException

fun VfsError.messageRes(): Int = when (this) {
    VfsError.GENERIC -> R.string.err_generic
    VfsError.NOT_FOUND -> R.string.err_not_found
    VfsError.PERMISSION_DENIED -> R.string.err_permission
    VfsError.AUTH_FAILED -> R.string.err_auth
    VfsError.UNKNOWN_HOST -> R.string.err_unknown_host
    VfsError.TIMEOUT -> R.string.err_timeout
    VfsError.CONNECTION_REFUSED -> R.string.err_refused
    VfsError.ALREADY_EXISTS -> R.string.err_exists
    VfsError.HOST_KEY_CHANGED -> R.string.err_host_key
    VfsError.TLS -> R.string.err_tls
    VfsError.SHARE_NOT_FOUND -> R.string.err_share_not_found
    VfsError.NOT_A_SHARE -> R.string.err_not_a_share
    VfsError.CONFLICT -> R.string.err_conflict
    VfsError.NO_SPACE -> R.string.err_no_space
    VfsError.READ_ONLY -> R.string.err_read_only
    VfsError.PASSWORD_REQUIRED -> R.string.err_password_required
    VfsError.WRONG_PASSWORD -> R.string.err_wrong_password
    VfsError.UNSUPPORTED_ARCHIVE -> R.string.err_unsupported_archive
    VfsError.COPY_INTO_ITSELF -> R.string.err_copy_into_itself
    VfsError.INVALID_NAME -> R.string.err_invalid_name
}

/** Translated, user-facing message for any error thrown by file operations. */
@Composable
fun errorText(t: Throwable?): String {
    val e = t as? VfsException
        ?: return t?.message?.let { stringResource(R.string.err_generic_detail, it) } ?: stringResource(R.string.err_generic)
    val base = stringResource(e.error.messageRes())
    val showDetail = e.detail != null && e.error in setOf(
        VfsError.GENERIC, VfsError.UNKNOWN_HOST, VfsError.SHARE_NOT_FOUND, VfsError.NOT_A_SHARE, VfsError.UNSUPPORTED_ARCHIVE,
    )
    return if (showDetail) "$base: ${e.detail}" else base
}
