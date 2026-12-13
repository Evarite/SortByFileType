package com.plugin.sort.sorting

import com.intellij.ide.projectView.ProjectView
import com.intellij.ide.util.treeView.AbstractTreeNode
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.jetbrains.rider.projectView.views.SolutionViewPaneBase
import com.jetbrains.rider.projectView.views.impl.SolutionViewTreeModel
import java.lang.reflect.Field

/**
 * Installs [FileTypeWrappingComparator] on Rider's Explorer panes (Unity, Solution, Files, etc.)
 * and refreshes them immediately whenever sorting settings or rules change.
 */
object ExplorerRefreshService {

    private val logger = Logger.getInstance(ExplorerRefreshService::class.java)

    private val comparatorField: Field? by lazy {
        try {
            SolutionViewTreeModel::class.java.getDeclaredField("comparator").apply {
                isAccessible = true
            }
        } catch (t: Throwable) {
            logger.warn("Could not access SolutionViewTreeModel.comparator field", t)
            null
        }
    }

    /**
     * Ensures the given [SolutionViewPaneBase]'s tree model comparator is wrapped with
     * [FileTypeWrappingComparator]. Idempotent and O(1) once installed.
     */
    @Suppress("UNCHECKED_CAST")
    fun ensureComparatorWrapped(pane: SolutionViewPaneBase): Boolean {
        val field = comparatorField ?: return false
        return try {
            val model = pane.model
            val current = field.get(model) as? Comparator<AbstractTreeNode<*>> ?: return false
            if (current is FileTypeWrappingComparator) return false
            field.set(model, FileTypeWrappingComparator(current))
            true
        } catch (t: Throwable) {
            logger.warn("Failed to wrap comparator for Explorer pane '${pane.id}'", t)
            false
        }
    }

    fun ensureAllPanesWrapped(project: Project): Boolean {
        if (project.isDisposed) return false
        val projectView = ProjectView.getInstance(project) ?: return false
        var wrappedAny = false
        for (paneId in projectView.paneIds) {
            val pane = projectView.getProjectViewPaneById(paneId) ?: continue
            if (pane is SolutionViewPaneBase && ensureComparatorWrapped(pane)) {
                wrappedAny = true
            }
        }
        return wrappedAny
    }

    fun refreshAllOpenProjects() {
        val app = ApplicationManager.getApplication()
        val task = Runnable {
            for (project in ProjectManager.getInstance().openProjects) {
                if (!project.isDisposed) {
                    refreshProject(project)
                }
            }
        }
        if (app.isDispatchThread) {
            task.run()
        } else {
            app.invokeLater(task)
        }
    }

    fun refreshProject(project: Project) {
        if (project.isDisposed) return
        val projectView = ProjectView.getInstance(project) ?: return

        for (paneId in projectView.paneIds) {
            val pane = projectView.getProjectViewPaneById(paneId) ?: continue
            if (pane is SolutionViewPaneBase) {
                ensureComparatorWrapped(pane)
                pane.model.invalidate()
            }
            pane.updateFromRoot(true)
        }
        projectView.refresh()
    }
}
