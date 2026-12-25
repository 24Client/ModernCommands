package org.polyfrost.moderncommands.hook;

import java.util.List;

/**
 * Formats a visible substring of a TextFieldWidget into colored spans.
 */
@FunctionalInterface
public interface TextSpanFormatter {
    List<TextSpan> format(String visibleText, int firstCharacterIndex);

    final class TextSpan {
        private final String text;
        private final int color;

        public TextSpan(String text, int color) {
            this.text = text;
            this.color = color;
        }

        public String getText() {
            return text;
        }

        public int getColor() {
            return color;
        }
    }
}
