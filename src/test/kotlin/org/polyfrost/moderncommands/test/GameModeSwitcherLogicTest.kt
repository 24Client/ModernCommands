package org.polyfrost.moderncommands.test

import net.minecraft.world.WorldSettings.GameMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.polyfrost.moderncommands.client.GameModeSwitcherLogic
import org.polyfrost.moderncommands.client.GameModeSwitcherLogic.SwitcherIcon

class GameModeSwitcherLogicTest {

    @BeforeEach
    fun resetState() {
        GameModeSwitcherLogic.resetHistory()
    }

    @Test
    fun `default selection matches modern Minecraft rules with and without previous mode`() {
        // First time in Creative -> defaults to Survival.
        assertEquals(SwitcherIcon.SURVIVAL, GameModeSwitcherLogic.getDefaultSelected(GameMode.CREATIVE))
        // First time in Survival / Adventure / Spectator -> defaults to Creative.
        assertEquals(SwitcherIcon.CREATIVE, GameModeSwitcherLogic.getDefaultSelected(GameMode.SURVIVAL))
        assertEquals(SwitcherIcon.CREATIVE, GameModeSwitcherLogic.getDefaultSelected(GameMode.ADVENTURE))
        assertEquals(SwitcherIcon.CREATIVE, GameModeSwitcherLogic.getDefaultSelected(GameMode.SPECTATOR))

        // Transitioning Creative -> Spectator remembers Creative as previous mode.
        GameModeSwitcherLogic.onGameModeChanged(GameMode.CREATIVE)
        GameModeSwitcherLogic.onGameModeChanged(GameMode.SPECTATOR)
        assertEquals(GameMode.CREATIVE, GameModeSwitcherLogic.getPreviousGameMode())
        assertEquals(SwitcherIcon.CREATIVE, GameModeSwitcherLogic.getDefaultSelected(GameMode.SPECTATOR))

        // Transitioning Spectator -> Adventure remembers Spectator as previous mode.
        GameModeSwitcherLogic.onGameModeChanged(GameMode.ADVENTURE)
        assertEquals(GameMode.SPECTATOR, GameModeSwitcherLogic.getPreviousGameMode())
        assertEquals(SwitcherIcon.SPECTATOR, GameModeSwitcherLogic.getDefaultSelected(GameMode.ADVENTURE))

        // Re-applying the same mode does not overwrite previous mode.
        GameModeSwitcherLogic.onGameModeChanged(GameMode.ADVENTURE)
        assertEquals(GameMode.SPECTATOR, GameModeSwitcherLogic.getPreviousGameMode())
    }

    @Test
    fun `F4 cycling follows exact vanilla order and wraps around`() {
        assertEquals(SwitcherIcon.SURVIVAL, SwitcherIcon.CREATIVE.next())
        assertEquals(SwitcherIcon.ADVENTURE, SwitcherIcon.SURVIVAL.next())
        assertEquals(SwitcherIcon.SPECTATOR, SwitcherIcon.ADVENTURE.next())
        assertEquals(SwitcherIcon.CREATIVE, SwitcherIcon.SPECTATOR.next())
    }

    @Test
    fun `buildSwitchCommand skips no-op switches and formats exact gamemode command`() {
        assertNull(GameModeSwitcherLogic.buildSwitchCommand(GameMode.CREATIVE, SwitcherIcon.CREATIVE))
        assertEquals("/gamemode survival", GameModeSwitcherLogic.buildSwitchCommand(GameMode.CREATIVE, SwitcherIcon.SURVIVAL))
        assertEquals("/gamemode spectator", GameModeSwitcherLogic.buildSwitchCommand(GameMode.SURVIVAL, SwitcherIcon.SPECTATOR))
        assertEquals("/gamemode adventure", GameModeSwitcherLogic.buildSwitchCommand(GameMode.CREATIVE, SwitcherIcon.ADVENTURE))
    }

    @Test
    fun `panel and slot geometry match exact Mojang GameModeSwitcherScreen coordinates`() {
        val w = 480
        val h = 270
        assertEquals(119, SwitcherIcon.ALL_SLOTS_WIDTH)
        assertEquals(w / 2 - 62, GameModeSwitcherLogic.panelX(w))
        assertEquals(h / 2 - 58, GameModeSwitcherLogic.panelY(h))
        assertEquals(w / 2 - 59, GameModeSwitcherLogic.slotX(w, 0))
        assertEquals(w / 2 - 59 + 31, GameModeSwitcherLogic.slotX(w, 1))
        assertEquals(h / 2 - 31, GameModeSwitcherLogic.slotY(h))
        assertEquals(h / 2 - 51, GameModeSwitcherLogic.titleY(h))
        assertEquals(h / 2 + 5, GameModeSwitcherLogic.hintY(h))

        val sx = GameModeSwitcherLogic.slotX(w, 0)
        val sy = GameModeSwitcherLogic.slotY(h)
        assertTrue(GameModeSwitcherLogic.isInsideSlot(sx, sy, sx, sy))
        assertTrue(GameModeSwitcherLogic.isInsideSlot(sx + 25, sy + 25, sx, sy))
        assertFalse(GameModeSwitcherLogic.isInsideSlot(sx + 26, sy + 25, sx, sy))
        assertFalse(GameModeSwitcherLogic.isInsideSlot(sx - 1, sy, sx, sy))
    }
}
