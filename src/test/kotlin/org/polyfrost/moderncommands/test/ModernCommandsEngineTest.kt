package org.polyfrost.moderncommands.test

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.StringRange
import com.mojang.brigadier.suggestion.Suggestion
import com.mojang.brigadier.suggestion.Suggestions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.moderncommands.client.BlockCoords
import org.polyfrost.moderncommands.client.CommandEnvironment
import org.polyfrost.moderncommands.client.CommandSuggestionEngine
import org.polyfrost.moderncommands.client.CommandSyntaxHighlighter
import org.polyfrost.moderncommands.client.MinecraftCommandEnvironment
import org.polyfrost.moderncommands.client.SuggestionListModel
import org.polyfrost.moderncommands.client.SuggestionMatching

class ModernCommandsEngineTest {

    private class FakeEnvironment(
        private val players: List<String> = listOf("Joel", "Alex", "Steve", "John"),
        private val singleplayer: Boolean = true,
        private val hypixel: Boolean = false,
        private val serverListProvided: Boolean = true,
        private val serverCommands: Set<String> = setOf("gamemode", "give", "tp", "time", "weather", "tell", "msg", "setblock", "fill", "effect", "enchant"),
        private val lookedAt: BlockCoords? = BlockCoords(10, 64, -20),
        private val clientDispatcher: CommandDispatcher<Any?>? = null,
    ) : CommandEnvironment {
        override fun onlinePlayers(): List<String> = players
        override fun blockIds(): List<String> = listOf("minecraft:stone", "minecraft:diamond_block", "minecraft:oak_planks")
        override fun itemIds(): List<String> = listOf("minecraft:diamond_sword", "minecraft:iron_sword", "minecraft:apple")
        override fun entityIds(): List<String> = listOf("Creeper", "Zombie", "ArmorStand")
        override fun effectIds(): List<String> = listOf("minecraft:speed", "minecraft:strength")
        override fun enchantmentIds(): List<String> = listOf("minecraft:sharpness", "minecraft:unbreaking")
        override fun particleIds(): List<String> = listOf("explode", "flame", "heart")
        override fun gameRuleNames(): List<String> = MinecraftCommandEnvironment.DEFAULT_1_8_9_GAMERULES
        override fun lookedAtBlock(): BlockCoords? = lookedAt
        override fun isSingleplayer(): Boolean = singleplayer
        override fun isHypixel(): Boolean = hypixel
        override fun serverProvidedCommandList(): Boolean = serverListProvided
        override fun availableServerCommandNames(): Set<String> = serverCommands
        override fun singleplayerCustomUsages(): Map<String, String> = emptyMap()
        override fun clientCommandDispatcher(): CommandDispatcher<*>? = clientDispatcher
    }

    @Test
    fun `matchesSubStr matches prefix and underscore boundaries like modern Minecraft`() {
        assertTrue(SuggestionMatching.matchesSubStr("dia", "diamond_sword"))
        assertTrue(SuggestionMatching.matchesSubStr("sword", "diamond_sword"))
        assertFalse(SuggestionMatching.matchesSubStr("mond", "diamond_sword"))
        assertTrue(SuggestionMatching.matchesResource("sword", "minecraft:diamond_sword"))
        assertTrue(SuggestionMatching.matchesResource("diamond", "minecraft:diamond_sword"))
        assertTrue(SuggestionMatching.matchesResource("minecraft:dia", "minecraft:diamond_sword"))
    }

    @Test
    fun `sortSuggestions prioritizes direct prefix and minecraft namespace matches`() {
        val raw = Suggestions.create(
            "/give @p sword",
            listOf(
                Suggestion(StringRange.between(9, 14), "minecraft:diamond_sword"),
                Suggestion(StringRange.between(9, 14), "minecraft:swordfish"),
                Suggestion(StringRange.between(9, 14), "sword_custom"),
            ),
        )
        val sorted = SuggestionMatching.sortSuggestions("/give @p sword", raw).map { it.text }
        assertEquals(
            listOf("minecraft:swordfish", "sword_custom", "minecraft:diamond_sword"),
            sorted,
        )
    }

