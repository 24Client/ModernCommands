package org.polyfrost.moderncommands.client

import net.minecraft.block.Blocks
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiElement
import net.minecraft.client.gui.screen.Screen
import net.minecraft.client.render.platform.GlStateManager
import net.minecraft.client.render.platform.Lighting
import net.minecraft.client.resource.language.I18n
import net.minecraft.item.ItemStack
import net.minecraft.item.Items
import net.minecraft.resource.Identifier
import net.minecraft.text.LiteralText
import org.lwjgl.input.Keyboard
import org.polyfrost.moderncommands.client.GameModeSwitcherLogic.SwitcherIcon

/**
 * Pixel-exact backport of modern Minecraft's F3+F4 Game Mode Switcher screen.
 */
class GameModeSwitcherScreen(
    private var ignoreInitialF4: Boolean = false,
) : Screen() {

    companion object {
        private val RESOURCE_PACK_TEXTURE = Identifier("minecraft", "textures/gui/container/gamemode_switcher.png")
        private val BUILTIN_TEXTURE = Identifier("moderncommands", "textures/gui/gamemode_switcher.png")
        private const val TEXT_WHITE: Int = 0xFFFFFFFF.toInt()
        private const val NO_PERMISSION_MESSAGE: String =
            "\u00a7e[Debug]:\u00a7r Unable to open game mode switcher, no permission"

        @JvmStatic
        fun tryHandleF3F4(mc: Minecraft): Boolean {
            if (!ModernCommandsConfig.enabled || !ModernCommandsConfig.gameModeSwitcher) return false
            if (mc.screen != null || mc.player == null || mc.interactionManager == null) return false
            if (!Keyboard.getEventKeyState() || Keyboard.isRepeatEvent()) return false
            if (Keyboard.getEventKey() != Keyboard.KEY_F4 || !Keyboard.isKeyDown(Keyboard.KEY_F3)) return false

            if (!canOpenSwitcher(mc)) {
                mc.gui?.chat?.addMessage(LiteralText(NO_PERMISSION_MESSAGE))
                return true
            }

            mc.openScreen(GameModeSwitcherScreen(ignoreInitialF4 = true))
            return true
        }

        private fun canOpenSwitcher(mc: Minecraft): Boolean {
            if (!mc.isIntegratedServerRunning) {
                // On 1.8.9 multiplayer servers, plugin permissions (e.g. LuckPerms/EssentialsX/Housing)
                // often grant /gamemode without syncing OP level 2 to the client, so allow opening and
                // let the server validate /gamemode cleanly.
                return true
            }
            val server = mc.server ?: return true
            val player = mc.player ?: return false
            val serverPlayer = server.playerManager?.get(player.name) ?: return true
            return serverPlayer.canUseCommand(2, "gamemode")
        }
    }

    private val defaultSelection: SwitcherIcon
    private var currentlyHovered: SwitcherIcon
    private var firstMouseX: Int = 0
    private var firstMouseY: Int = 0
    private var setFirstMousePos: Boolean = false
    private var confirmedOrClosed: Boolean = false

    private val iconStacks: Map<SwitcherIcon, ItemStack> = mapOf(
        SwitcherIcon.CREATIVE to ItemStack(Blocks.GRASS),
        SwitcherIcon.SURVIVAL to ItemStack(Items.IRON_SWORD),
        SwitcherIcon.ADVENTURE to ItemStack(Items.FILLED_MAP),
        SwitcherIcon.SPECTATOR to ItemStack(Items.ENDER_EYE),
    )

    init {
        val currentMode = Minecraft.getInstance()?.interactionManager?.gameMode
        defaultSelection = GameModeSwitcherLogic.getDefaultSelected(currentMode)
        currentlyHovered = defaultSelection
    }

    override fun init() {
        super.init()
        currentlyHovered = defaultSelection
        setFirstMousePos = false
    }

    override fun tick() {
        super.tick()
        // Safety net for ultra-fast F3+F4 taps where F3 was already released before handleKeyboard() ran.
        if (!confirmedOrClosed && !Keyboard.isKeyDown(Keyboard.KEY_F3)) {
            confirmAndClose()
        }
    }

    override fun handleKeyboard() {
        val key = Keyboard.getEventKey()
        val pressed = Keyboard.getEventKeyState()

        if (key == Keyboard.KEY_F3 && !pressed) {
            confirmAndClose()
            return
        }

        if (pressed && key == Keyboard.KEY_F4) {
            if (ignoreInitialF4) {
                ignoreInitialF4 = false
                return
            }
            if (!Keyboard.isRepeatEvent()) {
                setFirstMousePos = false
                currentlyHovered = currentlyHovered.next()
            }
            return
        }

        // Delegate Escape and other keys to Screen (Escape cancels without switching game mode).
        super.handleKeyboard()
    }

    override fun keyPressed(chr: Char, key: Int) {
        if (key == Keyboard.KEY_ESCAPE) {
            confirmedOrClosed = true
            minecraft.openScreen(null)
            return
        }
        super.keyPressed(chr, key)
    }

    private fun confirmAndClose() {
        if (confirmedOrClosed) return
        confirmedOrClosed = true
        val mc = minecraft ?: Minecraft.getInstance()
        val currentMode = mc?.interactionManager?.gameMode
        val command = GameModeSwitcherLogic.buildSwitchCommand(currentMode, currentlyHovered)
        if (command != null) {
            mc?.player?.sendChat(command)
        }
        mc?.openScreen(null)
    }

    override fun render(mouseX: Int, mouseY: Int, tickDelta: Float) {
        val panelX = GameModeSwitcherLogic.panelX(width)
        val panelY = GameModeSwitcherLogic.panelY(height)
        val texture = resolveTexture()

        GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f)
        GlStateManager.enableBlend()
        GlStateManager.blendFuncSeparate(770, 771, 1, 0)
        minecraft.textureManager.bind(texture)

        // 125x75 main translucent panel
        GuiElement.drawTexture(
            panelX,
            panelY,
            0.0f,
            0.0f,
            GameModeSwitcherLogic.PANEL_WIDTH,
            GameModeSwitcherLogic.PANEL_HEIGHT,
            GameModeSwitcherLogic.TEXTURE_SIZE.toFloat(),
            GameModeSwitcherLogic.TEXTURE_SIZE.toFloat(),
        )

        // Mouse hover hysteresis matching Mojang's GameModeSwitcherScreen
        if (!setFirstMousePos) {
            firstMouseX = mouseX
            firstMouseY = mouseY
            setFirstMousePos = true
        }
        val mouseUnmoved = mouseX == firstMouseX && mouseY == firstMouseY

        val slotY = GameModeSwitcherLogic.slotY(height)
        for (i in SwitcherIcon.ORDERED.indices) {
            val icon = SwitcherIcon.ORDERED[i]
            val slotX = GameModeSwitcherLogic.slotX(width, i)
            if (!mouseUnmoved && GameModeSwitcherLogic.isInsideSlot(mouseX, mouseY, slotX, slotY)) {
                currentlyHovered = icon
            }
        }

        // Draw all 4 slots + selection frame
        for (i in SwitcherIcon.ORDERED.indices) {
            val icon = SwitcherIcon.ORDERED[i]
            val slotX = GameModeSwitcherLogic.slotX(width, i)
            minecraft.textureManager.bind(texture)
            GlStateManager.color4f(1.0f, 1.0f, 1.0f, 1.0f)
            GlStateManager.enableBlend()
            // Unselected 26x26 slot at UV (0, 75)
            GuiElement.drawTexture(
                slotX,
                slotY,
                0.0f,
                75.0f,
                GameModeSwitcherLogic.SLOT_AREA,
                GameModeSwitcherLogic.SLOT_AREA,
                GameModeSwitcherLogic.TEXTURE_SIZE.toFloat(),
                GameModeSwitcherLogic.TEXTURE_SIZE.toFloat(),
            )
            // Gold 26x26 selection border at UV (26, 75)
            if (currentlyHovered == icon) {
                GuiElement.drawTexture(
                    slotX,
                    slotY,
                    26.0f,
                    75.0f,
                    GameModeSwitcherLogic.SLOT_AREA,
                    GameModeSwitcherLogic.SLOT_AREA,
                    GameModeSwitcherLogic.TEXTURE_SIZE.toFloat(),
                    GameModeSwitcherLogic.TEXTURE_SIZE.toFloat(),
                )
            }
        }

        // Draw 16x16 item icons centered inside each 26x26 slot
        Lighting.turnOnGui()
        GlStateManager.enableRescaleNormal()
        GlStateManager.enableDepthTest()
        for (i in SwitcherIcon.ORDERED.indices) {
            val icon = SwitcherIcon.ORDERED[i]
            val slotX = GameModeSwitcherLogic.slotX(width, i)
            val stack = iconStacks[icon] ?: continue
            itemRenderer.renderGuiItem(stack, slotX + 5, slotY + 5)
        }
        GlStateManager.disableDepthTest()
        GlStateManager.disableRescaleNormal()
        Lighting.turnOff()

        // Centered selected game mode title above slots
        val title = resolveModeLabel(currentlyHovered)
        drawCenteredString(textRenderer, title, width / 2, GameModeSwitcherLogic.titleY(height), TEXT_WHITE)

        // Centered "[ F4 ] Next" tip below slots with AQUA key name
        val hint = "[ \u00a7bF4\u00a7f ] Next"
        drawCenteredString(textRenderer, hint, width / 2, GameModeSwitcherLogic.hintY(height), TEXT_WHITE)
    }

    private fun resolveModeLabel(icon: SwitcherIcon): String {
        val translated = I18n.translate(icon.translationKey)
        return if (translated == icon.translationKey || translated.isBlank()) icon.fallbackName else translated
    }

    private fun resolveTexture(): Identifier {
        return try {
            minecraft.resourceManager.getResource(RESOURCE_PACK_TEXTURE)
            RESOURCE_PACK_TEXTURE
        } catch (_: Exception) {
            BUILTIN_TEXTURE
        }
    }

    override fun shouldPauseGame(): Boolean = false
}
