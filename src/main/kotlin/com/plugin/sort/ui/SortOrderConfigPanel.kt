package com.plugin.sort.ui

import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.ui.JBColor
import com.intellij.ui.ToolbarDecorator
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import com.plugin.sort.model.SortOrderEntry
import java.awt.BorderLayout
import java.awt.Component
import java.awt.FlowLayout
import java.awt.GraphicsEnvironment
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.DefaultListModel
import javax.swing.DropMode
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JComponent
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListCellRenderer
import javax.swing.ListSelectionModel
import javax.swing.TransferHandler

/**
 * Reusable visual editor for ordering file types, name keyword rules (e.g. Manager, Controller),
 * and custom file extensions (drag-and-drop, Move Up/Down, enable/disable toggles, Reset to Defaults).
 */
class SortOrderConfigPanel(
    initialEntries: List<SortOrderEntry>,
    showEnableToggle: Boolean = false,
    initialSortEnabled: Boolean = false,
) {

    private val listModel = DefaultListModel<SortOrderEntry>()
    private val entryList = JBList(listModel)
    private val enableSortCheckbox = JBCheckBox("Enable \"Sort by File Type\" in Explorer", initialSortEnabled)

    val rootPanel: JPanel = JPanel(BorderLayout(0, JBUI.scale(8)))

    init {
        setEntries(initialEntries)

        entryList.selectionMode = ListSelectionModel.SINGLE_SELECTION
        entryList.cellRenderer = SortOrderCellRenderer()
        if (!GraphicsEnvironment.isHeadless()) {
            entryList.dragEnabled = true
            entryList.dropMode = DropMode.INSERT
            entryList.transferHandler = ListItemTransferHandler()
        }
        entryList.fixedCellHeight = JBUI.scale(34)

        // Toggle enabled checkbox when clicking the left checkbox area or pressing Space
        entryList.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                val index = entryList.locationToIndex(e.point)
                if (index < 0) return
                val cellBounds = entryList.getCellBounds(index, index) ?: return
                if (!cellBounds.contains(e.point)) return
                val clickOffsetX = e.point.x - cellBounds.x
                if (clickOffsetX <= JBUI.scale(28) || e.clickCount == 2) {
                    toggleEntryAt(index)
                }
            }
        })

        entryList.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.keyCode == KeyEvent.VK_SPACE && entryList.selectedIndex >= 0) {
                    toggleEntryAt(entryList.selectedIndex)
                    e.consume()
                }
            }
        })

        val headerLabel = JBLabel(
            "<html>Drag items or use the arrows to set the top-to-bottom priority order (first matching rule wins).<br>" +
                "Use <b>+</b> to add Name Keyword rules (e.g. Manager, Controller) or custom file extensions.<br>" +
                "Files within the same group follow Rider's active sort (Name or Modification Time).</html>"
        ).apply {
            foreground = UIUtil.getContextHelpForeground()
            border = JBUI.Borders.empty(0, 2, 4, 2)
        }

        val decoratedList = ToolbarDecorator.createDecorator(entryList)
            .setMoveUpAction { moveSelected(-1) }
            .setMoveDownAction { moveSelected(1) }
            .setAddAction { addCustomRule() }
            .setAddActionName("Add Keyword or Extension Rule...")
            .setRemoveAction { removeSelectedCustomRule() }
            .setRemoveActionUpdater {
                val selected = entryList.selectedValue
                selected != null && selected.isCustomRule
            }
            .createPanel()

        val footerPanel = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.emptyTop(4)
            if (showEnableToggle) {
                add(enableSortCheckbox, BorderLayout.WEST)
            }
            val rightButtons = JPanel(FlowLayout(FlowLayout.RIGHT, 0, 0)).apply {
                add(JButton("Reset to Defaults").apply {
                    addActionListener {
                        setEntries(SortOrderEntry.defaultEntries())
                    }
                })
            }
            add(rightButtons, BorderLayout.EAST)
        }

        rootPanel.preferredSize = JBUI.size(560, 440)
        rootPanel.add(headerLabel, BorderLayout.NORTH)
        rootPanel.add(decoratedList, BorderLayout.CENTER)
        rootPanel.add(footerPanel, BorderLayout.SOUTH)
    }

    fun getEntries(): List<SortOrderEntry> =
        (0 until listModel.size()).map { listModel.getElementAt(it).copyEntry() }

    fun setEntries(entries: List<SortOrderEntry>) {
        listModel.clear()
        entries.forEach { listModel.addElement(it.copyEntry()) }
        if (!listModel.isEmpty) {
            entryList.selectedIndex = 0
        }
    }

    fun isSortEnabledSelected(): Boolean = enableSortCheckbox.isSelected

    fun setSortEnabledSelected(enabled: Boolean) {
        enableSortCheckbox.isSelected = enabled
    }

    private fun toggleEntryAt(index: Int) {
        if (index !in 0 until listModel.size()) return
        val entry = listModel.getElementAt(index)
        entry.enabled = !entry.enabled
        listModel.set(index, entry)
        entryList.repaint()
    }

    private fun moveSelected(delta: Int) {
        val index = entryList.selectedIndex
        val target = index + delta
        if (index < 0 || target !in 0 until listModel.size()) return
        val item = listModel.remove(index)
        listModel.add(target, item)
        entryList.selectedIndex = target
        entryList.ensureIndexIsVisible(target)
    }

    private fun addCustomRule() {
        val dialog = AddCustomRuleDialog(rootPanel)
        if (!dialog.showAndGet()) return
        val newEntry = dialog.createEntry() ?: return

        val existingIndex = (0 until listModel.size()).firstOrNull {
            listModel.getElementAt(it).id == newEntry.id
        }
        if (existingIndex != null) {
            entryList.selectedIndex = existingIndex
            entryList.ensureIndexIsVisible(existingIndex)
            return
        }

        val insertIndex = (entryList.selectedIndex + 1).coerceIn(0, listModel.size())
        listModel.add(insertIndex, newEntry)
        entryList.selectedIndex = insertIndex
        entryList.ensureIndexIsVisible(insertIndex)
    }

    private fun removeSelectedCustomRule() {
        val index = entryList.selectedIndex
        if (index < 0) return
        val item = listModel.getElementAt(index)
        if (!item.isCustomRule) return
        listModel.remove(index)
        if (!listModel.isEmpty) {
            entryList.selectedIndex = index.coerceAtMost(listModel.size() - 1)
        }
    }

    private class AddCustomRuleDialog(parent: Component) : DialogWrapper(parent, true) {
        private enum class RuleType(val label: String) {
            KEYWORD("File Name Keyword (e.g. Manager, Controller)"),
            EXTENSION("File Extension (e.g. asmdef, shader, json)"),
            ;

            override fun toString(): String = label
        }

        private val typeCombo = ComboBox(RuleType.entries.toTypedArray())
        private val valueField = JBTextField(28)
        private val labelField = JBTextField(28)
        private val valuePromptLabel = JBLabel("Keyword(s):")
        private val hintLabel = JBLabel()

        init {
            title = "Add Custom Sort Rule"
            setOKButtonText("Add")
            typeCombo.addActionListener { updateHints() }
            updateHints()
            init()
        }

        private fun updateHints() {
            when (typeCombo.selectedItem as RuleType) {
                RuleType.KEYWORD -> {
                    valuePromptLabel.text = "Keyword(s):"
                    valueField.emptyText.text = "Manager (or comma-separated: Manager, Controller)"
                    labelField.emptyText.text = "Optional display name (e.g. Managers)"
                    hintLabel.text = "Matches any file whose name contains one of these keywords (case-insensitive)."
                }
                RuleType.EXTENSION -> {
                    valuePromptLabel.text = "Extension:"
                    valueField.emptyText.text = "asmdef, shader, json..."
                    labelField.emptyText.text = "Optional display name (e.g. .asmdef Files)"
                    hintLabel.text = "Matches files with this exact extension (without leading dot)."
                }
            }
            hintLabel.foreground = UIUtil.getContextHelpForeground()
        }

        override fun createCenterPanel(): JComponent =
            FormBuilder.createFormBuilder()
                .addLabeledComponent("Rule type:", typeCombo)
                .addLabeledComponent(valuePromptLabel, valueField)
                .addLabeledComponent("Display name:", labelField)
                .addComponent(hintLabel)
                .panel

        override fun getPreferredFocusedComponent(): JComponent = valueField

        override fun doValidate(): ValidationInfo? {
            val raw = valueField.text.trim()
            if (raw.isEmpty()) {
                return ValidationInfo("Please enter a value.", valueField)
            }
            if (typeCombo.selectedItem == RuleType.EXTENSION) {
                val ext = raw.lowercase().removePrefix(".")
                if (ext.isEmpty() || ext.contains('/') || ext.contains('\\') || ext.contains(' ')) {
                    return ValidationInfo("Enter a valid file extension without spaces or slashes.", valueField)
                }
            } else {
                val kws = raw.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
                if (kws.isEmpty()) {
                    return ValidationInfo("Enter at least one keyword (e.g. Manager).", valueField)
                }
            }
            return null
        }

        fun createEntry(): SortOrderEntry? {
            val raw = valueField.text.trim()
            val label = labelField.text.trim().takeIf { it.isNotEmpty() }
            return when (typeCombo.selectedItem as RuleType) {
                RuleType.KEYWORD -> SortOrderEntry.forKeywords(raw, label)
                RuleType.EXTENSION -> SortOrderEntry.forExtension(raw, label)
            }
        }
    }

    private class SortOrderCellRenderer : ListCellRenderer<SortOrderEntry> {
        private val panel = JPanel(BorderLayout(JBUI.scale(8), 0)).apply {
            border = JBUI.Borders.empty(4, 8)
        }
        private val leftPanel = JPanel(FlowLayout(FlowLayout.LEFT, JBUI.scale(6), 0)).apply {
            isOpaque = false
        }
        private val checkBox = JCheckBox().apply {
            isOpaque = false
        }
        private val rankLabel = JBLabel().apply {
            horizontalAlignment = JBLabel.RIGHT
            preferredSize = JBUI.size(24, 20)
        }
        private val titleLabel = JBLabel()
        private val descLabel = JBLabel()

        init {
            leftPanel.add(checkBox)
            leftPanel.add(rankLabel)
            leftPanel.add(titleLabel)
            panel.add(leftPanel, BorderLayout.WEST)
            panel.add(descLabel, BorderLayout.CENTER)
        }

        override fun getListCellRendererComponent(
            list: JList<out SortOrderEntry>,
            value: SortOrderEntry,
            index: Int,
            isSelected: Boolean,
            cellHasFocus: Boolean,
        ): Component {
            val bg = if (isSelected) list.selectionBackground else list.background
            val fg = if (isSelected) list.selectionForeground else list.foreground
            val mutedFg = if (isSelected) list.selectionForeground else JBColor.GRAY

            panel.background = bg
            checkBox.isSelected = value.enabled
            rankLabel.text = "${index + 1}."
            rankLabel.foreground = mutedFg

            titleLabel.icon = value.icon()
            titleLabel.text = value.displayName
            titleLabel.foreground = if (value.enabled) fg else mutedFg

            descLabel.text = value.description()
            descLabel.foreground = mutedFg

            return panel
        }
    }

    private inner class ListItemTransferHandler : TransferHandler() {
        private val localFlavor = DataFlavor(
            "${DataFlavor.javaJVMLocalObjectMimeType};class=${Int::class.javaObjectType.name}",
            "Local List Index",
        )
        private var sourceIndex: Int = -1

        override fun getSourceActions(c: JComponent): Int = MOVE

        override fun createTransferable(c: JComponent): Transferable? {
            sourceIndex = entryList.selectedIndex
            if (sourceIndex < 0) return null
            val draggedIndex = sourceIndex
            return object : Transferable {
                override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(localFlavor)
                override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == localFlavor
                override fun getTransferData(flavor: DataFlavor): Any = draggedIndex
            }
        }

        override fun canImport(support: TransferSupport): Boolean =
            support.isDrop && support.isDataFlavorSupported(localFlavor)

        override fun importData(support: TransferSupport): Boolean {
            if (!canImport(support)) return false
            val dropLocation = support.dropLocation as? JList.DropLocation ?: return false
            val fromIndex = sourceIndex
            if (fromIndex !in 0 until listModel.size()) return false

            var toIndex = dropLocation.index.coerceIn(0, listModel.size())
            val item = listModel.remove(fromIndex)
            if (toIndex > fromIndex) {
                toIndex--
            }
            listModel.add(toIndex, item)
            entryList.selectedIndex = toIndex
            entryList.ensureIndexIsVisible(toIndex)
            return true
        }

        override fun exportDone(source: JComponent?, data: Transferable?, action: Int) {
            sourceIndex = -1
        }
    }
}
