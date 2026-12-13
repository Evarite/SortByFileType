package com.plugin.sort.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.plugin.sort.settings.SortByFileTypeSettings
import com.plugin.sort.sorting.ExplorerRefreshService
import javax.swing.JComponent

/**
 * Dedicated modal GUI window for visually configuring the "Sort by File Type" order.
 * Clicking Save persists the configuration and immediately refreshes Rider's Explorer views.
 */
class SortOrderConfigDialog(project: Project?) : DialogWrapper(project, true) {

    private val settings = SortByFileTypeSettings.getInstance()
    private val panel = SortOrderConfigPanel(
        initialEntries = settings.getEntries(),
        showEnableToggle = true,
        initialSortEnabled = settings.isSortEnabled(),
    )

    init {
        title = "Configure Sort by File Type"
        setOKButtonText("Save")
        init()
    }

    override fun createCenterPanel(): JComponent = panel.rootPanel

    override fun doOKAction() {
        settings.setEntries(panel.getEntries())
        settings.setSortEnabled(panel.isSortEnabledSelected())
        ExplorerRefreshService.refreshAllOpenProjects()
        super.doOKAction()
    }
}
