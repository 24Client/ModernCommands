package org.polyfrost.moderncommands.client

import com.mojang.brigadier.Command
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.LiteralMessage
import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.ArgumentType
import com.mojang.brigadier.arguments.BoolArgumentType
import com.mojang.brigadier.arguments.DoubleArgumentType
import com.mojang.brigadier.arguments.FloatArgumentType
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.RequiredArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import java.util.Locale
import java.util.concurrent.CompletableFuture

/**
 * Complete Mojang Brigadier command schema for Minecraft 1.8.9 vanilla commands.
 * Provides exact modern syntax highlighting, smart usage hints, error checking, and tab completions
 * for every 1.8.9 command (both in Singleplayer and Multiplayer).
 */
object VanillaCommandSchemas {
    private val NO_OP = Command<CommandEnvironment> { 1 }

    private val SELECTOR_SUGGESTIONS: List<Pair<String, LiteralMessage>> = listOf(
        "@p" to LiteralMessage("Nearest player"),
        "@r" to LiteralMessage("Random player"),
        "@a" to LiteralMessage("All players"),
        "@e" to LiteralMessage("All entities"),
    )

    private val ERR_INVALID_SELECTOR = DynamicCommandExceptionType { LiteralMessage("Unknown selector type '@$it'") }
    private val ERR_UNCLOSED_SELECTOR = SimpleCommandExceptionType(LiteralMessage("Expected ']' to close selector arguments"))
    private val ERR_INVALID_COORD = SimpleCommandExceptionType(LiteralMessage("Expected coordinate or '~'"))
    private val ERR_INVALID_NBT = SimpleCommandExceptionType(LiteralMessage("Expected NBT compound '{...}'"))
    private val ERR_UNCLOSED_NBT = SimpleCommandExceptionType(LiteralMessage("Unclosed NBT compound '}'"))
    private val ERR_INVALID_CHOICE = DynamicCommandExceptionType { LiteralMessage("Invalid value '$it'") }
    private val ERR_INVALID_ID = SimpleCommandExceptionType(LiteralMessage("Expected resource identifier"))

    enum class CoordAxis { X, Y, Z }

    /** Target selector (`@p`, `@a`, `@r`, `@e`, optional `[...]`) or player name. */
    class TargetArgumentType(private val playersOnly: Boolean = false) : ArgumentType<String> {
        override fun parse(reader: StringReader): String {
            val start = reader.cursor
            if (!reader.canRead()) {
                throw SimpleCommandExceptionType(LiteralMessage("Expected player or target selector")).createWithContext(reader)
            }
            if (reader.peek() == '@') {
                reader.skip()
                if (!reader.canRead()) {
                    throw SimpleCommandExceptionType(LiteralMessage("Incomplete target selector")).createWithContext(reader)
                }
                val type = reader.read()
                if (type != 'p' && type != 'a' && type != 'r' && (playersOnly || type != 'e')) {
                    reader.cursor = start
                    throw ERR_INVALID_SELECTOR.createWithContext(reader, type.toString())
                }
                if (reader.canRead() && reader.peek() == '[') {
                    reader.skip()
                    var depth = 1
                    while (reader.canRead() && depth > 0) {
                        val c = reader.read()
                        if (c == '[') depth++
                        else if (c == ']') depth--
                    }
                    if (depth > 0) {
                        throw ERR_UNCLOSED_SELECTOR.createWithContext(reader)
                    }
                }
                return reader.string.substring(start, reader.cursor)
            }
            while (reader.canRead() && !Character.isWhitespace(reader.peek())) {
                reader.skip()
            }
            val token = reader.string.substring(start, reader.cursor)
            if (token.isEmpty()) {
                throw SimpleCommandExceptionType(LiteralMessage("Expected player name")).createWithContext(reader)
            }
            return token
        }

        override fun <S : Any?> listSuggestions(
            context: CommandContext<S>,
            builder: SuggestionsBuilder,
        ): CompletableFuture<Suggestions> {
            val env = context.source as? CommandEnvironment ?: return Suggestions.empty()
            val remaining = builder.remainingLowerCase
            val selectors = if (playersOnly) SELECTOR_SUGGESTIONS.filter { it.first != "@e" } else SELECTOR_SUGGESTIONS
            if (remaining.isEmpty() || remaining.startsWith("@")) {
                SuggestionMatching.suggestStringsWithTooltips(selectors, builder)
            }
            SuggestionMatching.suggestStrings(env.onlinePlayers(), builder)
            return builder.buildFuture()
        }
    }

    /** Online player name argument (no `@e` selector). */
    class PlayerArgumentType : ArgumentType<String> {
        override fun parse(reader: StringReader): String {
            val start = reader.cursor
            while (reader.canRead() && !Character.isWhitespace(reader.peek())) {
                reader.skip()
            }
            val token = reader.string.substring(start, reader.cursor)
            if (token.isEmpty()) {
                throw SimpleCommandExceptionType(LiteralMessage("Expected player name")).createWithContext(reader)
            }
            return token
        }

