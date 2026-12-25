package org.polyfrost.moderncommands.client

import com.mojang.brigadier.Command
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.ArgumentType
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.RequiredArgumentBuilder
import org.polyfrost.moderncommands.client.VanillaCommandSchemas.ChoiceArgumentType
import org.polyfrost.moderncommands.client.VanillaCommandSchemas.DynamicWordArgumentType
import org.polyfrost.moderncommands.client.VanillaCommandSchemas.PlayerArgumentType

/**
 * Brigadier schemas for Hypixel's BungeeCord proxy and network commands that are not returned
 * by backend Spigot `TabComplete("/")` responses in Minecraft 1.8.9.
 */
object HypixelCommandSchemas {
    private val NO_OP = Command<CommandEnvironment> { 1 }

    private val LOBBY_NAMES: List<String> = listOf(
        "main",
        "bedwars",
        "bw",
        "skywars",
        "sw",
        "duels",
        "arcade",
        "murdermystery",
        "mm",
        "buildbattle",
        "bb",
        "tnt",
        "uhc",
        "pit",
        "prototype",
        "classic",
        "blitz",
        "megawalls",
        "mw",
        "copsandcrims",
        "cvc",
        "smash",
        "warlords",
        "housing",
        "wool",
        "smp",
    )

    private val PLAY_MODES: List<String> = listOf(
        "bedwars_eight_one",
        "bedwars_eight_two",
        "bedwars_four_three",
        "bedwars_four_four",
        "bedwars_two_four",
        "bedwars_eight_two_rush",
        "bedwars_four_four_rush",
        "bedwars_eight_two_ultimate",
        "bedwars_four_four_ultimate",
        "bedwars_eight_two_lucky",
        "bedwars_four_four_lucky",
        "bedwars_eight_two_voidless",
        "bedwars_four_four_voidless",
        "bedwars_eight_two_armed",
        "bedwars_four_four_armed",
        "bedwars_castle",
        "solo_normal",
        "solo_insane",
        "teams_normal",
        "teams_insane",
        "duels_classic_duel",
        "duels_sw_duel",
        "duels_sw_doubles",
        "duels_uhc_duel",
        "duels_uhc_doubles",
        "duels_uhc_four",
        "duels_bridge_duel",
        "duels_bridge_doubles",
        "duels_bridge_four",
        "duels_sumo_duel",
        "duels_op_duel",
        "duels_op_doubles",
        "duels_combo_duel",
        "duels_potion_duel",
        "duels_bow_duel",
        "duels_blitz_duel",
        "duels_mw_duel",
        "duels_boxing_duel",
        "duels_parkour_eight",
        "murder_classic",
        "murder_double_up",
        "murder_assassins",
        "murder_infection",
        "build_battle_solo_normal",
        "build_battle_teams_normal",
        "build_battle_solo_pro",
        "build_battle_guess_the_build",
        "tnt_tntrun",
        "tnt_pvprun",
        "tnt_bowspleef",
        "tnt_tntag",
        "tnt_capture",
        "arcade_party_games_1",
        "arcade_hide_and_seek_prop_hunt",
        "arcade_zombies_dead_end",
        "arcade_mini_walls",
        "arcade_pixel_party",
        "arcade_dropper",
        "wool_wool_wars_two_four",
        "wool_sheep_wars_two_six",
        "pit",
        "skyblock",
    )

    private val SKYBLOCK_WARPS: List<String> = listOf(
        "hub",
        "home",
        "island",
        "is",
        "dungeon_hub",
        "dh",
        "barn",
        "desert",
        "park",
        "gold",
        "deep",
        "mines",
        "forge",
        "crystals",
        "cn",
        "end",
        "nether",
        "crimson",
        "spider",
        "garden",
        "rift",
        "museum",
        "da",
        "crypt",
        "howl",
        "castle",
        "wizard",
        "trapper",
    )

    private val CHAT_CHANNELS: List<String> = listOf(
        "all",
        "a",
        "party",
        "p",
        "guild",
        "g",
        "officer",
        "o",
        "coop",
        "c",
        "skyblock",
        "sb",
    )

    private val DUEL_MODES: List<String> = listOf(
        "classic",
        "uhc",
        "sw",
        "skywars",
        "op",
        "bridge",
        "sumo",
        "combo",
        "nodebuff",
        "potion",
        "bow",
        "bowspleef",
        "blitz",
        "megawalls",
        "mw",
        "boxing",
        "bedwars",
    )

    private fun lit(name: String): LiteralArgumentBuilder<CommandEnvironment> = LiteralArgumentBuilder.literal(name)

    private fun <T> arg(name: String, type: ArgumentType<T>): RequiredArgumentBuilder<CommandEnvironment, T> =
        RequiredArgumentBuilder.argument(name, type)