    @Test
    fun `syntax highlighting colors literals gray, arguments in 5-color cycle, and errors red`() {
        val env = FakeEnvironment()
        val engine = CommandSuggestionEngine(env)

        val validText = "/give @p minecraft:diamond_sword 1 0 {Unbreakable:1b}"
        val analysis = engine.analyze(validText, validText.length, commandsOnly = false)
        val spans = engine.formatVisibleText(analysis, validText, validText, 0)
        assertNotNull(spans)
        val spanList = spans!!
        assertEquals(CommandSyntaxHighlighter.COLOR_LITERAL, spanList.first { it.text.contains("/give") }.color)
        assertEquals(CommandSyntaxHighlighter.ARGUMENT_COLORS[0], spanList.first { it.text == "@p" }.color)
        assertEquals(CommandSyntaxHighlighter.ARGUMENT_COLORS[1], spanList.first { it.text == "minecraft:diamond_sword" }.color)
        assertEquals(CommandSyntaxHighlighter.ARGUMENT_COLORS[2], spanList.first { it.text == "1" }.color)
        assertEquals(CommandSyntaxHighlighter.ARGUMENT_COLORS[3], spanList.first { it.text == "0" }.color)
        assertEquals(CommandSyntaxHighlighter.ARGUMENT_COLORS[4], spanList.first { it.text == "{Unbreakable:1b}" }.color)

        // Invalid argument count (`abc` where int is expected) turns red.
        val invalidText = "/give @p minecraft:diamond_sword abc"
        val badAnalysis = engine.analyze(invalidText, invalidText.length, commandsOnly = false)
        val badSpans = engine.formatVisibleText(badAnalysis, invalidText, invalidText, 0)!!
        assertEquals(CommandSyntaxHighlighter.COLOR_ERROR, badSpans.last().color)
        assertTrue(badAnalysis.usageLines.any { it.color == CommandSyntaxHighlighter.COLOR_ERROR })
    }

    @Test
    fun `vanilla command suggestions include gamemodes, items, selectors with tooltips, and looked-at block coords`() {
        val env = FakeEnvironment()
        val engine = CommandSuggestionEngine(env)

        val gmAnalysis = engine.analyze("/gamemode c", 11, commandsOnly = false)
        assertEquals(listOf("creative"), gmAnalysis.suggestions.map { it.text })

        val targetAnalysis = engine.analyze("/tp @", 5, commandsOnly = false)
        val targetTexts = targetAnalysis.suggestions.map { it.text }
        assertTrue("@p" in targetTexts && "@a" in targetTexts && "@r" in targetTexts && "@e" in targetTexts)
        assertEquals("Nearest player", targetAnalysis.suggestions.first { it.text == "@p" }.tooltip?.string)

        val itemAnalysis = engine.analyze("/give Joel sword", 16, commandsOnly = false)
        val itemTexts = itemAnalysis.suggestions.map { it.text }
        assertTrue("minecraft:diamond_sword" in itemTexts)
        assertTrue("minecraft:iron_sword" in itemTexts)

        val coordAnalysis = engine.analyze("/setblock ", 10, commandsOnly = false)
        assertTrue("10" in coordAnalysis.suggestions.map { it.text })
        assertTrue("~" in coordAnalysis.suggestions.map { it.text })
    }

    @Test
    fun `unknown multiplayer commands on hidden-list servers get player completion and graceful syntax coloring`() {
        val env = FakeEnvironment(
            players = listOf("Joel", "John", "Alex"),
            singleplayer = false,
            serverListProvided = false,
            serverCommands = emptySet(),
        )
        val engine = CommandSuggestionEngine(env)

        // Mid-typing a Hypixel-style command with partial player name immediately suggests matching players.
        val text = "/p invite Jo"
        val analysis = engine.analyze(text, text.length, commandsOnly = false)
        assertEquals(listOf("Joel", "John"), analysis.suggestions.map { it.text })
        assertEquals(10, analysis.suggestionRangeStart)

        // Graceful syntax coloring: `/p` gray, `invite` aqua, `Jo` yellow (never false red).
        val spans = engine.formatVisibleText(analysis, text, text, 0)!!
        assertEquals(CommandSyntaxHighlighter.COLOR_LITERAL, spans.first { it.text.contains("/p") }.color)
        assertEquals(CommandSyntaxHighlighter.ARGUMENT_COLORS[0], spans.first { it.text == "invite" }.color)
        assertEquals(CommandSyntaxHighlighter.ARGUMENT_COLORS[1], spans.first { it.text == "Jo" }.color)
        assertFalse(spans.any { it.color == CommandSyntaxHighlighter.COLOR_ERROR })

        // Trailing space + explicit Tab also suggests all online players when server returned nothing.
        val trailing = engine.analyze("/duel ", 6, commandsOnly = false, explicitTab = true)
        assertEquals(listOf("Alex", "Joel", "John"), trailing.suggestions.map { it.text })
    }

