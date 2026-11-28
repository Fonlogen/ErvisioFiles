package it.ervisio.files.ui

import android.net.Uri
import it.ervisio.files.domain.Category
import it.ervisio.files.domain.SuggestionType

object Routes {
    const val CLEAN = "clean"
    const val BROWSE = "browse"
    const val NETWORK = "network"
    const val SHARE = "share"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val SAFE = "safe"
    const val FAVORITES = "favorites"
    const val FOLDER = "folder?src={src}&path={path}"
    const val CATEGORY = "category/{cat}"
    const val CONNECTION = "connection?id={id}"
    const val VIEWER = "viewer?src={src}&path={path}"
    const val CLEAN_REVIEW = "cleanReview/{type}"
    const val EDITOR = "editor?src={src}&path={path}"

    fun folder(src: String, path: String) = "folder?src=${Uri.encode(src)}&path=${Uri.encode(path)}"
    fun viewer(src: String, path: String) = "viewer?src=${Uri.encode(src)}&path=${Uri.encode(path)}"
    fun editor(src: String, path: String) = "editor?src=${Uri.encode(src)}&path=${Uri.encode(path)}"
    fun category(c: Category) = "category/${c.name}"
    fun connection(id: String?) = if (id == null) "connection" else "connection?id=${Uri.encode(id)}"
    fun cleanReview(t: SuggestionType) = "cleanReview/${t.name}"
}
