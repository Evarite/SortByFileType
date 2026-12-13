package com.plugin.sort.model

import com.intellij.icons.AllIcons
import javax.swing.Icon

/**
 * Built-in file type categories recognized by Sort by File Type.
 *
 * The default enum declaration order defines the default sorting priority
 * (top to bottom in Rider's Explorer views).
 */
enum class FileTypeCategory(
    val id: String,
    val displayName: String,
    val description: String,
    val badge: String,
) {
    ATTRIBUTE(
        id = "ATTRIBUTE",
        displayName = "Attributes",
        description = "C# attribute classes ([AttributeUsage] or inheriting *Attribute)",
        badge = "A",
    ),
    INTERFACE(
        id = "INTERFACE",
        displayName = "Interfaces",
        description = "C# interfaces (interface)",
        badge = "I",
    ),
    ABSTRACT_CLASS(
        id = "ABSTRACT_CLASS",
        displayName = "Abstract Classes",
        description = "C# abstract classes (abstract class)",
        badge = "AC",
    ),
    STATIC_CLASS(
        id = "STATIC_CLASS",
        displayName = "Static Classes",
        description = "C# static classes (static class)",
        badge = "SC",
    ),
    CLASS(
        id = "CLASS",
        displayName = "Classes",
        description = "C# classes (class, sealed class, partial class)",
        badge = "C",
    ),
    RECORD(
        id = "RECORD",
        displayName = "Records",
        description = "C# records (record, record class, record struct)",
        badge = "R",
    ),
    STRUCT(
        id = "STRUCT",
        displayName = "Structs",
        description = "C# structs (struct, readonly struct, ref struct)",
        badge = "S",
    ),
    ENUM(
        id = "ENUM",
        displayName = "Enums",
        description = "C# enumerations (enum)",
        badge = "E",
    ),
    DELEGATE(
        id = "DELEGATE",
        displayName = "Delegates",
        description = "C# top-level delegates (delegate)",
        badge = "D",
    ),
    OTHER_CS(
        id = "OTHER_CS",
        displayName = "Other C# Files",
        description = "C# files without a primary type declaration (top-level statements, AssemblyInfo, etc.)",
        badge = "CS",
    ),
    OTHER_FILES(
        id = "OTHER_FILES",
        displayName = "Other Files",
        description = "Non-C# files (.json, .asmdef, .shader, .xml, etc.)",
        badge = "*",
    );

    fun icon(): Icon = when (this) {
        ATTRIBUTE -> AllIcons.Nodes.Annotationtype
        INTERFACE -> AllIcons.Nodes.Interface
        ABSTRACT_CLASS -> AllIcons.Nodes.AbstractClass
        STATIC_CLASS -> AllIcons.Nodes.Class
        CLASS -> AllIcons.Nodes.Class
        RECORD -> AllIcons.Nodes.Record
        STRUCT -> AllIcons.Nodes.Type
        ENUM -> AllIcons.Nodes.Enum
        DELEGATE -> AllIcons.Nodes.Lambda
        OTHER_CS -> AllIcons.FileTypes.Any_type
        OTHER_FILES -> AllIcons.FileTypes.Unknown
    }

    companion object {
        private val byId: Map<String, FileTypeCategory> = entries.associateBy { it.id }

        fun fromId(id: String): FileTypeCategory? = byId[id]
    }
}

/**
 * A single configurable entry in the user's sort order list.
 *
 * Supports three rule kinds, evaluated top-to-bottom (first matching enabled rule wins):
 * 1. Built-in [FileTypeCategory] (both [customExtension] and [nameKeywords] are blank)
 * 2. Custom file extension rule ([customExtension] is non-blank, e.g. "asmdef")
 * 3. File name keyword rule ([nameKeywords] is non-blank, comma-separated, e.g. "Manager, Controller")
 */
data class SortOrderEntry(
    var id: String = "",
    var displayName: String = "",
    var customExtension: String = "",
    var nameKeywords: String = "",
    var enabled: Boolean = true,
) {
    val isCustomExtension: Boolean
        get() = customExtension.isNotBlank()

    val isNameKeyword: Boolean
        get() = nameKeywords.isNotBlank()

    val isCustomRule: Boolean
        get() = isCustomExtension || isNameKeyword

    fun normalizedExtension(): String =
        customExtension.trim().lowercase().removePrefix(".")

    fun parsedKeywords(): List<String> =
        nameKeywords.split(',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun matchesFileName(fileNameWithoutExtension: String): Boolean {
        if (!isNameKeyword) return false
        return parsedKeywords().any { keyword ->
            fileNameWithoutExtension.contains(keyword, ignoreCase = true)
        }
    }

    fun builtInCategory(): FileTypeCategory? =
        if (isCustomRule) null else FileTypeCategory.fromId(id)

    fun description(): String = when {
        isNameKeyword -> {
            val kws = parsedKeywords().joinToString(", ") { "\"$it\"" }
            "Files whose name contains $kws"
        }
        isCustomExtension -> "Files with extension .${normalizedExtension()}"
        else -> builtInCategory()?.description ?: ""
    }

    fun icon(): Icon = when {
        isNameKeyword -> AllIcons.Nodes.Tag
        isCustomExtension -> AllIcons.FileTypes.Custom
        else -> builtInCategory()?.icon() ?: AllIcons.FileTypes.Unknown
    }

    fun copyEntry(): SortOrderEntry = SortOrderEntry(
        id = id,
        displayName = displayName,
        customExtension = customExtension,
        nameKeywords = nameKeywords,
        enabled = enabled,
    )

    companion object {
        fun fromCategory(category: FileTypeCategory, enabled: Boolean = true): SortOrderEntry =
            SortOrderEntry(
                id = category.id,
                displayName = category.displayName,
                customExtension = "",
                nameKeywords = "",
                enabled = enabled,
            )

        fun forExtension(extension: String, displayName: String? = null, enabled: Boolean = true): SortOrderEntry {
            val normalized = extension.trim().lowercase().removePrefix(".")
            return SortOrderEntry(
                id = "EXT:$normalized",
                displayName = displayName?.takeIf { it.isNotBlank() } ?: ".$normalized Files",
                customExtension = normalized,
                nameKeywords = "",
                enabled = enabled,
            )
        }

        fun forKeywords(keywords: String, displayName: String? = null, enabled: Boolean = true): SortOrderEntry {
            val cleaned = keywords.split(',', ';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val joined = cleaned.joinToString(", ")
            val idKey = cleaned.joinToString("|") { it.lowercase() }
            val defaultLabel = if (cleaned.size == 1) "${cleaned.first()}s" else joined
            return SortOrderEntry(
                id = "KW:$idKey",
                displayName = displayName?.takeIf { it.isNotBlank() } ?: defaultLabel,
                customExtension = "",
                nameKeywords = joined,
                enabled = enabled,
            )
        }

        fun defaultEntries(): List<SortOrderEntry> =
            FileTypeCategory.entries.map { fromCategory(it) }
    }
}
