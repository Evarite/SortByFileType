package com.plugin.sort

import com.plugin.sort.model.FileTypeCategory
import com.plugin.sort.model.SortOrderEntry
import com.plugin.sort.settings.SortByFileTypeSettings
import org.junit.Assert.assertTrue
import org.junit.Test

class SortOrderRankingTest {

    @Test
    fun `keyword rules placed above classes prioritize Manager and Controller files`() {
        val settings = SortByFileTypeSettings()
        settings.setEntries(
            listOf(
                SortOrderEntry.fromCategory(FileTypeCategory.INTERFACE),
                SortOrderEntry.forKeywords("Manager"),
                SortOrderEntry.forKeywords("Controller"),
                SortOrderEntry.fromCategory(FileTypeCategory.CLASS),
                SortOrderEntry.fromCategory(FileTypeCategory.STRUCT),
                SortOrderEntry.fromCategory(FileTypeCategory.ENUM),
            )
        )

        val ifaceRank = settings.getSortRank("IPlayerController", "cs", FileTypeCategory.INTERFACE)
        val managerRank = settings.getSortRank("SceneSwitchManager", "cs", FileTypeCategory.CLASS)
        val controllerRank = settings.getSortRank("MessengerScrollController", "cs", FileTypeCategory.CLASS)
        val classRank = settings.getSortRank("ConversationRenderer", "cs", FileTypeCategory.CLASS)
        val structRank = settings.getSortRank("ColorDefinition", "cs", FileTypeCategory.STRUCT)
        val enumRank = settings.getSortRank("GlobalFlag", "cs", FileTypeCategory.ENUM)

        assertTrue("Interface should outrank Manager", ifaceRank < managerRank)
        assertTrue("Manager should outrank Controller", managerRank < controllerRank)
        assertTrue("Controller should outrank regular Class", controllerRank < classRank)
        assertTrue("Class should outrank Struct", classRank < structRank)
        assertTrue("Struct should outrank Enum", structRank < enumRank)
    }

    @Test
    fun `comma-separated keywords match case-insensitively`() {
        val settings = SortByFileTypeSettings()
        settings.setEntries(
            listOf(
                SortOrderEntry.forKeywords("Manager, Controller, Handler", "Core Orchestrators"),
                SortOrderEntry.fromCategory(FileTypeCategory.CLASS),
            )
        )

        val handlerRank = settings.getSortRank("OpenedPostHandler", "cs", FileTypeCategory.CLASS)
        val managerRank = settings.getSortRank("audio_manager", "cs", FileTypeCategory.CLASS)
        val regularClassRank = settings.getSortRank("DialogueMessage", "cs", FileTypeCategory.CLASS)

        assertTrue(handlerRank == managerRank)
        assertTrue(handlerRank < regularClassRank)
    }

    @Test
    fun `disabled keyword rule is skipped`() {
        val settings = SortByFileTypeSettings()
        settings.setEntries(
            listOf(
                SortOrderEntry.forKeywords("Controller", enabled = false),
                SortOrderEntry.fromCategory(FileTypeCategory.CLASS),
                SortOrderEntry.fromCategory(FileTypeCategory.ENUM),
            )
        )

        val controllerRank = settings.getSortRank("InstagramProfileController", "cs", FileTypeCategory.CLASS)
        val regularClassRank = settings.getSortRank("DialogueRunner", "cs", FileTypeCategory.CLASS)
        assertTrue("Disabled keyword rule should fall through to Class", controllerRank == regularClassRank)
    }
}
