package com.plugin.sort.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.vfs.VirtualFile
import com.plugin.sort.classifier.CSharpFileClassifier
import com.plugin.sort.model.FileTypeCategory
import com.plugin.sort.model.SortOrderEntry

/**
 * Application-level persistent configuration for Sort by File Type.
 * Stored in IDE config directory as `SortByFileTypeSettings.xml`.
 */
@Service(Service.Level.APP)
@State(
    name = "SortByFileTypeSettings",
    storages = [Storage("SortByFileTypeSettings.xml")],
)
class SortByFileTypeSettings : PersistentStateComponent<SortByFileTypeSettings.State> {

    class State {
        var sortEnabled: Boolean = false
        var entries: MutableList<SortOrderEntry> = SortOrderEntry.defaultEntries().toMutableList()
    }

    private var myState = State()

    @Volatile
    private var compiledRules: CompiledRules = compileRules(myState.entries)

    override fun getState(): State = myState

    override fun loadState(state: State) {
        myState = state
        ensureAllBuiltInCategoriesPresent(myState.entries)
        compiledRules = compileRules(myState.entries)
    }

    fun isSortEnabled(): Boolean = myState.sortEnabled

    fun setSortEnabled(enabled: Boolean) {
        if (myState.sortEnabled == enabled) return
        myState.sortEnabled = enabled
    }

    fun getEntries(): List<SortOrderEntry> {
        ensureAllBuiltInCategoriesPresent(myState.entries)
        return myState.entries.map { it.copyEntry() }
    }

    fun setEntries(newEntries: List<SortOrderEntry>) {
        val copy = newEntries.map { it.copyEntry() }.toMutableList()
        ensureAllBuiltInCategoriesPresent(copy)
        myState.entries = copy
        compiledRules = compileRules(copy)
    }

    fun resetToDefaults() {
        setEntries(SortOrderEntry.defaultEntries())
    }

    /**
     * Computes the sort priority rank (smaller = higher in the Explorer tree) for a regular [VirtualFile].
     *
     * Rules are evaluated in the user's exact top-to-bottom visual order: the first enabled rule
     * that matches the file wins! This means:
     * - Placing a Name Keyword rule (e.g. "Manager" or "Controller") above "Classes" puts managers/controllers
     *   in their own group above regular classes.
     * - Placing "Interfaces" above a Name Keyword rule keeps `IPlayerController.cs` in Interfaces.
     * - If a specific C# category (e.g. Abstract Classes) is unchecked, it falls back cleanly to Classes -> Other C# -> Other Files.
     */
    fun getSortRank(file: VirtualFile): Int {
        val ext = file.extension?.lowercase().orEmpty()
        val nameWithoutExt = file.nameWithoutExtension
        val category = CSharpFileClassifier.classify(file)
        return getSortRank(nameWithoutExt, ext, category)
    }

    /**
     * Pure rank computation helper (directly unit-testable without VFS).
     */
    fun getSortRank(fileNameWithoutExtension: String, extensionLowercase: String, category: FileTypeCategory): Int {
        val rules = compiledRules

        for (rule in rules.ordered) {
            val matches = when (rule) {
                is CompiledRule.Extension -> extensionLowercase.isNotEmpty() && extensionLowercase == rule.ext
                is CompiledRule.Keywords -> rule.keywords.any { kw ->
                    fileNameWithoutExtension.contains(kw, ignoreCase = true)
                }
                is CompiledRule.Category -> rule.category == category
            }
            if (matches) return rule.rank
        }

        // Fallback when a specific built-in C# category is disabled by the user
        if (category == FileTypeCategory.ABSTRACT_CLASS || category == FileTypeCategory.STATIC_CLASS) {
            rules.categoryRanks[FileTypeCategory.CLASS]?.let { return it }
        }
        if (category != FileTypeCategory.OTHER_FILES) {
            rules.categoryRanks[FileTypeCategory.OTHER_CS]?.let { return it }
        }
        return rules.categoryRanks[FileTypeCategory.OTHER_FILES] ?: Int.MAX_VALUE
    }

    private sealed class CompiledRule(val rank: Int) {
        class Extension(rank: Int, val ext: String) : CompiledRule(rank)
        class Keywords(rank: Int, val keywords: List<String>) : CompiledRule(rank)
        class Category(rank: Int, val category: FileTypeCategory) : CompiledRule(rank)
    }

    private data class CompiledRules(
        val ordered: List<CompiledRule>,
        val categoryRanks: Map<FileTypeCategory, Int>,
    )

    private fun compileRules(entries: List<SortOrderEntry>): CompiledRules {
        val ordered = ArrayList<CompiledRule>(entries.size)
        val categoryRanks = HashMap<FileTypeCategory, Int>()

        entries.forEachIndexed { index, entry ->
            if (!entry.enabled) return@forEachIndexed
            when {
                entry.isNameKeyword -> {
                    val kws = entry.parsedKeywords()
                    if (kws.isNotEmpty()) {
                        ordered.add(CompiledRule.Keywords(index, kws))
                    }
                }
                entry.isCustomExtension -> {
                    val ext = entry.normalizedExtension()
                    if (ext.isNotEmpty()) {
                        ordered.add(CompiledRule.Extension(index, ext))
                    }
                }
                else -> {
                    val cat = entry.builtInCategory()
                    if (cat != null) {
                        ordered.add(CompiledRule.Category(index, cat))
                        categoryRanks.putIfAbsent(cat, index)
                    }
                }
            }
        }

        return CompiledRules(ordered, categoryRanks)
    }

    private fun ensureAllBuiltInCategoriesPresent(list: MutableList<SortOrderEntry>) {
        if (list.isEmpty()) {
            list.addAll(SortOrderEntry.defaultEntries())
            return
        }
        val existingIds = list.map { it.id }.toSet()
        for (category in FileTypeCategory.entries) {
            if (category.id !in existingIds) {
                list.add(SortOrderEntry.fromCategory(category))
            }
        }
    }

    companion object {
        fun getInstance(): SortByFileTypeSettings =
            ApplicationManager.getApplication().getService(SortByFileTypeSettings::class.java)
    }
}
