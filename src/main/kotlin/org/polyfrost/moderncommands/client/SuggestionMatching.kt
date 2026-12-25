package org.polyfrost.moderncommands.client

import com.mojang.brigadier.Message
import com.mojang.brigadier.suggestion.Suggestion
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import java.util.Locale
import java.util.regex.Pattern

/**
 * Exact reimplementation of modern Minecraft's SharedSuggestionProvider & CommandSuggestions
 * matching, sorting, word indexing, and inline ghost suffix helpers.
 */
object SuggestionMatching {
    private val WHITESPACE_PATTERN: Pattern = Pattern.compile("(\\s+)")

    @JvmStatic
    fun getLastWordIndex(text: String?): Int {
        if (text.isNullOrEmpty()) return 0
        var index = 0
        val matcher = WHITESPACE_PATTERN.matcher(text)
        while (matcher.find()) {
            index = matcher.end()
        }
        return index
    }

    /**
     * Exact equivalent of modern Minecraft's SharedSuggestionProvider.matchesSubStr:
     * matches when [remainingLower] matches at index 0 OR immediately after any `_` separator
     * inside [candidateLower].
     */
    @JvmStatic
    fun matchesSubStr(remainingLower: String, candidateLower: String): Boolean {
        if (remainingLower.isEmpty()) return true
        var idx = 0
        while (!candidateLower.startsWith(remainingLower, idx)) {
            val nextUnderscore = candidateLower.indexOf('_', idx)
            if (nextUnderscore < 0) {
                return false
            }
            idx = nextUnderscore + 1
        }
        return true
    }

    /**
     * Matches either the full resource string ("minecraft:diamond_sword") or its path ("diamond_sword")
     * using modern Minecraft's resource matching rules.
     */
    @JvmStatic
    fun matchesResource(remainingLower: String, resourceId: String): Boolean {
        if (remainingLower.isEmpty()) return true
        val lower = resourceId.lowercase(Locale.ROOT)
        if (remainingLower.contains(':')) {
            return matchesSubStr(remainingLower, lower)
        }
        val colon = lower.indexOf(':')
        if (colon >= 0) {
            val namespace = lower.substring(0, colon)
            val path = lower.substring(colon + 1)
            if (matchesSubStr(remainingLower, namespace)) return true
            if (namespace == "minecraft" && matchesSubStr(remainingLower, path)) return true
            return matchesSubStr(remainingLower, path)
        }
        return matchesSubStr(remainingLower, lower)
    }

    /**
     * Exact equivalent of CommandSuggestions.sortSuggestions:
     * suggestions starting with the typed prefix (or `minecraft:` + prefix) come first,
     * followed by all remaining suggestions.
     */
    @JvmStatic
    fun sortSuggestions(textBeforeCursor: String, suggestions: Suggestions): List<Suggestion> {
        val lastWord = getLastWordIndex(textBeforeCursor)
        val remaining = textBeforeCursor.substring(lastWord).lowercase(Locale.ROOT)
        val prefixMatches = ArrayList<Suggestion>()
        val otherMatches = ArrayList<Suggestion>()
        val mcPrefix = "minecraft:$remaining"
        for (suggestion in suggestions.list) {
            val lower = suggestion.text.lowercase(Locale.ROOT)
            if (lower.startsWith(remaining) || lower.startsWith(mcPrefix)) {
                prefixMatches.add(suggestion)
            } else {
                otherMatches.add(suggestion)
            }
        }
        prefixMatches.addAll(otherMatches)
        return prefixMatches
    }

    /**
     * Computes the inline grey ghost suggestion suffix shown right after the user's text.
     * Matches exact prefix first (standard Mojang behavior), with case-insensitive fallback
     * so typing lowercase player names (e.g. "jo" -> "Joel") still displays the ghost suffix "el".
     */
    @JvmStatic
    fun calculateSuggestionSuffix(currentText: String, appliedSuggestion: String): String? {
        if (appliedSuggestion.length <= currentText.length) return null
        if (appliedSuggestion.startsWith(currentText)) {
            return appliedSuggestion.substring(currentText.length)
        }
        if (appliedSuggestion.regionMatches(0, currentText, 0, currentText.length, ignoreCase = true)) {
            return appliedSuggestion.substring(currentText.length)
        }
        return null
    }

    fun suggestStrings(candidates: Iterable<String>, builder: SuggestionsBuilder): SuggestionsBuilder {
        val remaining = builder.remainingLowerCase
        for (candidate in candidates) {
            if (matchesSubStr(remaining, candidate.lowercase(Locale.ROOT))) {
                builder.suggest(candidate)
            }
        }
        return builder
    }

    fun suggestStringsWithTooltips(
        candidates: Iterable<Pair<String, Message?>>,
        builder: SuggestionsBuilder,
    ): SuggestionsBuilder {
        val remaining = builder.remainingLowerCase
        for ((candidate, tooltip) in candidates) {
            if (matchesSubStr(remaining, candidate.lowercase(Locale.ROOT))) {
                if (tooltip != null) {
                    builder.suggest(candidate, tooltip)
                } else {
                    builder.suggest(candidate)
                }
            }
        }
        return builder
    }

    fun suggestResources(candidates: Iterable<String>, builder: SuggestionsBuilder): SuggestionsBuilder {
        val remaining = builder.remainingLowerCase
        for (candidate in candidates) {
            if (matchesResource(remaining, candidate)) {
                builder.suggest(candidate)
            }
        }
        return builder
    }
}
