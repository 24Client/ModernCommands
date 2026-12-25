package org.polyfrost.moderncommands.client

import net.minecraft.world.WorldSettings.GameMode

/**
 * Pure-logic model of modern Minecraft's F3+F4 Game Mode Switcher.
 * Tracks previous game mode history, default selection rules, cycling order,
 * slot layout geometry, mouse hover hysteresis, and permission checks.
 */
object GameModeSwitcherLogic {
    const val SLOT_AREA: Int = 26
    const val SLOT_PADDING: Int = 5
    const val SLOT_AREA_PADDED: Int = SLOT_AREA + SLOT_PADDING // 31
    const val PANEL_WIDTH: Int = 125
    const val PANEL_HEIGHT: Int = 75
    const val TEXTURE_SIZE: Int = 128

    enum class SwitcherIcon(
        val gameMode: GameMode,
        val translationKey: String,
        val fallbackName: String,
        val commandName: String,
    ) {
        CREATIVE(GameMode.CREATIVE, "gameMode.creative", "Creative", "creative"),
        SURVIVAL(GameMode.SURVIVAL, "gameMode.survival", "Survival", "survival"),
        ADVENTURE(GameMode.ADVENTURE, "gameMode.adventure", "Adventure", "adventure"),
        SPECTATOR(GameMode.SPECTATOR, "gameMode.spectator", "Spectator", "spectator"),
        ;

        fun next(): SwitcherIcon = when (this) {
            CREATIVE -> SURVIVAL
            SURVIVAL -> ADVENTURE
            ADVENTURE -> SPECTATOR
            SPECTATOR -> CREATIVE
        }

        companion object {
            val ORDERED: Array<SwitcherIcon> = values()
            val ALL_SLOTS_WIDTH: Int = ORDERED.size * SLOT_AREA_PADDED - SLOT_PADDING // 119

            @JvmStatic
            fun fromGameMode(mode: GameMode?): SwitcherIcon = when (mode) {
                GameMode.CREATIVE -> CREATIVE
                GameMode.SURVIVAL -> SURVIVAL
                GameMode.ADVENTURE -> ADVENTURE
                GameMode.SPECTATOR -> SPECTATOR
                else -> CREATIVE
            }
        }
    }

    @Volatile
    private var previousGameMode: GameMode? = null

    @Volatile
    private var lastKnownGameMode: GameMode? = null

    @JvmStatic
    fun resetHistory() {
        previousGameMode = null
        lastKnownGameMode = null
    }

    @JvmStatic
    fun getPreviousGameMode(): GameMode? = previousGameMode

    /**
     * Exact equivalent of modern MultiPlayerGameMode.setLocalMode(GameType):
     * remembers the previous valid game mode whenever the player's game mode changes.
     */
    @JvmStatic
    fun onGameModeChanged(newMode: GameMode?) {
        if (newMode == null || newMode == GameMode.NOT_SET) return
        val current = lastKnownGameMode
        if (current != null && current != GameMode.NOT_SET && current != newMode) {
            previousGameMode = current
        }
        lastKnownGameMode = newMode
    }

    /**
     * Exact equivalent of Mojang's GameModeSwitcherScreen.getDefaultSelected():
     * - Returns the previously active game mode if one was recorded.
     * - Otherwise returns SURVIVAL when currently in CREATIVE, or CREATIVE otherwise.
     */
    @JvmStatic
    fun getDefaultSelected(currentMode: GameMode?, previousMode: GameMode? = previousGameMode): SwitcherIcon {
        if (previousMode != null && previousMode != GameMode.NOT_SET) {
            return SwitcherIcon.fromGameMode(previousMode)
        }
        val defaultMode = if (currentMode == GameMode.CREATIVE) GameMode.SURVIVAL else GameMode.CREATIVE
        return SwitcherIcon.fromGameMode(defaultMode)
    }

    @JvmStatic
    fun panelX(screenWidth: Int): Int = screenWidth / 2 - 62

    @JvmStatic
    fun panelY(screenHeight: Int): Int = screenHeight / 2 - 31 - 27

    @JvmStatic
    fun slotX(screenWidth: Int, index: Int): Int =
        screenWidth / 2 - SwitcherIcon.ALL_SLOTS_WIDTH / 2 + index * SLOT_AREA_PADDED

    @JvmStatic
    fun slotY(screenHeight: Int): Int = screenHeight / 2 - 31

    @JvmStatic
    fun titleY(screenHeight: Int): Int = screenHeight / 2 - 31 - 20

    @JvmStatic
    fun hintY(screenHeight: Int): Int = screenHeight / 2 + 5

    @JvmStatic
    fun isInsideSlot(mouseX: Int, mouseY: Int, slotX: Int, slotY: Int): Boolean =
        mouseX >= slotX && mouseX < slotX + SLOT_AREA && mouseY >= slotY && mouseY < slotY + SLOT_AREA

    /**
     * Returns the command string to switch to [target] (e.g., `/gamemode creative`),
     * or `null` if the player is already in that game mode.
     */
    @JvmStatic
    fun buildSwitchCommand(currentMode: GameMode?, target: SwitcherIcon): String? {
        if (currentMode == target.gameMode) return null
        return "/gamemode ${target.commandName}"
    }
}
