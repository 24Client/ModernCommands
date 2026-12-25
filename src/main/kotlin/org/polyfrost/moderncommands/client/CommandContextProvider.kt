package org.polyfrost.moderncommands.client

import com.mojang.brigadier.CommandDispatcher
import net.minecraft.block.Block
import net.minecraft.client.Minecraft
import net.minecraft.enchantment.Enchantment
import net.minecraft.entity.Entities
import net.minecraft.entity.living.effect.StatusEffect
import net.minecraft.entity.particle.ParticleType
import net.minecraft.item.Item
import net.minecraft.util.math.BlockPos
import net.minecraft.world.HitResult
import org.polyfrost.oneconfig.api.hypixel.v1.HypixelUtils
import java.lang.reflect.Field
import java.util.Locale

data class BlockCoords(val x: Int, val y: Int, val z: Int)

/**
 * Abstraction over game state needed for command parsing, syntax highlighting, and tab completions.
 * Decoupled from Minecraft singletons so the full Brigadier engine is cleanly unit-testable.
 */
interface CommandEnvironment {
    fun onlinePlayers(): List<String>
    fun blockIds(): List<String>
    fun itemIds(): List<String>
    fun entityIds(): List<String>
    fun effectIds(): List<String>
    fun enchantmentIds(): List<String>
    fun particleIds(): List<String>
    fun gameRuleNames(): List<String>
    fun lookedAtBlock(): BlockCoords?
    fun isSingleplayer(): Boolean
    fun isHypixel(): Boolean
    fun serverProvidedCommandList(): Boolean
    fun availableServerCommandNames(): Set<String>
    fun singleplayerCustomUsages(): Map<String, String>
    fun clientCommandDispatcher(): CommandDispatcher<*>?
}

/**
 * Live Minecraft 1.8.9 implementation of [CommandEnvironment].
 */
object MinecraftCommandEnvironment : CommandEnvironment {
    private val VALID_PLAYER_NAME = Regex("^[A-Za-z0-9_.*-]{1,20}$")

    @Volatile
    private var cachedBlockIds: List<String>? = null

    @Volatile
    private var cachedItemIds: List<String>? = null

    @Volatile
    private var cachedEntityIds: List<String>? = null

    @Volatile
    private var cachedEffectIds: List<String>? = null

    @Volatile
    private var cachedEnchantmentIds: List<String>? = null

    @Volatile
    private var cachedParticleIds: List<String>? = null

    private val clientDispatcherField: Field? by lazy {
        try {
            val clazz = Class.forName("org.polyfrost.oneconfig.internal.legacy.command.ClientCommandInternals")
            clazz.getDeclaredField("activeDispatcher").apply { isAccessible = true }
        } catch (_: Throwable) {
            null
        }
    }

