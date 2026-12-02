package com.sureshsoudararajan.yaazh.core.common

import java.io.File

object PathValidator {
    private val invalidNameChars = Regex("[\\x00-\\x1F/*?\"<>|:]")

    fun isSafeLocalFile(path: String): Boolean {
        if (path.isBlank()) return false
        if (path.contains('\u0000')) return false
        if (!path.startsWith('/')) return false
        if (path.split('/', '\\').any { it == ".." }) return false
        return runCatching {
            val file = File(path)
            file.isAbsolute && file.canonicalPath.startsWith("/")
        }.getOrDefault(false)
    }

    fun isWithinAllowedRoot(candidatePath: String, rootPath: String): Boolean {
        return runCatching {
            val candidateCanonical = File(candidatePath).canonicalFile.toPath().normalize()
            val rootCanonical = File(rootPath).canonicalFile.toPath().normalize()
            candidateCanonical.startsWith(rootCanonical)
        }.getOrDefault(false)
    }

    fun sanitizeFileName(rawName: String): String {
        val cleaned = rawName.replace(invalidNameChars, "_").trim().trim('.')
        return cleaned.ifBlank { "yaazh_export" }
    }

    fun extractExtension(pathOrName: String): String {
        val name = pathOrName.substringAfterLast('/').substringAfterLast('\\')
        val dotIndex = name.lastIndexOf('.')
        return if (dotIndex > 0 && dotIndex < name.lastIndex) {
            name.substring(dotIndex + 1).lowercase()
        } else {
            ""
        }
    }
}
