package com.plugin.sort.sorting

import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.jetbrains.rider.model.RdProjectFileDescriptor
import com.jetbrains.rider.projectView.views.solutionExplorer.SolutionExplorerCustomization
import com.jetbrains.rider.projectView.workspace.ProjectModelEntity
import com.plugin.sort.settings.SortByFileTypeSettings

/**
 * Integrates custom "Sort by File Type" ordering into Rider's Explorer views
 * (Solution Explorer, Unity Explorer, and Files Explorer) via Rider's official
 * [SolutionExplorerCustomization] extension point.
 *
 * Returning `0` delegates cleanly back to Rider's native sorting (e.g., Folders Always on Top,
 * Unity special folder priority, and natural alphabetical sorting within each type group).
 */
class FileTypeExplorerCustomization(project: Project) : SolutionExplorerCustomization(project) {

    override fun compareFiles(x: VirtualFile, y: VirtualFile): Int {
        val settings = SortByFileTypeSettings.getInstance()
        if (!settings.isSortEnabled()) return 0

        // Leave directory ordering and "Folders Always on Top" to Rider's native comparator.
        if (x.isDirectory || y.isDirectory) return 0

        val rank1 = settings.getSortRank(x)
        val rank2 = settings.getSortRank(y)
        return rank1.compareTo(rank2)
    }

    override fun compareNodes(x: ProjectModelEntity, y: ProjectModelEntity): Int {
        val settings = SortByFileTypeSettings.getInstance()
        if (!settings.isSortEnabled()) return 0

        // Only reorder actual project files; never disturb Solution folders, Projects, References, etc.
        if (x.descriptor !is RdProjectFileDescriptor || y.descriptor !is RdProjectFileDescriptor) {
            return 0
        }

        val vfManager = VirtualFileManager.getInstance()
        val file1 = x.url?.url?.let { vfManager.findFileByUrl(it) } ?: return 0
        val file2 = y.url?.url?.let { vfManager.findFileByUrl(it) } ?: return 0

        if (file1.isDirectory || file2.isDirectory) return 0

        val rank1 = settings.getSortRank(file1)
        val rank2 = settings.getSortRank(file2)
        return rank1.compareTo(rank2)
    }
}
