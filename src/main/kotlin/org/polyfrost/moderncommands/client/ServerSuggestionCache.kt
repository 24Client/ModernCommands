package org.polyfrost.moderncommands.client

import net.minecraft.client.Minecraft
import net.minecraft.network.packet.c2s.play.CommandSuggestionsC2SPacket
import net.minecraft.util.math.BlockPos
import net.minecraft.world.HitResult
import java.util.Locale

/**
 * Manages respectful, debounced 1.8.9 server tab-completion packet communication
 * and per-connection discovered command caching.
 */
object ServerSuggestionCache {
    private const val DEBOUNCE_MS: Long = 100L
    private const val RESPONSE_TIMEOUT_MS: Long = 2000L

    private val _discoveredCommands: MutableSet<String> = LinkedHashSet()

    @Volatile
    var hasServerCommandList: Boolean = false
        private set

    @Volatile
    private var rootProbeSent: Boolean = false

    @Volatile
    private var rootProbeInFlight: Boolean = false

    val discoveredCommands: Set<String>
        get() = _discoveredCommands

    private var pendingRequestText: String? = null
    private var pendingRequestDueAtMs: Long = 0L

    private var lastSentText: String? = null
    private var lastSentAtMs: Long = 0L

    private var lastResponseText: String? = null
    private var lastResponseValues: List<String> = emptyList()

    @JvmStatic
    fun resetConnectionState() {
        _discoveredCommands.clear()
        hasServerCommandList = false
        rootProbeSent = false
        rootProbeInFlight = false
        pendingRequestText = null
        pendingRequestDueAtMs = 0L
        lastSentText = null
        lastSentAtMs = 0L
        lastResponseText = null
        lastResponseValues = emptyList()
    }

    /**
     * Called when switching backend servers/lobbies on a proxy (e.g., Hypixel Lobby -> BedWars -> SkyBlock)
     * so the new backend's commands are probed cleanly while retaining already-discovered commands.
     */
    @JvmStatic
    fun onServerSwitch() {
        rootProbeSent = false
        rootProbeInFlight = false
        pendingRequestText = null
        lastResponseText = null
        lastResponseValues = emptyList()
    }

    /** Records a command name that the user actually executed so it stays autocompleteable. */
    @JvmStatic
    fun recordSentCommand(message: String?) {
        val name = MinecraftCommandEnvironment.extractCommandName(message) ?: return
        _discoveredCommands.add(name)
    }

    /**
     * Sends a single one-time "/" probe per multiplayer connection when the user starts typing a command,
     * discovering the server's command list just like vanilla's initial Tab on "/".
     */
    @JvmStatic
    fun maybeProbeRootCommands() {
        val mc = Minecraft.getInstance() ?: return
        if (mc.isIntegratedServerRunning) return
        if (rootProbeSent) return
        val handler = mc.getNetworkHandler() ?: return
        rootProbeSent = true
        rootProbeInFlight = true
        handler.sendPacket(CommandSuggestionsC2SPacket("/", null))
    }

    /** Schedules a debounced server tab-complete query for [textBeforeCursor]. */
    @JvmStatic
    fun scheduleRequest(textBeforeCursor: String, immediate: Boolean) {
        if (textBeforeCursor.isEmpty()) {
            pendingRequestText = null
            return
        }
        val mc = Minecraft.getInstance() ?: return
        if (mc.isIntegratedServerRunning) return
        if (textBeforeCursor == lastResponseText && !immediate) return

        val now = System.currentTimeMillis()
        if (immediate) {
            pendingRequestText = null
            sendPacketNow(mc, textBeforeCursor, now)
        } else {
            pendingRequestText = textBeforeCursor
            pendingRequestDueAtMs = now + DEBOUNCE_MS
        }
    }

    @JvmStatic
    fun tick() {
        val text = pendingRequestText ?: return
        val now = System.currentTimeMillis()
        if (now < pendingRequestDueAtMs) return
        // Avoid overlapping requests while a very recent packet is still in flight.
        if (lastSentText != null && now - lastSentAtMs < RESPONSE_TIMEOUT_MS && text == lastSentText) {
            pendingRequestText = null
            return
        }
        val mc = Minecraft.getInstance() ?: return
        if (mc.isIntegratedServerRunning) {
            pendingRequestText = null
            return
        }
        pendingRequestText = null
        sendPacketNow(mc, text, now)
    }

    private fun sendPacketNow(mc: Minecraft, textBeforeCursor: String, now: Long) {
        val handler = mc.getNetworkHandler() ?: return
        var blockPos: BlockPos? = null
        val hit = mc.crosshairTarget
        if (hit != null && hit.type == HitResult.Type.BLOCK) {
            blockPos = hit.pos
        }
        lastSentText = textBeforeCursor
        lastSentAtMs = now
        handler.sendPacket(CommandSuggestionsC2SPacket(textBeforeCursor, blockPos))
    }

    /**
     * Handles an incoming [net.minecraft.network.packet.s2c.play.CommandSuggestionsS2CPacket] payload.
     * Returns true if this packet was the one-time "/" root probe (or updates discovered commands).
     */
    @JvmStatic
    fun recordServerResponse(rawSuggestions: Array<String>): Pair<String?, List<String>> {
        val cleaned = rawSuggestions.mapNotNull { it.takeIf { s -> s.isNotEmpty() } }
        val requestText = lastSentText
        if (rootProbeInFlight && (requestText == null || requestText == "/")) {
            rootProbeInFlight = false
            for (entry in cleaned) {
                val cmd = entry.removePrefix("/").trim()
                if (cmd.isNotEmpty() && !cmd.contains(' ')) {
                    _discoveredCommands.add(cmd.lowercase(Locale.ROOT))
                }
            }
            if (_discoveredCommands.isNotEmpty()) {
                hasServerCommandList = true
            }
            if (requestText == null) {
                return "/" to cleaned
            }
        }
        // Also learn any root commands returned when typing `/foo` (no space).
        if (requestText != null && requestText.startsWith("/") && !requestText.contains(' ')) {
            for (entry in cleaned) {
                val cmd = entry.removePrefix("/").trim()
                if (cmd.isNotEmpty() && !cmd.contains(' ')) {
                    _discoveredCommands.add(cmd.lowercase(Locale.ROOT))
                }
            }
        }
        lastResponseText = requestText
        lastResponseValues = cleaned
        return requestText to cleaned
    }

    @JvmStatic
    fun cachedSuggestionsFor(textBeforeCursor: String): List<String>? {
        val cachedFor = lastResponseText ?: return null
        if (cachedFor == textBeforeCursor) {
            return lastResponseValues
        }
        // Reuse cached server suggestions when typing further into the same word token
        // (e.g. cached "/play bed" still applies while typing "/play bedw" until fresh response arrives).
        val cachedWordStart = SuggestionMatching.getLastWordIndex(cachedFor)
        val currentWordStart = SuggestionMatching.getLastWordIndex(textBeforeCursor)
        if (cachedWordStart == currentWordStart &&
            textBeforeCursor.startsWith(cachedFor, ignoreCase = true)
        ) {
            return lastResponseValues
        }
        return null
    }
}
