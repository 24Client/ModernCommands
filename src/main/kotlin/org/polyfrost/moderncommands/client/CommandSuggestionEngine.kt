package org.polyfrost.moderncommands.client

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.Message
import com.mojang.brigadier.ParseResults
import com.mojang.brigadier.StringReader
import com.mojang.brigadier.context.StringRange
import com.mojang.brigadier.exceptions.CommandSyntaxException
import com.mojang.brigadier.suggestion.Suggestion
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.tree.LiteralCommandNode
import org.polyfrost.moderncommands.hook.TextSpanFormatter.TextSpan
import java.util.Locale

data class UsageLine(val text: String, val color: Int)

data class CommandAnalysis(
    val isCommand: Boolean,
    val isGenericUnknownMultiplayerCommand: Boolean,
    val primaryParse: ParseResults<*>?,
    val usageLines: List<UsageLine>,
    val usageStartCharIndex: Int,
    val suggestions: List<Suggestion>,
    val suggestionRangeStart: Int,
    val shouldQueryServer: Boolean,
)

/**
 * Pure-logic command parser, syntax highlighter, usage extractor, and multi-source suggestion merger.
 * Combines:
 *  1. 1.8.9 Vanilla Brigadier schemas (full syntax coloring, usage hints, argument completions)
 *  2. OneConfig Client Brigadier commands (client-side mod commands)
 *  3. 1.8.9 Server tab-complete packet responses (multiplayer plugin commands)
 *  4. Online player name completions (in regular chat messages AND mid-command arguments)
 */