    @JvmStatic
    fun registerInto(dispatcher: CommandDispatcher<CommandEnvironment>) {
        val playerArg = PlayerArgumentType()

        // /party and /p (supports subcommands AND shorthand `/p <player>`)
        for (alias in listOf("party", "p")) {
            dispatcher.register(
                lit(alias).executes(NO_OP)
                    .then(lit("invite").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("accept").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("join").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("leave").executes(NO_OP))
                    .then(lit("list").executes(NO_OP))
                    .then(lit("warp").executes(NO_OP))
                    .then(lit("disband").executes(NO_OP))
                    .then(lit("kick").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("kickoffline").executes(NO_OP))
                    .then(lit("promote").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("demote").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("transfer").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("mute").executes(NO_OP))
                    .then(lit("allinvite").executes(NO_OP))
                    .then(lit("private").executes(NO_OP))
                    .then(lit("hijack").executes(NO_OP))
                    .then(lit("help").executes(NO_OP))
                    .then(lit("chat").then(arg("message", StringArgumentType.greedyString()).executes(NO_OP)))
                    .then(lit("poll").then(arg("question", StringArgumentType.greedyString()).executes(NO_OP)))
                    .then(lit("challenge").then(arg("player", playerArg).executes(NO_OP)))
                    .then(
                        lit("settings").executes(NO_OP)
                            .then(lit("allinvite").executes(NO_OP))
                            .then(lit("private").executes(NO_OP))
                            .then(lit("stream").executes(NO_OP)),
                    )
                    // Hypixel shorthand: `/p <player>` invites that player directly.
                    .then(arg("player", playerArg).executes(NO_OP)),
            )
        }

        // /friend and /f (supports subcommands AND shorthand `/f <player>`)
        for (alias in listOf("friend", "f")) {
            dispatcher.register(
                lit(alias).executes(NO_OP)
                    .then(lit("add").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("accept").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("deny").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("remove").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("removeall").executes(NO_OP))
                    .then(lit("list").executes(NO_OP).then(arg("page", IntegerArgumentType.integer(1)).executes(NO_OP)))
                    .then(lit("requests").executes(NO_OP).then(arg("page", IntegerArgumentType.integer(1)).executes(NO_OP)))
                    .then(lit("best").executes(NO_OP).then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("nick").then(arg("player", playerArg).executes(NO_OP).then(arg("nickname", StringArgumentType.greedyString()).executes(NO_OP))))
                    .then(lit("notifications").executes(NO_OP))
                    .then(lit("toggle").executes(NO_OP))
                    .then(lit("help").executes(NO_OP))
                    .then(arg("player", playerArg).executes(NO_OP)),
            )
        }

        // /guild and /g
        for (alias in listOf("guild", "g")) {
            dispatcher.register(
                lit(alias).executes(NO_OP)
                    .then(lit("chat").then(arg("message", StringArgumentType.greedyString()).executes(NO_OP)))
                    .then(lit("list").executes(NO_OP))
                    .then(lit("online").executes(NO_OP))
                    .then(lit("members").executes(NO_OP))
                    .then(lit("invite").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("join").then(arg("guild", StringArgumentType.greedyString()).executes(NO_OP)))
                    .then(lit("accept").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("leave").executes(NO_OP))
                    .then(
                        lit("kick").then(
                            arg("player", playerArg).executes(NO_OP).then(
                                arg("reason", StringArgumentType.greedyString()).executes(NO_OP),
                            ),
                        ),
                    )
                    .then(lit("party").executes(NO_OP))
                    .then(lit("info").executes(NO_OP))
                    .then(lit("top").executes(NO_OP).then(arg("daysAgo", IntegerArgumentType.integer(0)).executes(NO_OP)))
                    .then(lit("member").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("promote").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("demote").then(arg("player", playerArg).executes(NO_OP)))
                    .then(lit("transfer").then(arg("player", playerArg).executes(NO_OP)))
                    .then(
                        lit("mute").then(
                            arg("target", playerArg).then(
                                arg("duration", StringArgumentType.word()).executes(NO_OP),
                            ),
                        ),
                    )
                    .then(lit("unmute").then(arg("target", playerArg).executes(NO_OP)))
                    .then(lit("motd").executes(NO_OP).then(arg("args", StringArgumentType.greedyString()).executes(NO_OP)))
                    .then(lit("tag").then(arg("tag", StringArgumentType.word()).executes(NO_OP)))
                    .then(lit("tagcolor").then(arg("color", StringArgumentType.word()).executes(NO_OP)))
                    .then(lit("settings").executes(NO_OP).then(arg("args", StringArgumentType.greedyString()).executes(NO_OP)))
                    .then(lit("notifications").executes(NO_OP))
                    .then(lit("toggle").executes(NO_OP))
                    .then(lit("menu").executes(NO_OP))
                    .then(lit("quest").executes(NO_OP))
                    .then(lit("log").executes(NO_OP).then(arg("page", IntegerArgumentType.integer(1)).executes(NO_OP)))
                    .then(lit("history").executes(NO_OP))
                    .then(lit("discord").executes(NO_OP).then(arg("url", StringArgumentType.greedyString()).executes(NO_OP)))
                    .then(lit("rename").then(arg("name", StringArgumentType.greedyString()).executes(NO_OP)))
                    .then(lit("create").then(arg("name", StringArgumentType.greedyString()).executes(NO_OP)))
                    .then(lit("disband").executes(NO_OP))
                    .then(lit("help").executes(NO_OP)),
            )
        }

        // Chat channel & messaging commands
        for (alias in listOf("chat", "ch", "c")) {
            dispatcher.register(
                lit(alias).then(
                    arg("channel", ChoiceArgumentType(CHAT_CHANNELS, listOf("all", "party", "guild", "officer", "coop", "skyblock"))).executes(NO_OP),
                ),
            )
        }
        for (alias in listOf("pc", "pchat", "gc", "gchat", "ac", "achat", "oc", "ochat", "shout", "r", "reply")) {
            dispatcher.register(lit(alias).then(arg("message", StringArgumentType.greedyString()).executes(NO_OP)))
        }
        for (alias in listOf("msg", "w", "tell")) {
            dispatcher.register(
                lit(alias).then(
                    arg("player", playerArg).executes(NO_OP).then(
                        arg("message", StringArgumentType.greedyString()).executes(NO_OP),
                    ),
                ),
            )
        }

        // Quick list shortcuts
        for (alias in listOf("pl", "fl", "gl")) {
            dispatcher.register(lit(alias).executes(NO_OP).then(arg("page", IntegerArgumentType.integer(1)).executes(NO_OP)))
        }

        // Lobby & game join commands
        for (alias in listOf("lobby", "l", "hub")) {
            dispatcher.register(
                lit(alias).executes(NO_OP).then(
                    arg("game", DynamicWordArgumentType { LOBBY_NAMES }).executes(NO_OP),
                ),
            )
        }
        dispatcher.register(
            lit("play").then(
                arg("game", DynamicWordArgumentType { PLAY_MODES }).executes(NO_OP),
            ),
        )
        dispatcher.register(
            lit("duel").then(
                arg("player", playerArg).executes(NO_OP).then(
                    arg("mode", DynamicWordArgumentType { DUEL_MODES }).executes(NO_OP),
                ),
            ),
        )
        dispatcher.register(
            lit("warp").executes(NO_OP).then(
                arg("destination", DynamicWordArgumentType { SKYBLOCK_WARPS }).executes(NO_OP),
            ),
        )

        // Ignore & report commands
        dispatcher.register(
            lit("ignore")
                .then(lit("add").then(arg("player", playerArg).executes(NO_OP)))
                .then(lit("remove").then(arg("player", playerArg).executes(NO_OP)))
                .then(lit("list").executes(NO_OP).then(arg("page", IntegerArgumentType.integer(1)).executes(NO_OP)))
                .then(arg("player", playerArg).executes(NO_OP)),
        )
        for (alias in listOf("report", "wdr", "watchdogreport", "cr", "chatreport")) {
            dispatcher.register(
                lit(alias).then(
                    arg("player", playerArg).executes(NO_OP).then(
                        arg("reason", StringArgumentType.greedyString()).executes(NO_OP),
                    ),
                ),
            )
        }

        // Player-targeted utility commands
        for (alias in listOf("boop", "visit", "profile", "spectate", "tip")) {
            dispatcher.register(lit(alias).executes(NO_OP).then(arg("player", playerArg).executes(NO_OP)))
        }

        // General Hypixel proxy & minigame shortcuts
        for (alias in listOf(
            "rejoin",
            "rej",
            "who",
            "whereami",
            "limbo",
            "stuck",
            "tipall",
            "status",
            "mystatus",
            "recentplayers",
            "settings",
            "booster",
            "delivery",
            "replay",
            "housing",
            "skyblock",
            "sb",
            "bedwars",
            "bw",
            "skywars",
            "sw",
            "pit",
            "arcade",
            "uhc",
            "nick",
            "stream",
            "gparty",
            "parkour",
            "fw",
            "zoo",
            "main",
            "locraw",
            "ah",
            "bz",
            "is",
            "craft",
            "ec",
            "pets",
            "wardrobe",
        )) {
            dispatcher.register(
                lit(alias).executes(NO_OP).then(arg("args", StringArgumentType.greedyString()).executes(NO_OP)),
            )
        }
    }
}
