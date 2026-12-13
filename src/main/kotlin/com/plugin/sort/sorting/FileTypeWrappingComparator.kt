package com.plugin.sort.sorting

import com.intellij.ide.projectView.ProjectViewNode
import com.intellij.ide.util.treeView.AbstractTreeNode
import com.intellij.openapi.vfs.VirtualFile
import com.jetbrains.rider.model.RdProjectFileDescriptor
import com.jetbrains.rider.projectView.views.SolutionViewEntityOwner
import com.jetbrains.rider.projectView.views.SolutionViewNode
import com.plugin.sort.settings.SortByFileTypeSettings

/**
 * Wraps Rider's native [com.jetbrains.rider.projectView.views.impl.SolutionViewTreeModel] comparator
 * across all Explorer views (Unity, Solution, Files, etc.).
 *
 * When "Sort by File Type" is enabled:
 * - Regular sibling files are grouped first by their configured File Type / Keyword / Extension rank.
 * - Files in the same group delegate to Rider's active sort comparator (Name, Modification Time, etc.).
 * - Directories, "Folders Always on Top", Unity special folders, Projects, and References delegate
 *   directly to Rider's native comparator without interference.
 */
class FileTypeWrappingComparator(
    private val delegate: Comparator<AbstractTreeNode<*>>,
) : Comparator<AbstractTreeNode<*>> {

    override fun compare(a: AbstractTreeNode<*>?, b: AbstractTreeNode<*>?): Int {
        if (a === b) return 0
        if (a == null || b == null) return delegate.compare(a, b)

        val settings = SortByFileTypeSettings.getInstance()
        if (!settings.isSortEnabled()) {
            return delegate.compare(a, b)
        }

        val file1 = extractRegularFile(a)
        val file2 = extractRegularFile(b)
        if (file1 != null && file2 != null && file1.parent == file2.parent) {
            val rank1 = settings.getSortRank(file1)
            val rank2 = settings.getSortRank(file2)
            if (rank1 != rank2) {
                return rank1.compareTo(rank2)
            }
        }

        return delegate.compare(a, b)
    }

    private fun extractRegularFile(node: AbstractTreeNode<*>): VirtualFile? {
        // Never reorder Solution folders, Projects (.csproj), Dependencies, References, etc.
        if (node is SolutionViewEntityOwner) {
            val entity = node.entity
            if (entity != null && entity.descriptor !is RdProjectFileDescriptor) {
                return null
            }
        }

        val vf = when (node) {
            is SolutionViewNode<*> -> node.virtualFile
            is ProjectViewNode<*> -> node.virtualFile
            else -> null
        } ?: return null

        if (vf.isDirectory) return null
        return vf
    }
}
