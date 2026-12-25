# Modern Commands (1.8.9 Ornithe)

Backports Minecraft's modern 1.13+ command typing experience (`CommandSuggestions`) to Minecraft 1.8.9 on Ornithe, including real-time Brigadier syntax highlighting, floating suggestion lists, usage and error hints, inline ghost completion, command block support, and reliable player-name completion inside commands.

## Feature Specification

### 1. Modern Suggestion Box (`CommandSuggestions` / `SuggestionsList`)
- **Floating popup list** anchored above the chat bar (`LINE_HEIGHT = 12`, max 10 visible rows by default, configurable 3–20, `0xD0000000` background with configurable opacity) and anchored below the input box in `CommandBlockScreen` (7 visible rows, `0x80000000` background).
- **Exact visual styling**:
  - Selected suggestion in bright yellow (`0xFFFFFF00`), unselected in light gray (`0xFFAAAAAA`).
  - Dotted white top/bottom scroll indicator strips when more entries exist above or below the visible window.
  - Inline grey ghost suggestion suffix (`0xFF808080`) drawn directly after the cursor at the end of the input text.
  - Hover tooltips (e.g. target selector descriptions `@p` `"Nearest player"`, `@a` `"All players"`, `@r` `"Random player"`, `@e` `"All entities"`).
- **Exact keyboard & mouse controls**:
  - `Up` / `Down` arrows cycle the selection (wrapping around and auto-scrolling) without triggering chat history while the popup is open.
  - `Tab` applies the highlighted suggestion and enables cycling; repeated `Tab` / `Shift+Tab` cycles through candidates in place.
  - `Escape` dismisses the popup first without closing the chat screen; pressing `Escape` again closes chat.
  - Mouse hover highlights entries only when the mouse actually moves; left-click applies the clicked suggestion; mouse wheel scrolls the suggestion list without scrolling chat behind it.
  - Navigating chat history (`Up` / `Down` while popup is closed) suppresses auto-suggestions until the user edits text or presses `Tab`.

### 2. Real-Time Brigadier Syntax Highlighting & Usage Hints
- Uses Mojang's exact `CommandSuggestions.formatText` color palette:
  - Command names, leading `/`, and literal keywords: Gray (`0xFFAAAAAA`).
  - Parsed arguments cycling through: Aqua (`0xFF55FFFF`), Yellow (`0xFFFFFF55`), Green (`0xFF55FF55`), Light Purple (`0xFFFF55FF`), Gold (`0xFFFFAA00`).
  - Unparsed trailing tokens / syntax errors: Red (`0xFFFF5555`).
- Displays smart expected-argument usage hints (gray) and parse error messages (red) above the chat input bar (or below command block input) when the suggestion list is not open.
- Includes a full 1.8.9 vanilla Brigadier command schema (all 1.8.9 commands with target selectors, coordinates with `~` and looked-at block coords, blocks, items, entities, potion effects, enchantments, particles, gamerules, and NBT compounds), merged with:
  - **Singleplayer**: active server commands filtered to player permissions, plus custom command usages (strict unknown-command error checking).
  - **OneConfig client commands**: live client-side Brigadier dispatcher nodes.
  - **Hypixel proxy schemas** (toggleable via `Hypixel Command Schemas`, auto-active on Hypixel): built-in Brigadier schemas for BungeeCord proxy commands omitted by backend Spigot `TabComplete("/")` responses (`/party`/`/p`, `/friend`/`/f`, `/guild`/`/g`, `/msg`/`/w`/`/tell`, `/r`/`/reply`, `/chat`/`/pc`/`/gc`/`/ac`, `/lobby`/`/l`/`/hub`, `/play`, `/duel`, `/warp`, `/ignore`, `/report`/`/wdr`, `/rejoin`, `/visit`, `/boop`, etc.).
  - **Multiplayer**: per-lobby `/` command discovery probe (refreshed across proxy server switches on `PlayerRespawnS2CPacket`), session-learned commands from sent chat history, and debounced `CommandSuggestionsC2SPacket` queries. Unknown multiplayer commands are never falsely marked red because 1.8.9 servers/proxies do not advertise exhaustive command lists; instead they receive clean generic syntax coloring (`/cmd` gray, arguments cycling the 5 accent colors) alongside server and online-player completions.

### 3. Player Name Autocomplete Inside Commands & Regular Chat
- Regular chat messages suggest matching online players on `Tab`.
- Mid-command arguments (including multiplayer plugin commands such as `/p invite <player>`, `/msg <player>`, `/duel <player>`, `/f add <player>`) automatically suggest and tab-complete matching online players (filtering out formatting-code / version-2-UUID tab NPCs) even when the server returns no completions.

### 4. F3+F4 Game Mode Switcher (`GameModeSwitcherScreen`)
- Backports Minecraft 1.16+'s F3+F4 Game Mode Switcher menu:
  - Hold `F3` and press `F4` to open the centered `125×75` switcher overlay (supports resource-pack overrides at `assets/minecraft/textures/gui/container/gamemode_switcher.png` with a built-in fallback texture), without pausing the game or clearing shaders.
  - Displays all 4 modes in exact vanilla order (`Creative` — Grass Block, `Survival` — Iron Sword, `Adventure` — Map, `Spectator` — Eye of Ender) in `26×26` slots with `5px` padding (`ALL_SLOTS_WIDTH = 119`), gold selection border, selected mode title above, and `[ F4 ] Next` hint below.
  - Tracks previous game mode history on `ClientPlayerInteractionManager.setGameMode` (reset on login/disconnect): defaults to the previously active mode, or `Survival` if currently in `Creative`, else `Creative`.
  - Tap `F4` while holding `F3` to cycle through modes (resetting mouse hover hysteresis), move the mouse to hover any slot, press `Escape` to cancel without switching, or release `F3` to apply (`/gamemode <mode>`) and close cleanly (including singleplayer cheat permission check with `[Debug]: Unable to open game mode switcher, no permission` feedback).

### 5. Interoperability & Configuration
- Renders on top of Chatting's tabs/buttons, prioritizes suggestion clicks/scrolls over underlying widgets, scales cleanly with Chatting's Chat GUI Scale, and automatically hides when `chatField` loses focus (e.g. while typing in Chatting's Search box).
- Plays cleanly with PolyPlus's `Toggle F3 on Key Release` (`F3+F4` never toggles the F3 debug overlay).
- OneConfig settings (`Modern Commands`): `Enable Modern Commands`, `Auto-Show Suggestions`, `Syntax Highlighting`, `Usage & Error Hints`, `Complete Player Names in Commands`, `Hypixel Command Schemas`, `Command Block Support`, `Game Mode Switcher (F3+F4)`, `Max Visible Suggestions`, and `Background Opacity`.
