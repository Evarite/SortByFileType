package com.plugin.sort.actions

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.DumbAwareToggleAction
import com.plugin.sort.settings.SortByFileTypeSettings
import com.plugin.sort.sorting.ExplorerRefreshService

/**
 * Toggle action added to Rider's Explorer "Sort By" menu (`ProjectView.ToolWindow.Sort.Actions`).
 *
 * Acts as the primary grouping key (similar to "Folders Always on Top"): files are grouped first
 * according to the user's configured File Type / Keyword / Extension order, and sorted within each
 * group by Rider's active sort option (Name or Modification Time).
 */
class SortByFileTypeToggleAction : DumbAwareToggleAction() {

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun isSelected(e: AnActionEvent): Boolean =
        SortByFileTypeSettings.getInstance().isSortEnabled()

    override fun setSelected(e: AnActionEvent, state: Boolean) {
        val settings = SortByFileTypeSettings.getInstance()
        settings.setSortEnabled(state)
        val project = e.project
        if (project != null) {
            ExplorerRefreshService.refreshProject(project)
        } else {
            ExplorerRefreshService.refreshAllOpenProjects()
        }
    }

    override fun update(e: AnActionEvent) {
        super.update(e)
        val project = e.project ?: return
        if (SortByFileTypeSettings.getInstance().isSortEnabled()) {
            ApplicationManager.getApplication().invokeLater {
                if (!project.isDisposed && ExplorerRefreshService.ensureAllPanesWrapped(project)) {
                    ExplorerRefreshService.refreshProject(project)
                }
            }
        }
    }
}