        override fun <S : Any?> listSuggestions(
            context: CommandContext<S>,
            builder: SuggestionsBuilder,
        ): CompletableFuture<Suggestions> {
            val env = context.source as? CommandEnvironment ?: return Suggestions.empty()
            SuggestionMatching.suggestStrings(env.onlinePlayers(), builder)
            return builder.buildFuture()
        }
    }

    /** Coordinate argument supporting numbers (`12`, `-4.5`) and relative `~` / `~10` / `~-3.5`. */
    class CoordArgumentType(private val axis: CoordAxis, private val integerOnly: Boolean = false) : ArgumentType<String> {
        override fun parse(reader: StringReader): String {
            val start = reader.cursor
            if (!reader.canRead()) {
                throw ERR_INVALID_COORD.createWithContext(reader)
            }
            val relative = reader.peek() == '~'
            if (relative) {
                reader.skip()
                if (!reader.canRead() || Character.isWhitespace(reader.peek())) {
                    return "~"
                }
            }
            try {
                if (integerOnly) {
                    reader.readInt()
                } else {
                    reader.readDouble()
                }
            } catch (_: Exception) {
                reader.cursor = start
                throw ERR_INVALID_COORD.createWithContext(reader)
            }
            return reader.string.substring(start, reader.cursor)
        }

        override fun <S : Any?> listSuggestions(
            context: CommandContext<S>,
            builder: SuggestionsBuilder,
        ): CompletableFuture<Suggestions> {
            val env = context.source as? CommandEnvironment ?: return Suggestions.empty()
            val candidates = ArrayList<String>(2)
            val looked = env.lookedAtBlock()
            if (looked != null) {
                val value = when (axis) {
                    CoordAxis.X -> looked.x
                    CoordAxis.Y -> looked.y
                    CoordAxis.Z -> looked.z
                }
                candidates.add(value.toString())
            }
            candidates.add("~")
            SuggestionMatching.suggestStrings(candidates, builder)
            return builder.buildFuture()
        }
    }

    /** Resource identifier argument (blocks, items, effects, enchantments). */
    class ResourceArgumentType(
        private val provider: (CommandEnvironment) -> List<String>,
    ) : ArgumentType<String> {
        override fun parse(reader: StringReader): String {
            val start = reader.cursor
            while (reader.canRead() && isResourceChar(reader.peek())) {
                reader.skip()
            }
            val token = reader.string.substring(start, reader.cursor)
            if (token.isEmpty()) {
                throw ERR_INVALID_ID.createWithContext(reader)
            }
            return token
        }

        override fun <S : Any?> listSuggestions(
            context: CommandContext<S>,
            builder: SuggestionsBuilder,
        ): CompletableFuture<Suggestions> {
            val env = context.source as? CommandEnvironment ?: return Suggestions.empty()
            SuggestionMatching.suggestResources(provider(env), builder)
            return builder.buildFuture()
        }

        private fun isResourceChar(c: Char): Boolean =
            c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' || c == '-' || c == '.' || c == ':' || c == '/'
    }

    /** Fixed choice list argument (e.g., gamemode, difficulty, weather, handling mode). */
    class ChoiceArgumentType(
        private val validValues: List<String>,
        private val suggestValues: List<String> = validValues,
    ) : ArgumentType<String> {
        private val validLower: Set<String> = validValues.map { it.lowercase(Locale.ROOT) }.toSet()

        override fun parse(reader: StringReader): String {
            val start = reader.cursor
            while (reader.canRead() && !Character.isWhitespace(reader.peek())) {
                reader.skip()
            }
            val token = reader.string.substring(start, reader.cursor)
            if (token.isEmpty() || token.lowercase(Locale.ROOT) !in validLower) {
                reader.cursor = start
                throw ERR_INVALID_CHOICE.createWithContext(reader, token)
            }
            return token
        }

        override fun <S : Any?> listSuggestions(
            context: CommandContext<S>,
            builder: SuggestionsBuilder,
        ): CompletableFuture<Suggestions> {
            SuggestionMatching.suggestStrings(suggestValues, builder)
            return builder.buildFuture()
        }
    }

    /** Dynamic list word argument (entities, particles, gamerules). */
    class DynamicWordArgumentType(
        private val provider: (CommandEnvironment) -> List<String>,
    ) : ArgumentType<String> {
        override fun parse(reader: StringReader): String {
            val start = reader.cursor
            while (reader.canRead() && !Character.isWhitespace(reader.peek())) {
                reader.skip()
            }
            val token = reader.string.substring(start, reader.cursor)
            if (token.isEmpty()) {
                throw SimpleCommandExceptionType(LiteralMessage("Expected argument")).createWithContext(reader)
            }
            return token
        }

        override fun <S : Any?> listSuggestions(
            context: CommandContext<S>,
            builder: SuggestionsBuilder,
        ): CompletableFuture<Suggestions> {
            val env = context.source as? CommandEnvironment ?: return Suggestions.empty()
            SuggestionMatching.suggestStrings(provider(env), builder)
            return builder.buildFuture()
        }
    }

