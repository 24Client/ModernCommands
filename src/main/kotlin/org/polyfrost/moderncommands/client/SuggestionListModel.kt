package org.polyfrost.moderncommands.client

import com.mojang.brigadier.suggestion.Suggestion

/**
 * Pure-logic state model of modern Minecraft's CommandSuggestions.SuggestionsList.
 * Keeps scrolling, selection wrapping, tab-cycling, and bounding-box geometry cleanly unit-testable.
 */
class SuggestionListModel(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val suggestions: List<Suggestion>,
    val originalContents: String,
    val lineLimit: Int,
    val lineStartOffset: Int,
) {
    companion object {
        const val LINE_HEIGHT: Int = 12

        @JvmStatic
        fun computeBox(
            tokenScreenX: Int,
            inputOriginX: Int,
            inputInnerWidth: Int,
            inputHasBorder: Boolean,
            maxSuggestionWidth: Int,
            suggestionCount: Int,
            lineLimit: Int,
            anchorToBottom: Boolean,
            anchorY: Int,
        ): IntArray {
            val maxX = maxOf(0, inputOriginX + inputInnerWidth - maxSuggestionWidth)
            val clampedX = tokenScreenX.coerceIn(0, maxX)
            val boxX = clampedX - if (inputHasBorder) 0 else 1
            val visibleCount = minOf(suggestionCount, lineLimit)
            val boxHeight = visibleCount * LINE_HEIGHT
            val boxY = if (anchorToBottom) {
                anchorY - 3 - boxHeight
            } else {
                anchorY - if (inputHasBorder) 1 else 0
            }
            val boxWidth = maxSuggestionWidth + 1
            return intArrayOf(boxX, boxY, boxWidth, boxHeight)
        }
    }

    var offset: Int = 0
        private set

    var current: Int = 0
        private set

    var tabCycles: Boolean = false

    val visibleCount: Int
        get() = minOf(suggestions.size, lineLimit)

    val hasEntriesAbove: Boolean
        get() = offset > 0

    val hasEntriesBelow: Boolean
        get() = suggestions.size > offset + visibleCount

    fun currentSuggestion(): Suggestion = suggestions[current]

    fun select(index: Int): Suggestion {
        val size = suggestions.size
        var idx = index
        if (idx < 0) idx += size
        if (idx >= size) idx -= size
        current = idx.coerceIn(0, size - 1)
        return suggestions[current]
    }

    fun cycle(delta: Int): Suggestion {
        val selected = select(current + delta)
        val topVisible = offset
        val bottomVisible = offset + lineLimit - 1
        val maxOffset = maxOf(0, suggestions.size - lineLimit)
        if (current < topVisible) {
            offset = current.coerceIn(0, maxOffset)
        } else if (current > bottomVisible) {
            offset = (current + lineStartOffset - lineLimit).coerceIn(0, maxOffset)
        }
        return selected
    }

    /**
     * Exact Mojang scroll behavior: scrolling up (`wheelDelta > 0`) decrements [offset],
     * scrolling down (`wheelDelta < 0`) increments [offset].
     */
    fun scroll(wheelDelta: Double): Boolean {
        val clampedDelta = wheelDelta.coerceIn(-1.0, 1.0)
        val maxOffset = maxOf(0, suggestions.size - lineLimit)
        offset = (offset - clampedDelta.toInt()).coerceIn(0, maxOffset)
        return true
    }

    fun contains(mouseX: Int, mouseY: Int): Boolean =
        mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height

    fun rowIndexAt(mouseY: Int): Int {
        val index = (mouseY - y) / LINE_HEIGHT + offset
        return if (index in suggestions.indices) index else -1
    }

    /** Computes the resulting input text and cursor position when applying the current suggestion. */
    fun applyCurrentSuggestion(): Pair<String, Int> {
        val suggestion = suggestions[current]
        val applied = suggestion.apply(originalContents)
        val cursor = suggestion.range.start + suggestion.text.length
        return applied to cursor
    }
}
