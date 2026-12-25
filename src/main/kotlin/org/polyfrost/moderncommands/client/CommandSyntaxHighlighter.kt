package org.polyfrost.moderncommands.client

import com.mojang.brigadier.ParseResults
import org.polyfrost.moderncommands.hook.TextSpanFormatter.TextSpan

/**
 * Exact reimplementation of modern Minecraft's CommandSuggestions.formatText coloring rules:
 * - Literals (command name, subcommand keywords, leading '/'): GRAY (0xFFAAAAAA)
 * - Parsed arguments cycling through 5 Mojang colors:
 *   AQUA (0xFF55FFFF), YELLOW (0xFFFFFF55), GREEN (0xFF55FF55),
 *   LIGHT_PURPLE (0xFFFF55FF), GOLD (0xFFFFAA00)
 * - Unparsed trailing characters / syntax errors: RED (0xFFFF5555)
 */
object CommandSyntaxHighlighter {
    const val COLOR_LITERAL: Int = 0xFFAAAAAA.toInt()
    const val COLOR_ERROR: Int = 0xFFFF5555.toInt()
    const val COLOR_USAGE: Int = 0xFFAAAAAA.toInt()
    const val COLOR_GHOST_SUFFIX: Int = 0xFF808080.toInt()
    const val COLOR_SELECTED_SUGGESTION: Int = 0xFFFFFF00.toInt()
    const val COLOR_UNSELECTED_SUGGESTION: Int = 0xFFAAAAAA.toInt()

    val ARGUMENT_COLORS: IntArray = intArrayOf(
        0xFF55FFFF.toInt(), // AQUA
        0xFFFFFF55.toInt(), // YELLOW
        0xFF55FF55.toInt(), // GREEN
        0xFFFF55FF.toInt(), // LIGHT_PURPLE
        0xFFFFAA00.toInt(), // GOLD
    )

    /**
     * Exact equivalent of Mojang's CommandSuggestions.formatText(ParseResults, String, int).
     * [visibleText] is the slice of the input text starting at [firstCharIndex].
     */
    @JvmStatic
    fun formatParseResults(
        parse: ParseResults<*>,
        visibleText: String,
        firstCharIndex: Int,
    ): List<TextSpan> {
        if (visibleText.isEmpty()) return emptyList()
        val spans = ArrayList<TextSpan>()
        var cursor = 0
        var argColorIdx = -1

        val lastContext = parse.context.lastChild
        for (argument in lastContext.arguments.values) {
            argColorIdx++
            if (argColorIdx >= ARGUMENT_COLORS.size) {
                argColorIdx = 0
            }
            val start = maxOf(argument.range.start - firstCharIndex, 0)
            if (start >= visibleText.length) {
                break
            }
            val end = minOf(argument.range.end - firstCharIndex, visibleText.length)
            if (end <= 0) {
                continue
            }
            if (start > cursor) {
                spans.add(TextSpan(visibleText.substring(cursor, start), COLOR_LITERAL))
            }
            if (end > start) {
                spans.add(TextSpan(visibleText.substring(start, end), ARGUMENT_COLORS[argColorIdx]))
            }
            cursor = end
        }

        if (parse.reader.canRead()) {
            val errStart = maxOf(parse.reader.cursor - firstCharIndex, 0)
            if (errStart < visibleText.length) {
                val errEnd = minOf(errStart + parse.reader.remainingLength, visibleText.length)
                if (errStart > cursor) {
                    spans.add(TextSpan(visibleText.substring(cursor, errStart), COLOR_LITERAL))
                }
                if (errEnd > errStart) {
                    spans.add(TextSpan(visibleText.substring(errStart, errEnd), COLOR_ERROR))
                }
                cursor = errEnd
            }
        }

        if (cursor < visibleText.length) {
            spans.add(TextSpan(visibleText.substring(cursor), COLOR_LITERAL))
        }
        return spans
    }

    /**
     * Graceful fallback syntax highlighting for unknown multiplayer server commands when the server
     * hides its command list (e.g. Hypixel `/p invite Player`, `/duel Player`, `/play bedwars_eight_one`):
     * colors the command name in GRAY and each space-separated argument cycling through [ARGUMENT_COLORS].
     */
    @JvmStatic
    fun formatGenericCommand(
        fullText: String,
        visibleText: String,
        firstCharIndex: Int,
    ): List<TextSpan> {
        if (visibleText.isEmpty()) return emptyList()
        val ranges = ArrayList<IntRange>()
        var i = 0
        val len = fullText.length
        // Skip leading slash if present.
        if (i < len && fullText[i] == '/') i++
        // Skip command name token (stays GRAY).
        while (i < len && !Character.isWhitespace(fullText[i])) i++
        // Collect every subsequent whitespace-delimited argument token.
        while (i < len) {
            while (i < len && Character.isWhitespace(fullText[i])) i++
            if (i >= len) break
            val argStart = i
            while (i < len && !Character.isWhitespace(fullText[i])) i++
            ranges.add(argStart until i)
        }

        val spans = ArrayList<TextSpan>()
        var cursor = 0
        var argColorIdx = -1
        for (range in ranges) {
            argColorIdx = (argColorIdx + 1) % ARGUMENT_COLORS.size
            val start = maxOf(range.first - firstCharIndex, 0)
            if (start >= visibleText.length) break
            val end = minOf(range.last + 1 - firstCharIndex, visibleText.length)
            if (end <= 0) continue
            if (start > cursor) {
                spans.add(TextSpan(visibleText.substring(cursor, start), COLOR_LITERAL))
            }
            if (end > start) {
                spans.add(TextSpan(visibleText.substring(start, end), ARGUMENT_COLORS[argColorIdx]))
            }
            cursor = end
        }
        if (cursor < visibleText.length) {
            spans.add(TextSpan(visibleText.substring(cursor), COLOR_LITERAL))
        }
        return spans
    }
}