    @Test
    fun `regular chat messages suggest online players and never syntax-highlight`() {
        val env = FakeEnvironment(players = listOf("Joel", "John", "Alex"))
        val engine = CommandSuggestionEngine(env)

        val text = "hello Jo"
        val analysis = engine.analyze(text, text.length, commandsOnly = false)
        assertFalse(analysis.isCommand)
        assertEquals(listOf("Joel", "John"), analysis.suggestions.map { it.text })
        assertNull(engine.formatVisibleText(analysis, text, text, 0))
    }

    @Test
    fun `OneConfig client Brigadier commands merge into root and subcommand suggestions`() {
        val clientDispatcher = CommandDispatcher<Any?>()
        clientDispatcher.register(
            LiteralArgumentBuilder.literal<Any?>("oneconfig")
                .then(LiteralArgumentBuilder.literal<Any?>("open"))
                .then(LiteralArgumentBuilder.literal<Any?>("profiles")),
        )
        val env = FakeEnvironment(clientDispatcher = clientDispatcher)
        val engine = CommandSuggestionEngine(env)

        val root = engine.analyze("/one", 4, commandsOnly = false)
        assertTrue("oneconfig" in root.suggestions.map { it.text })

        val sub = engine.analyze("/oneconfig p", 12, commandsOnly = false)
        assertEquals(listOf("profiles"), sub.suggestions.map { it.text })
    }

    @Test
    fun `SuggestionListModel cycles, wraps, scrolls, and applies suggestions accurately`() {
        val suggestions = (1..15).map { Suggestion(StringRange.between(1, 2), "cmd$it") }
        val model = SuggestionListModel(
            x = 10,
            y = 100,
            width = 50,
            height = 120,
            suggestions = suggestions,
            originalContents = "/c",
            lineLimit = 10,
            lineStartOffset = 1,
        )
        assertEquals(0, model.current)
        assertEquals(0, model.offset)
        assertFalse(model.hasEntriesAbove)
        assertTrue(model.hasEntriesBelow)

        // Wrap backwards from 0 -> 14 and adjust scroll offset.
        model.cycle(-1)
        assertEquals(14, model.current)
        assertEquals(5, model.offset)
        assertTrue(model.hasEntriesAbove)
        assertFalse(model.hasEntriesBelow)

        // Scroll up moves window up.
        model.scroll(1.0)
        assertEquals(4, model.offset)

        // Applying current suggestion produces exact replacement and cursor end position.
        val (applied, cursor) = model.applyCurrentSuggestion()
        assertEquals("/cmd15", applied)
        assertEquals(6, cursor)
    }

    @Test
    fun `calculateSuggestionSuffix supports exact and case-insensitive prefix ghosting`() {
        assertEquals("emode", SuggestionMatching.calculateSuggestionSuffix("/gam", "/gamemode"))
        assertEquals("el", SuggestionMatching.calculateSuggestionSuffix("/msg jo", "/msg Joel"))
        assertNull(SuggestionMatching.calculateSuggestionSuffix("/msg zz", "/msg Joel"))
    }

