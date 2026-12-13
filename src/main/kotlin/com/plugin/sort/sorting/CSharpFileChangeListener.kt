package com.plugin.sort.sorting

import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileContentChangeEvent
import com.intellij.openapi.vfs.newvfs.events.VFileDeleteEvent
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.openapi.vfs.newvfs.events.VFilePropertyChangeEvent
import com.plugin.sort.classifier.CSharpFileClassifier
import com.plugin.sort.settings.SortByFileTypeSettings

/**
 * Invalidates cached C# file classifications whenever `.cs` files are edited, renamed, or deleted,
 * and refreshes the Explorer if "Sort by File Type" is currently active.
 */
class CSharpFileChangeListener : BulkFileListener {

    override fun after(events: List<VFileEvent>) {
        var anyCsChanged = false
        for (event in events) {
            val path = event.path
            if (!path.endsWith(".cs", ignoreCase = true)) continue
            if (event is VFileContentChangeEvent || event is VFilePropertyChangeEvent || event is VFileDeleteEvent) {
                CSharpFileClassifier.invalidate(path)
                anyCsChanged = true
            }
        }
        if (anyCsChanged && SortByFileTypeSettings.getInstance().isSortEnabled()) {
            ExplorerRefreshService.refreshAllOpenProjects()
        }
    }
}
