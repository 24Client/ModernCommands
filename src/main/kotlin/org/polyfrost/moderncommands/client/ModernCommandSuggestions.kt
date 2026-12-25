package org.polyfrost.moderncommands.client

import com.mojang.brigadier.suggestion.Suggestion
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiElement
import net.minecraft.client.gui.screen.Screen
import net.minecraft.client.gui.widget.TextFieldWidget
import net.minecraft.client.render.TextRenderer
import org.lwjgl.input.Keyboard
import org.polyfrost.moderncommands.hook.TextFieldWidgetHook
import org.polyfrost.moderncommands.hook.TextSpanFormatter

/**
 * Pixel-exact backport of modern Minecraft's `net.minecraft.client.gui.components.CommandSuggestions`
 * for Minecraft 1.8.9 (`ChatScreen` and `CommandBlockScreen`).
 */
class ModernCommandSuggestions(
    private val minecraft: Minecraft,
    private val screen: Screen,
    private val input: TextFieldWidget,
    private val textRenderer: TextRenderer,
    private val commandsOnly: Boolean,
    private val onlyShowIfCursorPastError: Boolean,
    private val lineStartOffset: Int,
    private val anchorToBottom: Boolean,
    private val fillColorProvider: () -> Int,
    private val lineLimitProvider: () -> Int,
    private val env: CommandEnvironment = MinecraftCommandEnvironment,
) {
    private val engine = CommandSuggestionEngine(env)
    private val inputHook: TextFieldWidgetHook = input as TextFieldWidgetHook

    private var currentAnalysis: CommandAnalysis? = null
    private var listModel: SuggestionListModel? = null
    private var allowSuggestions: Boolean = false
    private var keepSuggestions: Boolean = false

    private var lastMouseX: Int = -1
    private var lastMouseY: Int = -1
    private var lastText: String = ""
    private var lastCursor: Int = -1
    private var pendingExplicitTab: Boolean = false

    init {
        inputHook.`moderncommands$setFormatter`(
            TextSpanFormatter { visibleText, firstCharIndex ->
                if (!ModernCommandsConfig.enabled || !ModernCommandsConfig.syntaxHighlighting) {
                    return@TextSpanFormatter null
                }
                if (!input.isFocused && !commandsOnly) {
                    return@TextSpanFormatter null
                }
                engine.formatVisibleText(currentAnalysis, input.text, visibleText, firstCharIndex)
            },
        )
        inputHook.`moderncommands$setResponder` {
            onInputChanged()
        }
    }

    fun isVisible(): Boolean = listModel != null

    fun setAllowSuggestions(allow: Boolean) {
        this.allowSuggestions = allow
        if (!allow) {
            hide()
        }
    }

    fun hide() {
        listModel = null
        inputHook.`moderncommands$setSuggestion`(null)
    }

    fun onInputChanged() {
        if (!ModernCommandsConfig.enabled) {
            hide()
            currentAnalysis = null
            return
        }
        if (!keepSuggestions) {
            allowSuggestions = true
        }
        updateCommandInfo(explicitTab = false)
    }

    fun tick() {
        if (!ModernCommandsConfig.enabled) {
            if (listModel != null || currentAnalysis != null) {
                hide()
                currentAnalysis = null
            }
            return
        }
        if (!input.isFocused && !commandsOnly) {
            if (listModel != null) {
                hide()
            }
            return
        }
        ServerSuggestionCache.tick()
        val text = input.text
        val cursor = input.cursor
        if (text != lastText || cursor != lastCursor) {
            updateCommandInfo(explicitTab = false)
        }
    }

    fun updateCommandInfo(explicitTab: Boolean = false) {
        val text = input.text
        val cursor = input.cursor
        lastText = text
        lastCursor = cursor

        if (!ModernCommandsConfig.enabled) {
            hide()
            currentAnalysis = null
            return
        }
        if (!input.isFocused && !commandsOnly) {
            hide()
            return
        }
        if (!keepSuggestions) {
            inputHook.`moderncommands$setSuggestion`(null)
            listModel = null
        }

        val textBeforeCursor = text.substring(0, cursor.coerceIn(0, text.length))
        val isCommand = commandsOnly || text.startsWith("/")
        if (isCommand && !env.isSingleplayer()) {
            ServerSuggestionCache.maybeProbeRootCommands()
        }

        val cachedServer = if (isCommand) ServerSuggestionCache.cachedSuggestionsFor(textBeforeCursor).orEmpty() else emptyList()
        val analysis = engine.analyze(
            fullText = text,
            cursorPosition = cursor,
            commandsOnly = commandsOnly,
            serverSuggestions = cachedServer,
            completePlayersInCommands = ModernCommandsConfig.completePlayersInCommands,
            explicitTab = explicitTab,
        )
        currentAnalysis = analysis

        if (analysis.shouldQueryServer && !keepSuggestions) {
            val packetText = if (commandsOnly && !textBeforeCursor.startsWith("/")) "/$textBeforeCursor" else textBeforeCursor
            ServerSuggestionCache.scheduleRequest(packetText, immediate = explicitTab)
        }

        if (keepSuggestions) {
            return
        }

        val pastThreshold = if (onlyShowIfCursorPastError) {
            val readerCursor = analysis.primaryParse?.reader?.cursor ?: 0
            cursor >= readerCursor
        } else {
            true
        }

        if (explicitTab) {
            if (analysis.suggestions.isNotEmpty()) {
                pendingExplicitTab = false
                showSuggestions(narrateFirst = true)
            } else if (analysis.shouldQueryServer) {
                pendingExplicitTab = true
            }
        } else if (allowSuggestions && ModernCommandsConfig.autoSuggestions && analysis.isCommand && pastThreshold) {
            if (analysis.suggestions.isNotEmpty()) {
                showSuggestions(narrateFirst = false)
            }
        }
    }

    /**
     * Called when a `CommandSuggestionsS2CPacket` arrives from the server.
     * Merges the server's completions into our live popup without dumping legacy text into chat.
     */
    fun onServerSuggestions(rawSuggestions: Array<String>) {
        val (_, cleaned) = ServerSuggestionCache.recordServerResponse(rawSuggestions)
        if (!ModernCommandsConfig.enabled) return
        if (!input.isFocused && !commandsOnly) return

        // Rebuild dispatcher if the server command list was just discovered.
        engine.invalidateCache()

        val text = input.text
        val cursor = input.cursor
        val wasTabTriggered = pendingExplicitTab
        pendingExplicitTab = false

        val analysis = engine.analyze(
            fullText = text,
            cursorPosition = cursor,
            commandsOnly = commandsOnly,
            serverSuggestions = cleaned,
            completePlayersInCommands = ModernCommandsConfig.completePlayersInCommands,
            explicitTab = wasTabTriggered,
        )
        currentAnalysis = analysis

        if (!keepSuggestions) {
            if (wasTabTriggered && analysis.suggestions.isNotEmpty()) {
                showSuggestions(narrateFirst = true)
                // If Tab triggered a single unambiguous match, let subsequent Tab cycle as in modern MC.
            } else if (allowSuggestions && ModernCommandsConfig.autoSuggestions && analysis.isCommand && analysis.suggestions.isNotEmpty()) {
                showSuggestions(narrateFirst = false)
            } else if (analysis.suggestions.isEmpty()) {
                hide()
            }
        }
    }

    fun showSuggestions(narrateFirst: Boolean) {
        val analysis = currentAnalysis ?: return
        val suggestions = analysis.suggestions
        if (suggestions.isEmpty()) {
            hide()
            return
        }
        var maxTextWidth = 0
        for (suggestion in suggestions) {
            maxTextWidth = maxOf(maxTextWidth, textRenderer.getWidth(suggestion.text))
        }
        val tokenScreenX = inputHook.`moderncommands$getScreenX`(analysis.suggestionRangeStart)
        val inputOriginX = inputHook.`moderncommands$getScreenX`(0)
        val lineLimit = lineLimitProvider()
        val anchorY = if (anchorToBottom) screen.height - 12 else input.y + inputHook.`moderncommands$getHeight`() + 2
        val box = SuggestionListModel.computeBox(
            tokenScreenX = tokenScreenX,
            inputOriginX = inputOriginX,
            inputInnerWidth = input.innerWidth,
            inputHasBorder = input.hasBorder(),
            maxSuggestionWidth = maxTextWidth,
            suggestionCount = suggestions.size,
            lineLimit = lineLimit,
            anchorToBottom = anchorToBottom,
            anchorY = anchorY,
        )
        val model = SuggestionListModel(
            x = box[0],
            y = box[1],
            width = box[2],
            height = box[3],
            suggestions = suggestions,
            originalContents = input.text,
            lineLimit = lineLimit,
            lineStartOffset = lineStartOffset,
        )
        listModel = model
        selectSuggestion(model, 0)
        // Keep lastMouse reset so opening the popup doesn't immediately jump selection under an idle cursor.
        lastMouseX = -1
        lastMouseY = -1
    }

    private fun selectSuggestion(model: SuggestionListModel, index: Int) {
        val selected = model.select(index)
        updateGhostSuffix(model, selected)
    }

    private fun updateGhostSuffix(model: SuggestionListModel, suggestion: Suggestion) {
        val applied = suggestion.apply(model.originalContents)
        val suffix = SuggestionMatching.calculateSuggestionSuffix(input.text, applied)
        inputHook.`moderncommands$setSuggestion`(suffix)
    }

    private fun useSuggestion(model: SuggestionListModel) {
        val (applied, cursor) = model.applyCurrentSuggestion()
        keepSuggestions = true
        input.text = applied
        input.cursor = cursor
        input.selectionEnd = cursor
        lastText = input.text
        lastCursor = input.cursor
        selectSuggestion(model, model.current)
        keepSuggestions = false
        model.tabCycles = true
        // Re-parse for updated syntax highlighting without closing the cycling list.
        val textBeforeCursor = applied.substring(0, cursor.coerceIn(0, applied.length))
        val cachedServer = ServerSuggestionCache.cachedSuggestionsFor(textBeforeCursor).orEmpty()
        currentAnalysis = engine.analyze(
            fullText = applied,
            cursorPosition = cursor,
            commandsOnly = commandsOnly,
            serverSuggestions = cachedServer,
            completePlayersInCommands = ModernCommandsConfig.completePlayersInCommands,
            explicitTab = false,
        )
    }

    /**
     * Handles keyboard input with exact modern Minecraft priority:
     * - When popup is visible: UP, DOWN, TAB (and Shift+TAB), ESCAPE.
     * - When popup is hidden: TAB opens suggestions (and immediately applies if already ready!).
     */
    fun keyPressed(keyCode: Int): Boolean {
        if (!ModernCommandsConfig.enabled) return false
        if (!input.isFocused && !commandsOnly) return false

        val model = listModel
        if (model != null) {
            when (keyCode) {
                Keyboard.KEY_UP -> {
                    val selected = model.cycle(-1)
                    updateGhostSuffix(model, selected)
                    model.tabCycles = false
                    return true
                }
                Keyboard.KEY_DOWN -> {
                    val selected = model.cycle(1)
                    updateGhostSuffix(model, selected)
                    model.tabCycles = false
                    return true
                }
                Keyboard.KEY_TAB -> {
                    if (model.tabCycles) {
                        val dir = if (Screen.isShiftDown()) -1 else 1
                        val selected = model.cycle(dir)
                        updateGhostSuffix(model, selected)
                    }
                    useSuggestion(model)
                    return true
                }
                Keyboard.KEY_ESCAPE -> {
                    hide()
                    return true
                }
            }
            return false
        }

        if (keyCode == Keyboard.KEY_TAB) {
            allowSuggestions = true
            updateCommandInfo(explicitTab = true)
            // If suggestions popped open immediately and there is only 1 match (e.g. player name),
            // let the popup appear cleanly (modern MC shows the box on first Tab, or fills on second;
            // if only 1 suggestion in a regular message, filling immediately matches fast chat workflow!).
            val opened = listModel
            if (opened != null && opened.suggestions.size == 1 && currentAnalysis?.isCommand == false) {
                useSuggestion(opened)
                hide()
            }
            return true
        }
        return false
    }

    fun mouseClicked(mouseX: Int, mouseY: Int, mouseButton: Int): Boolean {
        if (!ModernCommandsConfig.enabled || mouseButton != 0) return false
        val model = listModel ?: return false
        if (!model.contains(mouseX, mouseY)) return false
        val row = model.rowIndexAt(mouseY)
        if (row >= 0) {
            selectSuggestion(model, row)
            useSuggestion(model)
            // After clicking a suggestion, update for next argument if appropriate.
            hide()
            updateCommandInfo(explicitTab = false)
        }
        return true
    }

    fun mouseScrolled(mouseX: Int, mouseY: Int, wheelDelta: Int): Boolean {
        if (!ModernCommandsConfig.enabled || wheelDelta == 0) return false
        val model = listModel ?: return false
        if (!model.contains(mouseX, mouseY)) return false
        val dir = if (wheelDelta > 0) 1.0 else -1.0
        return model.scroll(dir)
    }

    fun render(mouseX: Int, mouseY: Int) {
        if (!ModernCommandsConfig.enabled) return
        if (!input.isFocused && !commandsOnly) return
        if (!renderSuggestions(mouseX, mouseY)) {
            renderUsage()
        }
    }

    private fun renderSuggestions(mouseX: Int, mouseY: Int): Boolean {
        val model = listModel ?: return false
        val fillColor = fillColorProvider()
        val visible = model.visibleCount
        val hasAbove = model.hasEntriesAbove
        val hasBelow = model.hasEntriesBelow
        val hasScroll = hasAbove || hasBelow

        val mouseMoved = lastMouseX != -1 && (mouseX != lastMouseX || mouseY != lastMouseY)
        lastMouseX = mouseX
        lastMouseY = mouseY

        if (hasScroll) {
            GuiElement.fill(model.x, model.y - 1, model.x + model.width, model.y, fillColor)
            GuiElement.fill(model.x, model.y + model.height, model.x + model.width, model.y + model.height + 1, fillColor)
            if (hasAbove) {
                var i = 0
                while (i < model.width) {
                    GuiElement.fill(model.x + i, model.y - 1, model.x + i + 1, model.y, -1)
                    i += 2
                }
            }
            if (hasBelow) {
                var i = 0
                while (i < model.width) {
                    GuiElement.fill(
                        model.x + i,
                        model.y + model.height,
                        model.x + i + 1,
                        model.y + model.height + 1,
                        -1,
                    )
                    i += 2
                }
            }
        }

        var hoveredAny = false
        for (i in 0 until visible) {
            val entryIndex = i + model.offset
            val suggestion = model.suggestions[entryIndex]
            val rowTop = model.y + SuggestionListModel.LINE_HEIGHT * i
            val rowBottom = rowTop + SuggestionListModel.LINE_HEIGHT
            GuiElement.fill(model.x, rowTop, model.x + model.width, rowBottom, fillColor)

            if (mouseX > model.x && mouseX < model.x + model.width && mouseY > rowTop && mouseY < rowBottom) {
                if (mouseMoved) {
                    selectSuggestion(model, entryIndex)
                }
                hoveredAny = true
            }

            val textColor = if (entryIndex == model.current) {
                CommandSyntaxHighlighter.COLOR_SELECTED_SUGGESTION
            } else {
                CommandSyntaxHighlighter.COLOR_UNSELECTED_SUGGESTION
            }
            textRenderer.drawWithShadow(
                suggestion.text,
                (model.x + 1).toFloat(),
                (rowTop + 2).toFloat(),
                textColor,
            )
        }

        if (hoveredAny) {
            val tooltip = model.currentSuggestion().tooltip
            if (tooltip != null) {
                renderSimpleTooltip(tooltip.string, mouseX, mouseY)
            }
        }
        return true
    }

    private fun renderUsage() {
        if (!ModernCommandsConfig.showUsageHints) return
        val analysis = currentAnalysis ?: return
        val lines = analysis.usageLines
        if (lines.isEmpty()) return

        val fillColor = fillColorProvider()
        var maxWidth = 0
        for (line in lines) {
            maxWidth = maxOf(maxWidth, textRenderer.getWidth(line.text))
        }
        val originX = inputHook.`moderncommands$getScreenX`(0)
        val maxX = maxOf(0, originX + input.innerWidth - maxWidth)
        val usageX = inputHook.`moderncommands$getScreenX`(analysis.usageStartCharIndex).coerceIn(0, maxX)

        for (i in lines.indices) {
            val line = lines[i]
            val rowY = if (anchorToBottom) {
                screen.height - 27 - SuggestionListModel.LINE_HEIGHT * i
            } else {
                (input.y + inputHook.`moderncommands$getHeight`() + 2) + SuggestionListModel.LINE_HEIGHT * i
            }
            GuiElement.fill(usageX - 1, rowY, usageX + maxWidth + 1, rowY + SuggestionListModel.LINE_HEIGHT, fillColor)
            textRenderer.drawWithShadow(line.text, usageX.toFloat(), (rowY + 2).toFloat(), line.color)
        }
    }

    private fun renderSimpleTooltip(text: String, mouseX: Int, mouseY: Int) {
        val textW = textRenderer.getWidth(text)
        val textH = 8
        var x = mouseX + 12
        var y = mouseY - 12
        if (x + textW + 4 > screen.width) x = maxOf(4, screen.width - textW - 4)
        if (x < 4) x = 4
        if (y + textH + 6 > screen.height) y = screen.height - textH - 6
        if (y < 4) y = 4

        val bg = 0xF0100010.toInt()
        GuiElement.fill(x - 3, y - 4, x + textW + 3, y - 3, bg)
        GuiElement.fill(x - 3, y + textH + 3, x + textW + 3, y + textH + 4, bg)
        GuiElement.fill(x - 3, y - 3, x + textW + 3, y + textH + 3, bg)
        GuiElement.fill(x - 4, y - 3, x - 3, y + textH + 3, bg)
        GuiElement.fill(x + textW + 3, y - 3, x + textW + 4, y + textH + 3, bg)
        textRenderer.drawWithShadow(text, x.toFloat(), y.toFloat(), 0xFFFFFFFF.toInt())
    }
}