    @Test
    fun `player name validation rejects formatting codes and spaces`() {
        assertTrue(MinecraftCommandEnvironment.isValidPlayerName("Notch"))
        assertTrue(MinecraftCommandEnvironment.isValidPlayerName("_Player_123"))
        assertFalse(MinecraftCommandEnvironment.isValidPlayerName("\u00a7cNPC"))
        assertFalse(MinecraftCommandEnvironment.isValidPlayerName("Fake Player"))
        assertFalse(MinecraftCommandEnvironment.isValidPlayerName(""))
    }

    @Test
    fun `Hypixel partial server list keeps proxy commands like party and p without false red errors`() {
        // Simulates Hypixel's backend Spigot returning only /advent and /pl for TabComplete("/").
        val env = FakeEnvironment(
            players = listOf("Joel", "John", "Alex"),
            singleplayer = false,
            hypixel = true,
            serverListProvided = true,
            serverCommands = setOf("advent", "pl"),
        )
        val engine = CommandSuggestionEngine(env)

        // Typing "/" suggests /p, /party, /pl, and /advent together.
        val rootSlash = engine.analyze("/", 1, commandsOnly = false)
        val slashTexts = rootSlash.suggestions.map { it.text }
        assertTrue("p" in slashTexts)
        assertTrue("party" in slashTexts)
        assertTrue("pl" in slashTexts)
        assertTrue("advent" in slashTexts)

        // Typing "/p" suggests extensions (/party, /pl, /play) and does not highlight /p red.
        val rootP = engine.analyze("/p", 2, commandsOnly = false)
        val rootTexts = rootP.suggestions.map { it.text }
        assertTrue("party" in rootTexts)
        assertTrue("pl" in rootTexts)
        assertTrue("play" in rootTexts)
        val rootPSpans = engine.formatVisibleText(rootP, "/p", "/p", 0)!!
        assertFalse(rootPSpans.any { it.color == CommandSyntaxHighlighter.COLOR_ERROR })

        // /advent from backend Spigot is still present too.
        val rootAdv = engine.analyze("/adv", 4, commandsOnly = false)
        assertTrue("advent" in rootAdv.suggestions.map { it.text })

        // /party invite Jo highlights cleanly (no red error!) and suggests Joel + John.
        val partyInvite = "/party invite Jo"
        val partyAnalysis = engine.analyze(partyInvite, partyInvite.length, commandsOnly = false)
        assertEquals(listOf("Joel", "John"), partyAnalysis.suggestions.map { it.text })
        val partySpans = engine.formatVisibleText(partyAnalysis, partyInvite, partyInvite, 0)!!
        assertFalse(partySpans.any { it.color == CommandSyntaxHighlighter.COLOR_ERROR })
        assertEquals(CommandSyntaxHighlighter.ARGUMENT_COLORS[0], partySpans.first { it.text == "Jo" }.color)

        // /p <player> shorthand also highlights cleanly without red errors.
        val shortParty = "/p Joel"
        val shortAnalysis = engine.analyze(shortParty, shortParty.length, commandsOnly = false)
        val shortSpans = engine.formatVisibleText(shortAnalysis, shortParty, shortParty, 0)!!
        assertFalse(shortSpans.any { it.color == CommandSyntaxHighlighter.COLOR_ERROR })

        // Unlisted custom command on multiplayer with partial `/` list NEVER turns red!
        val unknownMp = "/someproxycmd Jo"
        val unknownAnalysis = engine.analyze(unknownMp, unknownMp.length, commandsOnly = false)
        val unknownSpans = engine.formatVisibleText(unknownAnalysis, unknownMp, unknownMp, 0)!!
        assertFalse(unknownSpans.any { it.color == CommandSyntaxHighlighter.COLOR_ERROR })
        assertEquals(listOf("Joel", "John"), unknownAnalysis.suggestions.map { it.text })
    }

    @Test
    fun `singleplayer still flags genuinely unknown commands in red`() {
        val env = FakeEnvironment(singleplayer = true)
        val engine = CommandSuggestionEngine(env)
        val text = "/notacommand"
        val analysis = engine.analyze(text, text.length, commandsOnly = false)
        val spans = engine.formatVisibleText(analysis, text, text, 0)!!
        assertTrue(spans.any { it.color == CommandSyntaxHighlighter.COLOR_ERROR })
    }
}