    /** Greedy NBT compound `{...}` argument. */
    class NbtCompoundArgumentType : ArgumentType<String> {
        override fun parse(reader: StringReader): String {
            val start = reader.cursor
            if (!reader.canRead() || reader.peek() != '{') {
                throw ERR_INVALID_NBT.createWithContext(reader)
            }
            var depth = 0
            var inQuote = false
            var quoteChar = '"'
            var escaped = false
            while (reader.canRead()) {
                val c = reader.read()
                if (inQuote) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == quoteChar) {
                        inQuote = false
                    }
                } else {
                    if (c == '"' || c == '\'') {
                        inQuote = true
                        quoteChar = c
                    } else if (c == '{') {
                        depth++
                    } else if (c == '}') {
                        depth--
                        if (depth == 0) {
                            return reader.string.substring(start, reader.cursor)
                        }
                    }
                }
            }
            throw ERR_UNCLOSED_NBT.createWithContext(reader)
        }
    }

    /** Experience amount (`10`, `10L`, `-5L`). */
    class ExperienceArgumentType : ArgumentType<String> {
        override fun parse(reader: StringReader): String {
            val start = reader.cursor
            while (reader.canRead() && !Character.isWhitespace(reader.peek())) {
                reader.skip()
            }
            val token = reader.string.substring(start, reader.cursor)
            val body = if (token.endsWith("L", ignoreCase = true)) token.dropLast(1) else token
            if (body.toIntOrNull() == null) {
                reader.cursor = start
                throw SimpleCommandExceptionType(LiteralMessage("Expected integer amount or levels (e.g. 10 or 5L)")).createWithContext(reader)
            }
            return token
        }
    }

    /** Builds the full Brigadier dispatcher filtered to the currently available commands. */
    @JvmStatic
    fun buildDispatcher(env: CommandEnvironment): CommandDispatcher<CommandEnvironment> {
        val dispatcher = CommandDispatcher<CommandEnvironment>()
        val registeredNames = HashSet<String>()

        if (!env.isSingleplayer() && env.isHypixel()) {
            HypixelCommandSchemas.registerInto(dispatcher)
            for (child in dispatcher.root.children) {
                registeredNames.add(child.name.lowercase(Locale.ROOT))
            }
        }

        val allowedNames: Set<String>? = if (env.isSingleplayer() || env.serverProvidedCommandList()) {
            env.availableServerCommandNames()
        } else {
            null
        }
        val allVanillaBuilders = createAllVanillaCommands()
        for ((name, builder) in allVanillaBuilders) {
            if (name in registeredNames) continue
            if (allowedNames == null || name in allowedNames) {
                dispatcher.register(builder)
                registeredNames.add(name)
            }
        }

        // Register extra commands discovered from server, session history, or singleplayer custom commands.
        val serverNames = env.availableServerCommandNames()
        if (serverNames.isNotEmpty()) {
            val customUsages = env.singleplayerCustomUsages()
            for (cmdName in serverNames) {
                if (cmdName in registeredNames || cmdName.isBlank()) continue
                val usage = customUsages[cmdName]
                dispatcher.register(createGenericServerCommand(cmdName, usage))
                registeredNames.add(cmdName)
            }
        }
        return dispatcher
    }

    private fun createGenericServerCommand(name: String, usage: String?): LiteralArgumentBuilder<CommandEnvironment> {
        val root = lit(name).executes(NO_OP)
        if (!usage.isNullOrBlank()) {
            // Parse lightweight singleplayer custom command usage like `/foo <arg1> [arg2]`
            val tokens = usage.trim().split(Regex("\\s+")).drop(1)
            if (tokens.isNotEmpty()) {
                var tail = arg(tokens.last().trim('<', '>', '[', ']').ifEmpty { "args" }, StringArgumentType.greedyString()).executes(NO_OP)
                for (i in tokens.size - 2 downTo 0) {
                    val label = tokens[i].trim('<', '>', '[', ']').ifEmpty { "arg" }
                    tail = arg(label, StringArgumentType.word()).executes(NO_OP).then(tail)
                }
                root.then(tail)
                return root
            }
        }
        // Allow arbitrary arguments for unknown multiplayer commands without false errors.
        root.then(arg("args", StringArgumentType.greedyString()).executes(NO_OP))
        return root
    }

    private fun lit(name: String): LiteralArgumentBuilder<CommandEnvironment> = LiteralArgumentBuilder.literal(name)

    private fun <T> arg(name: String, type: ArgumentType<T>): RequiredArgumentBuilder<CommandEnvironment, T> =
        RequiredArgumentBuilder.argument(name, type)

    private fun coords(
        prefix: String = "",
        integerOnly: Boolean = false,
        thenNode: RequiredArgumentBuilder<CommandEnvironment, *>.() -> Unit = { executes(NO_OP) },
    ): RequiredArgumentBuilder<CommandEnvironment, String> {
        val xName = if (prefix.isEmpty()) "x" else "${prefix}x"
        val yName = if (prefix.isEmpty()) "y" else "${prefix}y"
        val zName = if (prefix.isEmpty()) "z" else "${prefix}z"
        return arg(xName, CoordArgumentType(CoordAxis.X, integerOnly)).then(
            arg(yName, CoordArgumentType(CoordAxis.Y, integerOnly)).then(
                arg(zName, CoordArgumentType(CoordAxis.Z, integerOnly)).apply(thenNode),
            ),
        )
    }

    private fun createAllVanillaCommands(): List<Pair<String, LiteralArgumentBuilder<CommandEnvironment>>> {
        val list = ArrayList<Pair<String, LiteralArgumentBuilder<CommandEnvironment>>>()
        fun add(builder: LiteralArgumentBuilder<CommandEnvironment>) {
            list.add(builder.literal to builder)
        }

        val gamemodeChoices = ChoiceArgumentType(
            validValues = listOf("survival", "creative", "adventure", "spectator", "0", "1", "2", "3", "s", "c", "a", "sp"),
            suggestValues = listOf("survival", "creative", "adventure", "spectator"),
        )
        val difficultyChoices = ChoiceArgumentType(
            validValues = listOf("peaceful", "easy", "normal", "hard", "0", "1", "2", "3", "p", "e", "n", "h"),
            suggestValues = listOf("peaceful", "easy", "normal", "hard"),
        )
        val blockArg = ResourceArgumentType { it.blockIds() }
        val itemArg = ResourceArgumentType { it.itemIds() }
        val effectArg = ResourceArgumentType { it.effectIds() }
        val enchantArg = ResourceArgumentType { it.enchantmentIds() }
        val entityArg = DynamicWordArgumentType { it.entityIds() }
        val particleArg = DynamicWordArgumentType { it.particleIds() }
        val gameRuleArg = DynamicWordArgumentType { it.gameRuleNames() }
        val targetArg = TargetArgumentType(playersOnly = false)
        val playerTargetArg = TargetArgumentType(playersOnly = true)
        val playerArg = PlayerArgumentType()

        // /gamemode <mode> [player]
        add(
            lit("gamemode").then(
                arg("mode", gamemodeChoices).executes(NO_OP).then(
                    arg("player", playerTargetArg).executes(NO_OP),
                ),
            ),
        )

        // /defaultgamemode <mode>
        add(lit("defaultgamemode").then(arg("mode", gamemodeChoices).executes(NO_OP)))

        // /difficulty <difficulty>
        add(lit("difficulty").then(arg("difficulty", difficultyChoices).executes(NO_OP)))

        // /time <set|add|query> ...
        add(
            lit("time")
                .then(
                    lit("set")
                        .then(lit("day").executes(NO_OP))
                        .then(lit("night").executes(NO_OP))
                        .then(arg("value", IntegerArgumentType.integer(0)).executes(NO_OP)),
                )
                .then(lit("add").then(arg("value", IntegerArgumentType.integer(0)).executes(NO_OP)))
                .then(
                    lit("query")
                        .then(lit("daytime").executes(NO_OP))
                        .then(lit("gametime").executes(NO_OP)),
                ),
        )

        // /weather <clear|rain|thunder> [duration]
        add(
            lit("weather")
                .then(lit("clear").executes(NO_OP).then(arg("duration", IntegerArgumentType.integer(1, 1000000)).executes(NO_OP)))
                .then(lit("rain").executes(NO_OP).then(arg("duration", IntegerArgumentType.integer(1, 1000000)).executes(NO_OP)))
                .then(lit("thunder").executes(NO_OP).then(arg("duration", IntegerArgumentType.integer(1, 1000000)).executes(NO_OP))),
        )

        // /toggledownfall
        add(lit("toggledownfall").executes(NO_OP))

        // /tp [target] <destination> | /tp [target] <x> <y> <z> [yaw] [pitch]
        add(
            lit("tp")
                .then(
                    arg("target", targetArg).executes(NO_OP)
                        .then(arg("destination", targetArg).executes(NO_OP))
                        .then(
                            coords {
                                executes(NO_OP)
                                then(
                                    arg("yaw", CoordArgumentType(CoordAxis.X)).executes(NO_OP).then(
                                        arg("pitch", CoordArgumentType(CoordAxis.Y)).executes(NO_OP),
                                    ),
                                )
                            },
                        ),
                )
                .then(coords { executes(NO_OP) }),
        )

        // /give <player> <item> [amount] [data] [dataTag]
        add(
            lit("give").then(
                arg("player", playerTargetArg).then(
                    arg("item", itemArg).executes(NO_OP).then(
                        arg("amount", IntegerArgumentType.integer(1, 64)).executes(NO_OP).then(
                            arg("data", IntegerArgumentType.integer(0)).executes(NO_OP).then(
                                arg("dataTag", NbtCompoundArgumentType()).executes(NO_OP),
                            ),
                        ),
                    ),
                ),
            ),
        )

        // /clear [player] [item] [data] [maxCount] [dataTag]
        add(
            lit("clear").executes(NO_OP).then(
                arg("player", playerTargetArg).executes(NO_OP).then(
                    arg("item", itemArg).executes(NO_OP).then(
                        arg("data", IntegerArgumentType.integer(-1)).executes(NO_OP).then(
                            arg("maxCount", IntegerArgumentType.integer(-1)).executes(NO_OP).then(
                                arg("dataTag", NbtCompoundArgumentType()).executes(NO_OP),
                            ),
                        ),
                    ),
                ),
            ),
        )

        // /effect <player> <clear | <effect> [seconds] [amplifier] [hideParticles]>
        add(
            lit("effect").then(
                arg("player", targetArg)
                    .then(lit("clear").executes(NO_OP))
                    .then(
                        arg("effect", effectArg).executes(NO_OP).then(
                            arg("seconds", IntegerArgumentType.integer(0, 1000000)).executes(NO_OP).then(
                                arg("amplifier", IntegerArgumentType.integer(0, 255)).executes(NO_OP).then(
                                    arg("hideParticles", BoolArgumentType.bool()).executes(NO_OP),
                                ),
                            ),
                        ),
                    ),
            ),
        )

        // /enchant <player> <enchantment> [level]
        add(
            lit("enchant").then(
                arg("player", playerTargetArg).then(
                    arg("enchantment", enchantArg).executes(NO_OP).then(
                        arg("level", IntegerArgumentType.integer(1)).executes(NO_OP),
                    ),
                ),
            ),
        )

        // /xp <amount[L]> [player]
        add(
            lit("xp").then(
                arg("amount", ExperienceArgumentType()).executes(NO_OP).then(
                    arg("player", playerTargetArg).executes(NO_OP),
                ),
            ),
        )

        // /kill [target]
        add(lit("kill").executes(NO_OP).then(arg("target", targetArg).executes(NO_OP)))

        // /summon <entity> [x y z] [dataTag]
        add(
            lit("summon").then(
                arg("entity", entityArg).executes(NO_OP).then(
                    coords {
                        executes(NO_OP)
                        then(arg("dataTag", NbtCompoundArgumentType()).executes(NO_OP))
                    },
                ),
            ),
        )

        // /setblock <x> <y> <z> <block> [dataValue] [oldBlockHandling] [dataTag]
        val setblockModes = ChoiceArgumentType(listOf("replace", "destroy", "keep"))
        add(
            lit("setblock").then(
                coords(integerOnly = true) {
                    then(
                        arg("block", blockArg).executes(NO_OP).then(
                            arg("dataValue", IntegerArgumentType.integer(0, 15)).executes(NO_OP).then(
                                arg("oldBlockHandling", setblockModes).executes(NO_OP).then(
                                    arg("dataTag", NbtCompoundArgumentType()).executes(NO_OP),
                                ),
                            ),
                        ),
                    )
                },
            ),
        )

        // /fill <x1> <y1> <z1> <x2> <y2> <z2> <block> [dataValue] [oldBlockHandling] [dataTag]
        val fillModes = ChoiceArgumentType(listOf("replace", "destroy", "keep", "hollow", "outline"))
        add(
            lit("fill").then(
                coords(prefix = "from_", integerOnly = true) {
                    then(
                        coords(prefix = "to_", integerOnly = true) {
                            then(
                                arg("block", blockArg).executes(NO_OP).then(
                                    arg("dataValue", IntegerArgumentType.integer(0, 15)).executes(NO_OP).then(
                                        arg("oldBlockHandling", fillModes).executes(NO_OP).then(
                                            arg("dataTag", NbtCompoundArgumentType()).executes(NO_OP),
                                        ),
                                    ),
                                ),
                            )
                        },
                    )
                },
            ),
        )

        // /clone <x1> <y1> <z1> <x2> <y2> <z2> <x> <y> <z> [maskMode] [cloneMode] [tileName]
        val maskModes = ChoiceArgumentType(listOf("replace", "masked", "filtered"))
        val cloneModes = ChoiceArgumentType(listOf("normal", "force", "move"))
        add(
            lit("clone").then(
                coords(prefix = "from_", integerOnly = true) {
                    then(
                        coords(prefix = "to_", integerOnly = true) {
                            then(
                                coords(prefix = "dest_", integerOnly = true) {
                                    executes(NO_OP)
                                    then(
                                        arg("maskMode", maskModes).executes(NO_OP).then(
                                            arg("cloneMode", cloneModes).executes(NO_OP).then(
                                                arg("tileName", blockArg).executes(NO_OP),
                                            ),
                                        ),
                                    )
                                },
                            )
                        },
                    )
                },
            ),
        )

        // /gamerule <rule> [value]
        add(
            lit("gamerule").executes(NO_OP).then(
                arg("rule", gameRuleArg).executes(NO_OP).then(
                    arg("value", ChoiceArgumentType(listOf("true", "false"))).executes(NO_OP),
                ).then(
                    arg("number", IntegerArgumentType.integer(0)).executes(NO_OP),
                ),
            ),
        )

        // /tell, /msg, /w <player> <message>
        for (alias in listOf("tell", "msg", "w")) {
            add(
                lit(alias).then(
                    arg("player", playerTargetArg).then(
                        arg("message", StringArgumentType.greedyString()).executes(NO_OP),
                    ),
                ),
            )
        }

        // /say <message>, /me <action>
        add(lit("say").then(arg("message", StringArgumentType.greedyString()).executes(NO_OP)))
        add(lit("me").then(arg("action", StringArgumentType.greedyString()).executes(NO_OP)))

        // /tellraw <player> <raw json message>
        add(
            lit("tellraw").then(
                arg("player", playerTargetArg).then(
                    arg("rawJsonMessage", StringArgumentType.greedyString()).executes(NO_OP),
                ),
            ),
        )

        // /title <player> <title|subtitle|times|clear|reset> ...
        add(
            lit("title").then(
                arg("player", playerTargetArg)
                    .then(lit("clear").executes(NO_OP))
                    .then(lit("reset").executes(NO_OP))
                    .then(lit("title").then(arg("rawJsonTitle", StringArgumentType.greedyString()).executes(NO_OP)))
                    .then(lit("subtitle").then(arg("rawJsonTitle", StringArgumentType.greedyString()).executes(NO_OP)))
                    .then(
                        lit("times").then(
                            arg("fadeIn", IntegerArgumentType.integer(0)).then(
                                arg("stay", IntegerArgumentType.integer(0)).then(
                                    arg("fadeOut", IntegerArgumentType.integer(0)).executes(NO_OP),
                                ),
                            ),
                        ),
                    ),
            ),
        )

        // /particle <name> <x> <y> <z> <xd> <yd> <zd> <speed> [count] [mode]
        add(
            lit("particle").then(
                arg("name", particleArg).then(
                    coords {
                        then(
                            arg("xd", DoubleArgumentType.doubleArg()).then(
                                arg("yd", DoubleArgumentType.doubleArg()).then(
                                    arg("zd", DoubleArgumentType.doubleArg()).then(
                                        arg("speed", DoubleArgumentType.doubleArg(0.0)).executes(NO_OP).then(
                                            arg("count", IntegerArgumentType.integer(0)).executes(NO_OP).then(
                                                arg("mode", ChoiceArgumentType(listOf("normal", "force"))).executes(NO_OP),
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                        )
                    },
                ),
            ),
        )

        // /playsound <sound> <player> [x y z] [volume] [pitch] [minimumVolume]
        add(
            lit("playsound").then(
                arg("sound", StringArgumentType.word()).then(
                    arg("player", playerTargetArg).executes(NO_OP).then(
                        coords {
                            executes(NO_OP)
                            then(
                                arg("volume", FloatArgumentType.floatArg(0f)).executes(NO_OP).then(
                                    arg("pitch", FloatArgumentType.floatArg(0f, 2f)).executes(NO_OP).then(
                                        arg("minimumVolume", FloatArgumentType.floatArg(0f, 1f)).executes(NO_OP),
                                    ),
                                ),
                            )
                        },
                    ),
                ),
            ),
        )

        // /spawnpoint [player] [x y z]
        add(
            lit("spawnpoint").executes(NO_OP).then(
                arg("player", playerTargetArg).executes(NO_OP).then(
                    coords(integerOnly = true) { executes(NO_OP) },
                ),
            ),
        )

        // /setworldspawn [x y z]
        add(lit("setworldspawn").executes(NO_OP).then(coords(integerOnly = true) { executes(NO_OP) }))

        // /spreadplayers <x> <z> <spreadDistance> <maxRange> <respectTeams> <player...>
        add(
            lit("spreadplayers").then(
                arg("x", CoordArgumentType(CoordAxis.X)).then(
                    arg("z", CoordArgumentType(CoordAxis.Z)).then(
                        arg("spreadDistance", DoubleArgumentType.doubleArg(0.0)).then(
                            arg("maxRange", DoubleArgumentType.doubleArg(1.0)).then(
                                arg("respectTeams", BoolArgumentType.bool()).then(
                                    arg("targets", targetArg).executes(NO_OP),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )

        // /scoreboard <objectives|players|teams> ...
        add(
            lit("scoreboard")
                .then(
                    lit("objectives")
                        .then(lit("list").executes(NO_OP))
                        .then(
                            lit("add").then(
                                arg("name", StringArgumentType.word()).then(
                                    arg("criteria", StringArgumentType.word()).executes(NO_OP).then(
                                        arg("displayName", StringArgumentType.greedyString()).executes(NO_OP),
                                    ),
                                ),
                            ),
                        )
                        .then(lit("remove").then(arg("name", StringArgumentType.word()).executes(NO_OP)))
                        .then(
                            lit("setdisplay").then(
                                arg("slot", ChoiceArgumentType(listOf("list", "sidebar", "belowName"))).executes(NO_OP).then(
                                    arg("objective", StringArgumentType.word()).executes(NO_OP),
                                ),
                            ),
                        ),
                )
                .then(
                    lit("players")
                        .then(lit("list").executes(NO_OP).then(arg("player", targetArg).executes(NO_OP)))
                        .then(
                            lit("set").then(
                                arg("player", targetArg).then(
                                    arg("objective", StringArgumentType.word()).then(
                                        arg("score", IntegerArgumentType.integer()).executes(NO_OP),
                                    ),
                                ),
                            ),
                        )
                        .then(
                            lit("add").then(
                                arg("player", targetArg).then(
                                    arg("objective", StringArgumentType.word()).then(
                                        arg("count", IntegerArgumentType.integer()).executes(NO_OP),
                                    ),
                                ),
                            ),
                        )
                        .then(
                            lit("remove").then(
                                arg("player", targetArg).then(
                                    arg("objective", StringArgumentType.word()).then(
                                        arg("count", IntegerArgumentType.integer()).executes(NO_OP),
                                    ),
                                ),
                            ),
                        )
                        .then(
                            lit("reset").then(
                                arg("player", targetArg).executes(NO_OP).then(
                                    arg("objective", StringArgumentType.word()).executes(NO_OP),
                                ),
                            ),
                        )
                        .then(
                            lit("enable").then(
                                arg("player", targetArg).then(
                                    arg("trigger", StringArgumentType.word()).executes(NO_OP),
                                ),
                            ),
                        ),
                )
                .then(
                    lit("teams")
                        .then(lit("list").executes(NO_OP).then(arg("name", StringArgumentType.word()).executes(NO_OP)))
                        .then(
                            lit("add").then(
                                arg("name", StringArgumentType.word()).executes(NO_OP).then(
                                    arg("displayName", StringArgumentType.greedyString()).executes(NO_OP),
                                ),
                            ),
                        )
                        .then(lit("remove").then(arg("name", StringArgumentType.word()).executes(NO_OP)))
                        .then(lit("empty").then(arg("name", StringArgumentType.word()).executes(NO_OP)))
                        .then(
                            lit("join").then(
                                arg("team", StringArgumentType.word()).executes(NO_OP).then(
                                    arg("player", targetArg).executes(NO_OP),
                                ),
                            ),
                        )
                        .then(lit("leave").then(arg("player", targetArg).executes(NO_OP)))
                        .then(
                            lit("option").then(
                                arg("team", StringArgumentType.word()).then(
                                    arg(
                                        "option",
                                        ChoiceArgumentType(
                                            listOf(
                                                "color",
                                                "friendlyfire",
                                                "seeFriendlyInvisibles",
                                                "nametagVisibility",
                                                "deathMessageVisibility",
                                            ),
                                        ),
                                    ).then(arg("value", StringArgumentType.word()).executes(NO_OP)),
                                ),
                            ),
                        ),
                ),
        )

        // /worldborder <set|center|damage|warning|get|add>
        add(
            lit("worldborder")
                .then(lit("get").executes(NO_OP))
                .then(
                    lit("set").then(
                        arg("distance", DoubleArgumentType.doubleArg(1.0)).executes(NO_OP).then(
                            arg("time", IntegerArgumentType.integer(0)).executes(NO_OP),
                        ),
                    ),
                )
                .then(
                    lit("add").then(
                        arg("distance", DoubleArgumentType.doubleArg()).executes(NO_OP).then(
                            arg("time", IntegerArgumentType.integer(0)).executes(NO_OP),
                        ),
                    ),
                )
                .then(
                    lit("center").then(
                        arg("x", CoordArgumentType(CoordAxis.X)).then(
                            arg("z", CoordArgumentType(CoordAxis.Z)).executes(NO_OP),
                        ),
                    ),
                )
                .then(
                    lit("damage")
                        .then(lit("buffer").then(arg("distance", DoubleArgumentType.doubleArg(0.0)).executes(NO_OP)))
                        .then(lit("amount").then(arg("damagePerBlock", DoubleArgumentType.doubleArg(0.0)).executes(NO_OP))),
                )
                .then(
                    lit("warning")
                        .then(lit("time").then(arg("seconds", IntegerArgumentType.integer(0)).executes(NO_OP)))
                        .then(lit("distance").then(arg("blocks", IntegerArgumentType.integer(0)).executes(NO_OP))),
                ),
        )

        // /execute <entity> <x> <y> <z> <command>
        add(
            lit("execute").then(
                arg("entity", targetArg).then(
                    coords {
                        then(arg("command", StringArgumentType.greedyString()).executes(NO_OP))
                    },
                ),
            ),
        )

        // /testfor <player> [dataTag]
        add(
            lit("testfor").then(
                arg("player", targetArg).executes(NO_OP).then(
                    arg("dataTag", NbtCompoundArgumentType()).executes(NO_OP),
                ),
            ),
        )

        // /testforblock <x> <y> <z> <block> [dataValue] [dataTag]
        add(
            lit("testforblock").then(
                coords(integerOnly = true) {
                    then(
                        arg("block", blockArg).executes(NO_OP).then(
                            arg("dataValue", IntegerArgumentType.integer(-1, 15)).executes(NO_OP).then(
                                arg("dataTag", NbtCompoundArgumentType()).executes(NO_OP),
                            ),
                        ),
                    )
                },
            ),
        )

        // /testforblocks <x1> <y1> <z1> <x2> <y2> <z2> <x> <y> <z> [mode]
        add(
            lit("testforblocks").then(
                coords(prefix = "from_", integerOnly = true) {
                    then(
                        coords(prefix = "to_", integerOnly = true) {
                            then(
                                coords(prefix = "dest_", integerOnly = true) {
                                    executes(NO_OP)
                                    then(arg("mode", ChoiceArgumentType(listOf("all", "masked"))).executes(NO_OP))
                                },
                            )
                        },
                    )
                },
            ),
        )

        // /blockdata <x> <y> <z> <dataTag>
        add(
            lit("blockdata").then(
                coords(integerOnly = true) {
                    then(arg("dataTag", NbtCompoundArgumentType()).executes(NO_OP))
                },
            ),
        )

        // /entitydata <entity> <dataTag>
        add(
            lit("entitydata").then(
                arg("entity", targetArg).then(
                    arg("dataTag", NbtCompoundArgumentType()).executes(NO_OP),
                ),
            ),
        )

        // /replaceitem <block|entity> ...
        add(
            lit("replaceitem")
                .then(
                    lit("block").then(
                        coords(integerOnly = true) {
                            then(
                                arg("slot", StringArgumentType.word()).then(
                                    arg("item", itemArg).executes(NO_OP).then(
                                        arg("amount", IntegerArgumentType.integer(1, 64)).executes(NO_OP).then(
                                            arg("data", IntegerArgumentType.integer(0)).executes(NO_OP).then(
                                                arg("dataTag", NbtCompoundArgumentType()).executes(NO_OP),
                                            ),
                                        ),
                                    ),
                                ),
                            )
                        },
                    ),
                )
                .then(
                    lit("entity").then(
                        arg("selector", targetArg).then(
                            arg("slot", StringArgumentType.word()).then(
                                arg("item", itemArg).executes(NO_OP).then(
                                    arg("amount", IntegerArgumentType.integer(1, 64)).executes(NO_OP).then(
                                        arg("data", IntegerArgumentType.integer(0)).executes(NO_OP).then(
                                            arg("dataTag", NbtCompoundArgumentType()).executes(NO_OP),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
        )

        // /achievement <give|take> <stat_name|*> [player]
        add(
            lit("achievement")
                .then(
                    lit("give").then(
                        arg("stat", StringArgumentType.word()).executes(NO_OP).then(
                            arg("player", playerTargetArg).executes(NO_OP),
                        ),
                    ),
                )
                .then(
                    lit("take").then(
                        arg("stat", StringArgumentType.word()).executes(NO_OP).then(
                            arg("player", playerTargetArg).executes(NO_OP),
                        ),
                    ),
                ),
        )

        // /trigger <objective> <add|set> <value>
        add(
            lit("trigger").then(
                arg("objective", StringArgumentType.word())
                    .then(lit("add").then(arg("value", IntegerArgumentType.integer()).executes(NO_OP)))
                    .then(lit("set").then(arg("value", IntegerArgumentType.integer()).executes(NO_OP))),
            ),
        )

        // /stats <block|entity> ...
        add(
            lit("stats")
                .then(lit("block").then(arg("args", StringArgumentType.greedyString()).executes(NO_OP)))
                .then(lit("entity").then(arg("selector", targetArg).then(arg("args", StringArgumentType.greedyString()).executes(NO_OP)))),
        )

        // /debug <start|stop>
        add(lit("debug").then(lit("start").executes(NO_OP)).then(lit("stop").executes(NO_OP)))

        // /help [page|command], /?
        for (alias in listOf("help", "?")) {
            add(
                lit(alias).executes(NO_OP)
                    .then(arg("page", IntegerArgumentType.integer(1)).executes(NO_OP))
                    .then(arg("command", StringArgumentType.word()).executes(NO_OP)),
            )
        }

        // /seed, /list, /publish, /stop, /save-all, /save-off, /save-on
        add(lit("seed").executes(NO_OP))
        add(lit("list").executes(NO_OP).then(lit("uuids").executes(NO_OP)))
        add(lit("publish").executes(NO_OP))
        add(lit("stop").executes(NO_OP))
        add(lit("save-all").executes(NO_OP))
        add(lit("save-off").executes(NO_OP))
        add(lit("save-on").executes(NO_OP))

        // Dedicated server moderation commands
        add(lit("op").then(arg("player", playerArg).executes(NO_OP)))
        add(lit("deop").then(arg("player", playerArg).executes(NO_OP)))
        add(
            lit("kick").then(
                arg("player", playerArg).executes(NO_OP).then(
                    arg("reason", StringArgumentType.greedyString()).executes(NO_OP),
                ),
            ),
        )
        add(
            lit("ban").then(
                arg("player", playerArg).executes(NO_OP).then(
                    arg("reason", StringArgumentType.greedyString()).executes(NO_OP),
                ),
            ),
        )
        add(
            lit("ban-ip").then(
                arg("addressOrPlayer", playerArg).executes(NO_OP).then(
                    arg("reason", StringArgumentType.greedyString()).executes(NO_OP),
                ),
            ),
        )
        add(lit("banlist").executes(NO_OP).then(lit("ips").executes(NO_OP)).then(lit("players").executes(NO_OP)))
        add(lit("pardon").then(arg("player", playerArg).executes(NO_OP)))
        add(lit("pardon-ip").then(arg("address", StringArgumentType.word()).executes(NO_OP)))
        add(lit("setidletimeout").then(arg("minutes", IntegerArgumentType.integer(1)).executes(NO_OP)))
        add(
            lit("whitelist")
                .then(lit("on").executes(NO_OP))
                .then(lit("off").executes(NO_OP))
                .then(lit("list").executes(NO_OP))
                .then(lit("reload").executes(NO_OP))
                .then(lit("add").then(arg("player", playerArg).executes(NO_OP)))
                .then(lit("remove").then(arg("player", playerArg).executes(NO_OP))),
        )

        return list
    }
}
