package com.plugin.sort.sorting

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import com.plugin.sort.settings.SortByFileTypeSettings

/**
 * Installs the Explorer comparator wrapper on project startup so that if "Sort by File Type"
 * is already enabled, Unity / Solution / Files views are sorted right away.
 */
class SortByFileTypeStartupActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
        ApplicationManager.getApplication().invokeLater {
            if (project.isDisposed) return@invokeLater
            val wrapped = ExplorerRefreshService.ensureAllPanesWrapped(project)
            if (wrapped && SortByFileTypeSettings.getInstance().isSortEnabled()) {
                ExplorerRefreshService.refreshProject(project)
            }
        }
    }
}
