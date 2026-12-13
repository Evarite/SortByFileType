package com.plugin.sort.actions

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAwareAction
import com.plugin.sort.ui.SortOrderConfigDialog

/**
 * Opens the visual GUI configuration window to customize the "Sort by File Type" order.
 * Accessible from Rider's Explorer "Sort By" menu, the Tools menu, and Search Everywhere.
 */
class ConfigureSortByFileTypeAction : DumbAwareAction() {

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun actionPerformed(e: AnActionEvent) {
        SortOrderConfigDialog(e.project).show()
    }
}
