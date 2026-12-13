package com.plugin.sort.classifier

import com.intellij.openapi.vfs.VirtualFile
import com.plugin.sort.model.FileTypeCategory
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

/**
 * Fast, dependency-free C# primary declaration classifier with VFS modification-stamp caching.
 *
 * Uses a lightweight lexical scanner that skips comments, strings, char literals, and preprocessor
 * directives, and inspects top-level / namespace-level C# type declarations. This avoids coupling
 * to internal Rider backend PSI APIs so the plugin stays fast and compatible across Rider releases.
 */
object CSharpFileClassifier {

    private const val MAX_CACHE_ENTRIES = 8192
    private const val MAX_BYTES_TO_SCAN = 256 * 1024 // 256 KB safety limit

    private data class CacheEntry(
        val modificationStamp: Long,
        val length: Long,
        val category: FileTypeCategory,
    )

    private data class DetectedDeclaration(
        val name: String,
        val category: FileTypeCategory,
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    private val MODIFIERS = setOf(
        "public", "private", "protected", "internal",
        "static", "abstract", "sealed", "partial",
        "readonly", "ref", "unsafe", "new", "file", "extern",
    )

    fun classify(file: VirtualFile): FileTypeCategory {
        if (file.isDirectory) return FileTypeCategory.OTHER_FILES
        val ext = file.extension?.lowercase()
        if (ext != "cs") return FileTypeCategory.OTHER_FILES

        val path = file.path
        val stamp = file.modificationStamp
        val length = file.length
        cache[path]?.let { cached ->
            if (cached.modificationStamp == stamp && cached.length == length) {
                return cached.category
            }
        }

        val category = try {
            val content = readFileHead(file)
            classifySource(content, file.nameWithoutExtension)
        } catch (_: Exception) {
            FileTypeCategory.OTHER_CS
        }

        if (cache.size >= MAX_CACHE_ENTRIES) {
            cache.clear()
        }
        cache[path] = CacheEntry(stamp, length, category)
        return category
    }

    fun invalidate(path: String) {
        cache.remove(path)
    }

    fun clearCache() {
        cache.clear()
    }

    /**
     * Classifies raw C# source text. Public for direct unit testing.
     */
    fun classifySource(source: String, fileNameWithoutExtension: String = ""): FileTypeCategory {
        if (source.isBlank()) return FileTypeCategory.OTHER_CS

        val tokens = tokenize(source)
        if (tokens.isEmpty()) return FileTypeCategory.OTHER_CS

        val declarations = extractTopLevelDeclarations(tokens)
        if (declarations.isEmpty()) return FileTypeCategory.OTHER_CS

        // If multiple top-level types exist, prefer the one matching the file name.
        if (fileNameWithoutExtension.isNotBlank()) {
            declarations.firstOrNull { it.name.equals(fileNameWithoutExtension, ignoreCase = true) }?.let {
                return it.category
            }
        }

        return declarations.first().category
    }

    private fun readFileHead(file: VirtualFile): String {
        file.inputStream.use { stream ->
            val limit = minOf(file.length.coerceAtLeast(0L), MAX_BYTES_TO_SCAN.toLong()).toInt()
            val bytes = if (limit > 0) stream.readNBytes(limit) else stream.readNBytes(MAX_BYTES_TO_SCAN)
            return String(bytes, StandardCharsets.UTF_8)
        }
    }

    private enum class TokenKind { IDENT, SYMBOL }
    private data class Token(val kind: TokenKind, val text: String)

    /**
     * Lexical scanner that strips comments, strings (regular, verbatim, raw, interpolated),
     * char literals, and preprocessor directives, leaving identifiers and punctuation symbols.
     */
    private fun tokenize(source: String): List<Token> {
        val tokens = ArrayList<Token>(256)
        val n = source.length
        var i = 0

        // Skip UTF-8 BOM if present
        if (n > 0 && source[0] == '\uFEFF') i = 1

        while (i < n) {
            val c = source[i]

            // Whitespace
            if (c.isWhitespace()) {
                i++
                continue
            }

            // Single-line comment
            if (c == '/' && i + 1 < n && source[i + 1] == '/') {
                i += 2
                while (i < n && source[i] != '\n') i++
                continue
            }

            // Multi-line comment
            if (c == '/' && i + 1 < n && source[i + 1] == '*') {
                i += 2
                while (i + 1 < n && !(source[i] == '*' && source[i + 1] == '/')) i++
                i = (i + 2).coerceAtMost(n)
                continue
            }

            // Preprocessor directive (#region, #if, #pragma, etc.)
            if (c == '#') {
                while (i < n && source[i] != '\n') i++
                continue
            }

            // Raw string literal (""" ... """)
            if (c == '"' && i + 2 < n && source[i + 1] == '"' && source[i + 2] == '"') {
                var quoteCount = 0
                while (i < n && source[i] == '"') {
                    quoteCount++
                    i++
                }
                while (i < n) {
                    if (source[i] == '"') {
                        var closeCount = 0
                        while (i < n && source[i] == '"') {
                            closeCount++
                            i++
                        }
                        if (closeCount >= quoteCount) break
                    } else {
                        i++
                    }
                }
                continue
            }

            // Verbatim string literal (@"..." or $@"..." or @$"...")
            if ((c == '@' && i + 1 < n && source[i + 1] == '"') ||
                (c == '$' && i + 2 < n && source[i + 1] == '@' && source[i + 2] == '"') ||
                (c == '@' && i + 2 < n && source[i + 1] == '$' && source[i + 2] == '"')
            ) {
                while (i < n && source[i] != '"') i++
                i++ // skip opening "
                while (i < n) {
                    if (source[i] == '"') {
                        if (i + 1 < n && source[i + 1] == '"') {
                            i += 2 // escaped ""
                        } else {
                            i++
                            break
                        }
                    } else {
                        i++
                    }
                }
                continue
            }

            // Regular or interpolated string literal ("..." or $"...")
            if (c == '"' || (c == '$' && i + 1 < n && source[i + 1] == '"')) {
                if (c == '$') i++
                i++ // skip opening "
                while (i < n) {
                    if (source[i] == '\\') {
                        i += 2
                    } else if (source[i] == '"') {
                        i++
                        break
                    } else {
                        i++
                    }
                }
                continue
            }

            // Char literal ('a', '\n', etc.)
            if (c == '\'') {
                i++
                while (i < n) {
                    if (source[i] == '\\') {
                        i += 2
                    } else if (source[i] == '\'') {
                        i++
                        break
                    } else {
                        i++
                    }
                }
                continue
            }

            // Identifier or keyword (supporting verbatim @identifier)
            if (c.isLetter() || c == '_' || (c == '@' && i + 1 < n && (source[i + 1].isLetter() || source[i + 1] == '_'))) {
                val start = i
                if (c == '@') i++
                while (i < n && (source[i].isLetterOrDigit() || source[i] == '_')) i++
                tokens.add(Token(TokenKind.IDENT, source.substring(start, i).removePrefix("@")))
                continue
            }

            // Numbers (skip)
            if (c.isDigit()) {
                while (i < n && (source[i].isLetterOrDigit() || source[i] == '_' || source[i] == '.')) i++
                continue
            }

            // Punctuation / symbols
            tokens.add(Token(TokenKind.SYMBOL, c.toString()))
            i++
        }

        return tokens
    }

    private fun extractTopLevelDeclarations(tokens: List<Token>): List<DetectedDeclaration> {
        val result = mutableListOf<DetectedDeclaration>()
        val n = tokens.size
        var i = 0
        var braceDepth = 0
        // Track brace depths that belong to `namespace Foo { ... }` blocks so we inspect
        // declarations inside namespaces while skipping bodies of classes/structs/enums.
        val namespaceDepths = ArrayDeque<Int>()
        var currentModifiers = mutableSetOf<String>()
        var hasAttributeUsageAttr = false

        fun isAtDeclarationLevel(): Boolean =
            braceDepth == 0 || (namespaceDepths.isNotEmpty() && namespaceDepths.last() == braceDepth)

        while (i < n) {
            val tok = tokens[i]

            if (tok.kind == TokenKind.SYMBOL) {
                when (tok.text) {
                    "{" -> {
                        braceDepth++
                        currentModifiers.clear()
                        hasAttributeUsageAttr = false
                        i++
                    }
                    "}" -> {
                        if (namespaceDepths.isNotEmpty() && namespaceDepths.last() == braceDepth) {
                            namespaceDepths.removeLast()
                        }
                        braceDepth = (braceDepth - 1).coerceAtLeast(0)
                        currentModifiers.clear()
                        hasAttributeUsageAttr = false
                        i++
                    }
                    ";" -> {
                        currentModifiers.clear()
                        hasAttributeUsageAttr = false
                        i++
                    }
                    "[" -> {
                        // Scan attribute block [...] and check for [AttributeUsage(...)]
                        val attrEnd = findMatchingBracket(tokens, i, "[", "]")
                        if (isAtDeclarationLevel()) {
                            for (k in (i + 1) until attrEnd) {
                                val attrTok = tokens[k]
                                if (attrTok.kind == TokenKind.IDENT &&
                                    (attrTok.text == "AttributeUsage" || attrTok.text == "AttributeUsageAttribute")
                                ) {
                                    hasAttributeUsageAttr = true
                                }
                            }
                        }
                        i = (attrEnd + 1).coerceAtMost(n)
                    }
                    else -> i++
                }
                continue
            }

            // If we are inside a type body (not top-level or namespace-level), just skip tokens until braces close
            if (!isAtDeclarationLevel()) {
                i++
                continue
            }

            val word = tok.text

            // Handle `namespace Foo.Bar { ... }` or file-scoped `namespace Foo.Bar;`
            if (word == "namespace") {
                currentModifiers.clear()
                hasAttributeUsageAttr = false
                i++
                while (i < n && !(tokens[i].kind == TokenKind.SYMBOL && (tokens[i].text == "{" || tokens[i].text == ";"))) {
                    i++
                }
                if (i < n && tokens[i].text == "{") {
                    braceDepth++
                    namespaceDepths.addLast(braceDepth)
                    i++
                } else if (i < n && tokens[i].text == ";") {
                    i++
                }
                continue
            }

            // Skip `using ...;` or `global using ...;`
            if (word == "using" || (word == "global" && i + 1 < n && tokens[i + 1].text == "using")) {
                currentModifiers.clear()
                hasAttributeUsageAttr = false
                while (i < n && !(tokens[i].kind == TokenKind.SYMBOL && tokens[i].text == ";")) i++
                i++
                continue
            }

            // Collect modifiers
            if (word in MODIFIERS) {
                currentModifiers.add(word)
                i++
                continue
            }

            // Handle `record`, `record class`, `record struct`
            if (word == "record") {
                var nextIdx = i + 1
                if (nextIdx < n && tokens[nextIdx].kind == TokenKind.IDENT &&
                    (tokens[nextIdx].text == "class" || tokens[nextIdx].text == "struct")
                ) {
                    nextIdx++
                }
                val name = tokens.getOrNull(nextIdx)?.takeIf { it.kind == TokenKind.IDENT }?.text ?: ""
                if (name.isNotEmpty()) {
                    result.add(DetectedDeclaration(name, FileTypeCategory.RECORD))
                }
                currentModifiers.clear()
                hasAttributeUsageAttr = false
                i = advanceToBodyOrSemicolon(tokens, nextIdx + 1)
                continue
            }

            // Handle `interface`, `struct`, `enum`
            if (word == "interface" || word == "struct" || word == "enum") {
                val name = tokens.getOrNull(i + 1)?.takeIf { it.kind == TokenKind.IDENT }?.text ?: ""
                if (name.isNotEmpty()) {
                    val cat = when (word) {
                        "interface" -> FileTypeCategory.INTERFACE
                        "struct" -> FileTypeCategory.STRUCT
                        else -> FileTypeCategory.ENUM
                    }
                    result.add(DetectedDeclaration(name, cat))
                }
                currentModifiers.clear()
                hasAttributeUsageAttr = false
                i = advanceToBodyOrSemicolon(tokens, i + 2)
                continue
            }

            // Handle `delegate <returnType> <Name>(...);`
            if (word == "delegate") {
                val name = extractDelegateName(tokens, i + 1)
                if (name.isNotEmpty()) {
                    result.add(DetectedDeclaration(name, FileTypeCategory.DELEGATE))
                }
                currentModifiers.clear()
                hasAttributeUsageAttr = false
                i = advanceToBodyOrSemicolon(tokens, i + 1)
                continue
            }

            // Handle `class` (distinguishing Attribute, Abstract Class, Static Class, regular Class)
            if (word == "class") {
                val name = tokens.getOrNull(i + 1)?.takeIf { it.kind == TokenKind.IDENT }?.text ?: ""
                if (name.isNotEmpty()) {
                    val baseTypes = extractBaseTypeNames(tokens, i + 2)
                    val isAttribute = hasAttributeUsageAttr ||
                        baseTypes.any { it == "Attribute" || it.endsWith("Attribute") } ||
                        (name.endsWith("Attribute") && baseTypes.isNotEmpty())

                    val cat = when {
                        isAttribute -> FileTypeCategory.ATTRIBUTE
                        "abstract" in currentModifiers -> FileTypeCategory.ABSTRACT_CLASS
                        "static" in currentModifiers -> FileTypeCategory.STATIC_CLASS
                        else -> FileTypeCategory.CLASS
                    }
                    result.add(DetectedDeclaration(name, cat))
                }
                currentModifiers.clear()
                hasAttributeUsageAttr = false
                i = advanceToBodyOrSemicolon(tokens, i + 2)
                continue
            }

            // Any other token at declaration level resets modifiers unless it's part of something else
            currentModifiers.clear()
            i++
        }

        return result
    }

    private fun findMatchingBracket(tokens: List<Token>, startIndex: Int, open: String, close: String): Int {
        var depth = 0
        var i = startIndex
        while (i < tokens.size) {
            if (tokens[i].kind == TokenKind.SYMBOL) {
                if (tokens[i].text == open) depth++
                else if (tokens[i].text == close) {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return tokens.size - 1
    }

    private fun advanceToBodyOrSemicolon(tokens: List<Token>, startIndex: Int): Int {
        var i = startIndex
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.kind == TokenKind.SYMBOL && (t.text == "{" || t.text == ";")) {
                return i
            }
            i++
        }
        return tokens.size
    }

    /**
     * Extracts simple names from a C# base-type list between `:` and `{` / `where` / `;`.
     * Handles primary constructors `class Foo(int x) : BaseAttribute, IBar`, generics, and qualified names.
     */
    private fun extractBaseTypeNames(tokens: List<Token>, startIndex: Int): List<String> {
        val bases = mutableListOf<String>()
        var i = startIndex
        var parenDepth = 0
        var angleDepth = 0

        // Advance to `:` at depth 0
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.kind == TokenKind.SYMBOL) {
                when (t.text) {
                    "(" -> parenDepth++
                    ")" -> parenDepth = (parenDepth - 1).coerceAtLeast(0)
                    "<" -> angleDepth++
                    ">" -> angleDepth = (angleDepth - 1).coerceAtLeast(0)
                    "{" , ";" -> return bases
                    ":" -> if (parenDepth == 0 && angleDepth == 0) {
                        i++
                        break
                    }
                }
            }
            i++
        }

        // Collect base type names separated by `,` until `{`, `;`, or `where`
        var lastIdentInType = ""
        parenDepth = 0
        angleDepth = 0
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.kind == TokenKind.IDENT && t.text == "where" && parenDepth == 0 && angleDepth == 0) {
                break
            }
            if (t.kind == TokenKind.SYMBOL) {
                when (t.text) {
                    "{" , ";" -> break
                    "(" -> parenDepth++
                    ")" -> parenDepth = (parenDepth - 1).coerceAtLeast(0)
                    "<" -> angleDepth++
                    ">" -> angleDepth = (angleDepth - 1).coerceAtLeast(0)
                    "," -> if (parenDepth == 0 && angleDepth == 0) {
                        if (lastIdentInType.isNotEmpty()) bases.add(lastIdentInType)
                        lastIdentInType = ""
                    }
                }
            } else if (t.kind == TokenKind.IDENT && parenDepth == 0 && angleDepth == 0) {
                // For `System.Attribute`, lastIdentInType becomes "Attribute"
                lastIdentInType = t.text
            }
            i++
        }
        if (lastIdentInType.isNotEmpty()) bases.add(lastIdentInType)
        return bases
    }

    private fun extractDelegateName(tokens: List<Token>, startIndex: Int): String {
        // Pattern: delegate ReturnType[<T>][?] DelegateName[<T>](...);
        // The delegate name is the last identifier before `(` (ignoring generic `<...>`).
        var i = startIndex
        var angleDepth = 0
        var lastIdent = ""
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.kind == TokenKind.SYMBOL) {
                when (t.text) {
                    "<" -> angleDepth++
                    ">" -> angleDepth = (angleDepth - 1).coerceAtLeast(0)
                    "(" -> return lastIdent
                    ";" -> return lastIdent
                }
            } else if (t.kind == TokenKind.IDENT && angleDepth == 0) {
                lastIdent = t.text
            }
            i++
        }
        return lastIdent
    }
}