class CommandSuggestionEngine(
    private val env: CommandEnvironment,
) {
    private var cachedDispatcher: CommandDispatcher<CommandEnvironment>? = null
    private var cachedCommandSignature: Int = Int.MIN_VALUE

    private fun getDispatcher(): CommandDispatcher<CommandEnvironment> {
        val signature = computeEnvSignature()
        val existing = cachedDispatcher
        if (existing != null && signature == cachedCommandSignature) {
            return existing
        }
        val rebuilt = VanillaCommandSchemas.buildDispatcher(env)
        cachedDispatcher = rebuilt
        cachedCommandSignature = signature
        return rebuilt
    }

    private fun computeEnvSignature(): Int {
        var hash = if (env.isSingleplayer()) 1 else 0
        hash = 31 * hash + if (env.isHypixel()) 1 else 0
        hash = 31 * hash + if (env.serverProvidedCommandList()) 1 else 0
        hash = 31 * hash + env.availableServerCommandNames().hashCode()
        return hash
    }

    fun invalidateCache() {
        cachedDispatcher = null
        cachedCommandSignature = Int.MIN_VALUE
    }

    fun formatVisibleText(
        analysis: CommandAnalysis?,
        fullText: String,
        visibleText: String,
        firstCharIndex: Int,
    ): List<TextSpan>? {
        if (analysis == null || !analysis.isCommand) return null
        if (analysis.isGenericUnknownMultiplayerCommand) {
            return CommandSyntaxHighlighter.formatGenericCommand(fullText, visibleText, firstCharIndex)
        }
        val parse = analysis.primaryParse ?: return null
        return CommandSyntaxHighlighter.formatParseResults(parse, visibleText, firstCharIndex)
    }

    @Suppress("UNCHECKED_CAST")
    fun analyze(
        fullText: String,
        cursorPosition: Int,
        commandsOnly: Boolean,
        serverSuggestions: List<String> = emptyList(),
        completePlayersInCommands: Boolean = true,
        explicitTab: Boolean = false,
    ): CommandAnalysis {
        val cursor = cursorPosition.coerceIn(0, fullText.length)
        val hasSlash = fullText.startsWith("/")
        val isCommand = commandsOnly || hasSlash
        val textBeforeCursor = fullText.substring(0, cursor)

        if (!isCommand) {
            // Regular chat message: suggest online players for the current word (opened on Tab).
            if (fullText.isBlank()) {
                return CommandAnalysis(
                    isCommand = false,
                    isGenericUnknownMultiplayerCommand = false,
                    primaryParse = null,
                    usageLines = emptyList(),
                    usageStartCharIndex = 0,
                    suggestions = emptyList(),
                    suggestionRangeStart = 0,
                    shouldQueryServer = false,
                )
            }
            val lastWord = SuggestionMatching.getLastWordIndex(textBeforeCursor)
            val remaining = textBeforeCursor.substring(lastWord).lowercase(Locale.ROOT)
            val range = StringRange.between(lastWord, cursor)
            val matches = ArrayList<Suggestion>()
            for (player in env.onlinePlayers()) {
                if (SuggestionMatching.matchesSubStr(remaining, player.lowercase(Locale.ROOT))) {
                    matches.add(Suggestion(range, player))
                }
            }
            val sorted = SuggestionMatching.sortSuggestions(textBeforeCursor, Suggestions.create(fullText, matches))
            return CommandAnalysis(
                isCommand = false,
                isGenericUnknownMultiplayerCommand = false,
                primaryParse = null,
                usageLines = emptyList(),
                usageStartCharIndex = 0,
                suggestions = sorted,
                suggestionRangeStart = lastWord,
                shouldQueryServer = false,
            )
        }

        val commandStart = if (hasSlash) 1 else 0
        val afterSlashBeforeCursor = textBeforeCursor.substring(minOf(commandStart, textBeforeCursor.length))
        val firstSpaceInBefore = afterSlashBeforeCursor.indexOf(' ')
        val isCompletingRoot = firstSpaceInBefore < 0
        val tokenStart = if (isCompletingRoot) {
            commandStart
        } else {
            SuggestionMatching.getLastWordIndex(textBeforeCursor)
        }
        val currentToken = textBeforeCursor.substring(minOf(tokenStart, textBeforeCursor.length))
        val currentTokenLower = currentToken.lowercase(Locale.ROOT)
        val tokenRange = StringRange.between(tokenStart, cursor)

        // 1. Parse against OneConfig client Brigadier dispatcher (if available).
        val clientDispatcher = env.clientCommandDispatcher() as? CommandDispatcher<Any?>
        var clientParse: ParseResults<Any?>? = null
        var matchedClientCommand = false
        if (clientDispatcher != null) {
            try {
                val reader = StringReader(fullText)
                if (hasSlash) reader.skip()
                val parsed = clientDispatcher.parse(reader, null)
                clientParse = parsed
                matchedClientCommand = parsed.context.nodes.isNotEmpty()
            } catch (_: Throwable) {
                clientParse = null
            }
        }

        // 2. Parse against our 1.8.9 Vanilla + Server Brigadier dispatcher.
        val vanillaDispatcher = getDispatcher()
        val vanillaReader = StringReader(fullText)
        if (hasSlash) vanillaReader.skip()
        val vanillaParse = vanillaDispatcher.parse(vanillaReader, env)
        val matchedVanillaCommand = vanillaParse.context.nodes.isNotEmpty()

        // Determine primary parse for syntax highlighting & usage hints.
        // Only Singleplayer has an authoritative, exhaustive command list; multiplayer servers
        // (especially BungeeCord/Velocity proxies like Hypixel) frequently omit proxy/alias commands
        // from TabComplete("/"), so unknown commands in multiplayer must not be falsely flagged red.
        val strictCommandList = env.isSingleplayer()
        val useClientPrimary = matchedClientCommand && !matchedVanillaCommand
        val isGenericUnknown = !matchedVanillaCommand && !matchedClientCommand && !strictCommandList && fullText.length > commandStart
        val primaryParse: ParseResults<*>? = when {
            useClientPrimary -> clientParse
            isGenericUnknown -> null
            else -> vanillaParse
        }

        // 3. Gather merged suggestions from all applicable sources.
        val mergedByLower = LinkedHashMap<String, Suggestion>()
        fun addSuggestion(text: String, tooltip: Message? = null) {
            if (text.isEmpty()) return
            val key = text.lowercase(Locale.ROOT)
            val existing = mergedByLower[key]
            if (existing == null || (existing.tooltip == null && tooltip != null)) {
                mergedByLower[key] = if (tooltip != null) {
                    Suggestion(tokenRange, text, tooltip)
                } else {
                    Suggestion(tokenRange, text)
                }
            }
        }

        // 3a. Vanilla / Server Brigadier suggestions.
        if (!useClientPrimary && !isGenericUnknown) {
            try {
                val brigSuggestions = vanillaDispatcher.getCompletionSuggestions(vanillaParse, cursor).join()
                for (s in brigSuggestions.list) {
                    // Normalize range to tokenRange so merged suggestions share a consistent range.
                    addSuggestion(s.text, s.tooltip)
                }
            } catch (_: Throwable) {
                // Ignore transient Brigadier completion failures.
            }
        } else if (isCompletingRoot) {
            // Even when typing an unknown root command prefix on a hidden-list server, suggest known vanilla commands.
            try {
                val brigSuggestions = vanillaDispatcher.getCompletionSuggestions(vanillaParse, cursor).join()
                for (s in brigSuggestions.list) {
                    addSuggestion(s.text, s.tooltip)
                }
            } catch (_: Throwable) {
                // Ignore.
            }
        }

        // 3b. OneConfig Client Brigadier suggestions (for root command names or matched client commands).
        if (clientDispatcher != null && clientParse != null && (isCompletingRoot || matchedClientCommand)) {
            try {
                val clientSuggestions = clientDispatcher.getCompletionSuggestions(clientParse, cursor).join()
                for (s in clientSuggestions.list) {
                    addSuggestion(s.text, s.tooltip)
                }
            } catch (_: Throwable) {
                // Ignore.
            }
        }

        // 3c. Server-discovered root commands when completing root.
        if (isCompletingRoot) {
            for (cmd in env.availableServerCommandNames()) {
                if (SuggestionMatching.matchesSubStr(currentTokenLower, cmd.lowercase(Locale.ROOT))) {
                    addSuggestion(cmd)
                }
            }
        }

        // 3d. Live server CommandSuggestionsS2CPacket responses.
        for (raw in serverSuggestions) {
            val normalized = if (isCompletingRoot && hasSlash) raw.removePrefix("/") else raw
            if (normalized.isEmpty()) continue
            if (currentTokenLower.isEmpty() || SuggestionMatching.matchesResource(currentTokenLower, normalized)) {
                addSuggestion(normalized)
            }
        }

        // 3e. Online player name completion inside commands!
        // Fixes the 1.8.9 issue where pressing Tab mid-command fails to autocomplete player names on servers
        // (e.g., `/p invite Jo`, `/msg Jo`, `/duel Jo`, `/f add Jo`).
        if (completePlayersInCommands && !isCompletingRoot) {
            val isGenericOrCustom = isGenericUnknown || (matchedVanillaCommand && isGenericServerCommandNode(vanillaParse))
            val shouldSuggestPlayers = when {
                // Unknown or generic multiplayer server command:
                // - If user typed at least 1 character of the argument, always merge matching online players immediately.
                // - If the current token is empty (trailing space) and the user pressed Tab with no other suggestions, show all players.
                isGenericOrCustom -> currentTokenLower.isNotEmpty() || (explicitTab && mergedByLower.isEmpty())
                // Known command that produced zero suggestions for this argument token (e.g. plugin override of vanilla cmd):
                // If user typed a partial player name or pressed Tab, offer matching online players.
                mergedByLower.isEmpty() && (currentTokenLower.isNotEmpty() || explicitTab) && !matchedClientCommand ->
                    !isStrictlyNonPlayerArgument(vanillaParse, cursor)
                else -> false
            }
            if (shouldSuggestPlayers) {
                for (player in env.onlinePlayers()) {
                    if (SuggestionMatching.matchesSubStr(currentTokenLower, player.lowercase(Locale.ROOT))) {
                        addSuggestion(player)
                    }
                }
            }
        }

        val rawSuggestionsObj = Suggestions.create(fullText, mergedByLower.values.toList())
        val sortedSuggestions = SuggestionMatching.sortSuggestions(textBeforeCursor, rawSuggestionsObj)

        // 4. Compute usage hints & syntax error messages (exact Mojang updateUsageInfo logic).
        val usageLines = ArrayList<UsageLine>()
        var usageStart = tokenStart
        if (primaryParse != null && !isGenericUnknown) {
            val activeDispatcher: CommandDispatcher<Any?> =
                if (useClientPrimary && clientDispatcher != null) clientDispatcher else vanillaDispatcher as CommandDispatcher<Any?>
            val activeSource: Any? = if (useClientPrimary) null else env
            val parsedAny = primaryParse as ParseResults<Any?>

            if (cursor == fullText.length && sortedSuggestions.isEmpty() && parsedAny.exceptions.isNotEmpty()) {
                var literalIncorrectCount = 0
                for (ex in parsedAny.exceptions.values) {
                    if (ex.type == CommandSyntaxException.BUILT_IN_EXCEPTIONS.literalIncorrect()) {
                        literalIncorrectCount++
                    } else {
                        usageLines.add(UsageLine(formatExceptionMessage(ex), CommandSyntaxHighlighter.COLOR_ERROR))
                    }
                }
                if (literalIncorrectCount > 0) {
                    val unknownArgEx = CommandSyntaxException.BUILT_IN_EXCEPTIONS
                        .dispatcherUnknownArgument()
                        .createWithContext(parsedAny.reader)
                    usageLines.add(UsageLine(formatExceptionMessage(unknownArgEx), CommandSyntaxHighlighter.COLOR_ERROR))
                }
            }

            val suggestionContext = parsedAny.context.findSuggestionContext(cursor)
            usageStart = suggestionContext.startPos

            if (usageLines.isEmpty()) {
                val smartUsage = activeDispatcher.getSmartUsage(suggestionContext.parent, activeSource)
                for ((node, usageText) in smartUsage) {
                    if (node !is LiteralCommandNode<*>) {
                        usageLines.add(UsageLine(usageText, CommandSyntaxHighlighter.COLOR_USAGE))
                    }
                }
            }
        }

        val shouldQueryServer = !env.isSingleplayer() && !useClientPrimary && fullText.length > commandStart
        return CommandAnalysis(
            isCommand = true,
            isGenericUnknownMultiplayerCommand = isGenericUnknown,
            primaryParse = primaryParse,
            usageLines = usageLines,
            usageStartCharIndex = usageStart,
            suggestions = sortedSuggestions,
            suggestionRangeStart = tokenStart,
            shouldQueryServer = shouldQueryServer,
        )
    }

    private fun isGenericServerCommandNode(parse: ParseResults<CommandEnvironment>): Boolean {
        val rootNode = parse.context.nodes.firstOrNull()?.node ?: return false
        val children = rootNode.children
        return children.size == 1 && children.first().name == "args"
    }

    private fun isStrictlyNonPlayerArgument(parse: ParseResults<CommandEnvironment>, cursor: Int): Boolean {
        val ctx = parse.context.findSuggestionContext(cursor)
        val children = ctx.parent.children
        if (children.isEmpty()) return false
        // If every possible child is a literal keyword (e.g. `/weather <clear|rain|thunder>`), don't suggest players.
        return children.all { it is LiteralCommandNode<*> }
    }

    private fun formatExceptionMessage(ex: CommandSyntaxException): String {
        val msg = ex.rawMessage?.string ?: ex.message ?: "Syntax error"
        val context = ex.context ?: return msg
        return "$msg at position ${ex.cursor}: $context"
    }
}
