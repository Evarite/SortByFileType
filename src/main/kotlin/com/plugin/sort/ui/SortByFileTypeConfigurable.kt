package com.plugin.sort.ui

import com.intellij.openapi.options.Configurable
import com.plugin.sort.settings.SortByFileTypeSettings
import com.plugin.sort.sorting.ExplorerRefreshService
import javax.swing.JComponent

/**
 * Integrates the "Sort by File Type" visual configuration panel into Rider's
 * Settings | Tools | Sort by File Type page.
 */
class SortByFileTypeConfigurable : Configurable {

    private var panel: SortOrderConfigPanel? = null

    override fun getDisplayName(): String = "Sort by File Type"

    override fun createComponent(): JComponent {
        val settings = SortByFileTypeSettings.getInstance()
        val created = SortOrderConfigPanel(
            initialEntries = settings.getEntries(),
            showEnableToggle = true,
            initialSortEnabled = settings.isSortEnabled(),
        )
        panel = created
        return created.rootPanel
    }

    override fun isModified(): Boolean {
        val ui = panel ?: return false
        val settings = SortByFileTypeSettings.getInstance()
        return ui.getEntries() != settings.getEntries() ||
            ui.isSortEnabledSelected() != settings.isSortEnabled()
    }

    override fun apply() {
        val ui = panel ?: return
        val settings = SortByFileTypeSettings.getInstance()
        settings.setEntries(ui.getEntries())
        settings.setSortEnabled(ui.isSortEnabledSelected())
        ExplorerRefreshService.refreshAllOpenProjects()
    }

    override fun reset() {
        val ui = panel ?: return
        val settings = SortByFileTypeSettings.getInstance()
        ui.setEntries(settings.getEntries())
        ui.setSortEnabledSelected(settings.isSortEnabled())
    }

    override fun disposeUIResources() {
        panel = null
    }
}
