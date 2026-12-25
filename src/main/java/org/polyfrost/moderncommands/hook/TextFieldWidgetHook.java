package org.polyfrost.moderncommands.hook;

/**
 * Duck-typed interface mixed into Minecraft's TextFieldWidget to support modern
 * syntax-colored spans, inline grey ghost suggestions, screen X lookup, and edit callbacks.
 */
public interface TextFieldWidgetHook {
    void moderncommands$setFormatter(TextSpanFormatter formatter);

    void moderncommands$setSuggestion(String suggestion);

    String moderncommands$getSuggestion();

    int moderncommands$getScreenX(int charIndex);

    int moderncommands$getFirstCharacterIndex();

    int moderncommands$getHeight();

    void moderncommands$setResponder(Runnable responder);
}
