package it.ervisio.files.domain

/** Templates offered when creating a new file. */
enum class FileTemplate(val extension: String, val content: String) {
    TEXT("txt", ""),
    MARKDOWN("md", "# \n"),
    JSON("json", "{\n  \n}\n"),
    HTML("html", "<!doctype html>\n<html>\n<head>\n  <meta charset=\"utf-8\">\n  <title></title>\n</head>\n<body>\n\n</body>\n</html>\n"),
    CSV("csv", ""),
    EMPTY("", "");

    /** Builds the file name from what the user typed, adding this template's extension if missing. */
    fun fileName(typed: String): String {
        val t = typed.trim()
        if (extension.isEmpty() || t.endsWith(".$extension", ignoreCase = true)) return t
        return if (t.contains('.') && this == TEXT) t else "$t.$extension"
    }
}