    override fun onlinePlayers(): List<String> {
        val mc = Minecraft.getInstance() ?: return emptyList()
        val handler = mc.getNetworkHandler() ?: return emptyList()
        val entries = handler.onlinePlayers ?: return emptyList()
        val names = LinkedHashSet<String>()
        for (info in entries) {
            val profile = info.profile ?: continue
            val name = profile.name ?: continue
            val uuid = profile.id
            // Hypixel / Citizens tab-list NPCs use UUID version 2; real online players use v4 and offline players v3.
            if (uuid != null && uuid.version() == 2) continue
            if (!isValidPlayerName(name)) continue
            names.add(name)
        }
        return names.sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    @JvmStatic
    fun isValidPlayerName(name: String): Boolean {
        if (name.isEmpty() || name.indexOf('\u00a7') >= 0) return false
        return VALID_PLAYER_NAME.matches(name)
    }

    override fun blockIds(): List<String> {
        cachedBlockIds?.let { return it }
        val result = Block.REGISTRY.keySet().map { it.toString() }.sorted()
        if (result.isNotEmpty()) cachedBlockIds = result
        return result
    }

    override fun itemIds(): List<String> {
        cachedItemIds?.let { return it }
        val result = Item.REGISTRY.keySet().map { it.toString() }.sorted()
        if (result.isNotEmpty()) cachedItemIds = result
        return result
    }

    override fun entityIds(): List<String> {
        cachedEntityIds?.let { return it }
        val result = Entities.getKeys().sorted()
        if (result.isNotEmpty()) cachedEntityIds = result
        return result
    }

    override fun effectIds(): List<String> {
        cachedEffectIds?.let { return it }
        val result = StatusEffect.getKeys().map { it.toString() }.sorted()
        if (result.isNotEmpty()) cachedEffectIds = result
        return result
    }

    override fun enchantmentIds(): List<String> {
        cachedEnchantmentIds?.let { return it }
        val result = Enchantment.getKeys().map { it.toString() }.sorted()
        if (result.isNotEmpty()) cachedEnchantmentIds = result
        return result
    }

    override fun particleIds(): List<String> {
        cachedParticleIds?.let { return it }
        val result = ParticleType.getBasicTypes().sorted()
        if (result.isNotEmpty()) cachedParticleIds = result
        return result
    }

    override fun gameRuleNames(): List<String> {
        val mc = Minecraft.getInstance()
        val server = mc?.server
        if (server != null && server.worlds.isNotEmpty()) {
            val world = server.worlds[0]
            if (world != null) {
                return world.gameRules.all.sorted()
            }
        }
        val clientWorld = mc?.world
        if (clientWorld != null) {
            return clientWorld.gameRules.all.sorted()
        }
        return DEFAULT_1_8_9_GAMERULES
    }

    override fun lookedAtBlock(): BlockCoords? {
        val hit = Minecraft.getInstance()?.crosshairTarget ?: return null
        if (hit.type != HitResult.Type.BLOCK) return null
        val pos: BlockPos = hit.pos ?: return null
        return BlockCoords(pos.x, pos.y, pos.z)
    }

    override fun isSingleplayer(): Boolean {
        val mc = Minecraft.getInstance() ?: return false
        return mc.isIntegratedServerRunning && mc.server != null
    }

    override fun isHypixel(): Boolean {
        if (!ModernCommandsConfig.hypixelCommandSchemas || isSingleplayer()) return false
        val onHypixel = try {
            HypixelUtils.isHypixel()
        } catch (_: Throwable) {
            false
        }
        if (onHypixel) return true
        val address = Minecraft.getInstance()?.currentServerEntry?.ip?.lowercase(Locale.ROOT)?.trim() ?: return false
        val host = address.substringBefore(':').trimEnd('.')
        return host == "hypixel.net" || host.endsWith(".hypixel.net")
    }

    override fun serverProvidedCommandList(): Boolean {
        if (isSingleplayer()) return true
        return ServerSuggestionCache.hasServerCommandList
    }

    override fun availableServerCommandNames(): Set<String> {
        val mc = Minecraft.getInstance() ?: return emptySet()
        if (isSingleplayer()) {
            val server = mc.server ?: return emptySet()
            val player = mc.player ?: return emptySet()
            val serverPlayer = server.playerManager?.get(player.name)
            val sender = serverPlayer ?: server
            val handler = server.commandHandler ?: return emptySet()
            val names = LinkedHashSet<String>()
            for (cmd in handler.getAvailableCommands(sender)) {
                names.add(cmd.name.lowercase(Locale.ROOT))
                for (alias in cmd.aliases) {
                    names.add(alias.lowercase(Locale.ROOT))
                }
            }
            return names
        }
        val merged = LinkedHashSet<String>(ServerSuggestionCache.discoveredCommands)
        // Also learn commands already sent by the player in this session's chat history.
        val recent = mc.gui?.chat?.recentMessages
        if (recent != null) {
            for (msg in recent) {
                extractCommandName(msg)?.let { merged.add(it) }
            }
        }
        return merged
    }

    @JvmStatic
    fun extractCommandName(message: String?): String? {
        if (message == null || !message.startsWith("/")) return null
        val body = message.substring(1).trimStart()
        if (body.isEmpty()) return null
        val end = body.indexOfFirst { Character.isWhitespace(it) }
        val name = (if (end < 0) body else body.substring(0, end)).lowercase(Locale.ROOT)
        return name.takeIf { it.isNotEmpty() }
    }

    override fun singleplayerCustomUsages(): Map<String, String> {
        val mc = Minecraft.getInstance() ?: return emptyMap()
        if (!isSingleplayer()) return emptyMap()
        val server = mc.server ?: return emptyMap()
        val player = mc.player ?: return emptyMap()
        val serverPlayer = server.playerManager?.get(player.name)
        val sender = serverPlayer ?: server
        val handler = server.commandHandler ?: return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (cmd in handler.getAvailableCommands(sender)) {
            val name = cmd.name.lowercase(Locale.ROOT)
            val usage = cmd.getUsage(sender)
            if (!usage.isNullOrBlank()) {
                map[name] = usage
            }
        }
        return map
    }

    override fun clientCommandDispatcher(): CommandDispatcher<*>? {
        val field = clientDispatcherField ?: return null
        return try {
            field.get(null) as? CommandDispatcher<*>
        } catch (_: Throwable) {
            null
        }
    }

    val DEFAULT_1_8_9_GAMERULES: List<String> = listOf(
        "commandBlockOutput",
        "doDaylightCycle",
        "doEntityDrops",
        "doFireTick",
        "doMobLoot",
        "doMobSpawning",
        "doTileDrops",
        "keepInventory",
        "logAdminCommands",
        "mobGriefing",
        "naturalRegeneration",
        "randomTickSpeed",
        "reducedDebugInfo",
        "sendCommandFeedback",
        "showDeathMessages",
    )
}
