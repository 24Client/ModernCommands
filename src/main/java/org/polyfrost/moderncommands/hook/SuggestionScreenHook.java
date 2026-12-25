package org.polyfrost.moderncommands.hook;

/**
 * Implemented by screens hosting a ModernCommandSuggestions controller so incoming
 * CommandSuggestionsS2CPacket responses can be routed directly to the active screen.
 */
public interface SuggestionScreenHook {
    boolean moderncommands$handleServerSuggestions(String[] suggestions);
}
