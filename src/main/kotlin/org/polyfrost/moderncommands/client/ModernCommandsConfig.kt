package org.polyfrost.moderncommands.client

import org.polyfrost.moderncommands.ModernCommandsConstants
import org.polyfrost.oneconfig.api.config.v1.Config
import org.polyfrost.oneconfig.api.config.v1.annotations.Slider
import org.polyfrost.oneconfig.api.config.v1.annotations.Switch

object ModernCommandsConfig : Config(
    "${ModernCommandsConstants.ID}.json",
    ModernCommandsConstants.NAME,
    Category.QOL,
) {
    @JvmStatic
    @Switch(
        title = "Enable Modern Commands",
        description = "Use modern command suggestions, syntax highlighting, and usage hints.",
        category = "General",
    )
    var enabled = true

    @JvmStatic
    @Switch(
        title = "Auto-Show Suggestions",
        description = "Show matching command suggestions automatically as you type.",
        category = "General",
    )
    var autoSuggestions = true

    @JvmStatic
    @Switch(
        title = "Syntax Highlighting",
        description = "Color-code commands, arguments, and syntax errors in the input box.",
        category = "General",
    )
    var syntaxHighlighting = true

    @JvmStatic
    @Switch(
        title = "Usage & Error Hints",
        description = "Show expected command arguments and syntax error hints above the input box.",
        category = "General",
    )
    var showUsageHints = true

    @JvmStatic
    @Switch(
        title = "Complete Player Names in Commands",
        description = "Suggest online player names when typing command arguments.",
        category = "General",
    )
    var completePlayersInCommands = true

    @JvmStatic
    @Switch(
        title = "Hypixel Command Schemas",
        description = "Add built-in autocomplete and syntax highlighting for Hypixel proxy commands.",
        category = "General",
    )
    var hypixelCommandSchemas = true

    @JvmStatic
    @Switch(
        title = "Command Block Support",
        description = "Enable modern suggestions and syntax highlighting in command blocks.",
        category = "General",
    )
    var commandBlockSupport = true

    @JvmStatic
    @Switch(
        title = "Game Mode Switcher (F3+F4)",
        description = "Open the quick game mode switcher menu when pressing F3+F4.",
        category = "Game Mode Switcher",
    )
    var gameModeSwitcher = true

    @JvmStatic
    @Slider(
        title = "Max Visible Suggestions",
        description = "Maximum number of suggestion rows shown at once in chat.",
        category = "Appearance",
        min = 3f,
        max = 20f,
        step = 1f,
    )
    var maxVisibleSuggestions = 10f

    @JvmStatic
    @Slider(
        title = "Background Opacity",
        description = "Opacity of the suggestion and usage box background.",
        category = "Appearance",
        min = 0f,
        max = 255f,
        step = 1f,
    )
    var backgroundOpacity = 208f

    init {
        addDependency("autoSuggestions", "enabled")
        addDependency("syntaxHighlighting", "enabled")
        addDependency("showUsageHints", "enabled")
        addDependency("completePlayersInCommands", "enabled")
        addDependency("hypixelCommandSchemas", "enabled")
        addDependency("commandBlockSupport", "enabled")
        addDependency("gameModeSwitcher", "enabled")
        addDependency("maxVisibleSuggestions", "enabled")
        addDependency("backgroundOpacity", "enabled")
    }

    @JvmStatic
    fun chatFillColor(): Int {
        val alpha = backgroundOpacity.toInt().coerceIn(0, 255)
        return alpha shl 24
    }

    @JvmStatic
    fun chatLineLimit(): Int = maxVisibleSuggestions.toInt().coerceIn(3, 20)
}
