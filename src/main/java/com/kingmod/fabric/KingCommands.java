package com.kingmod.fabric;

import com.kingmod.core.RoyalEvent;
import java.util.Locale;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

final class KingCommands {
    private KingCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> dispatcher, Supplier<KingGame> games) {
        dispatcher.register(Commands.literal("king")
                .executes(c -> {
                    KingGame game = games.get();
                    ServerPlayer king = game.king();
                    c.getSource().sendSystemMessage(Component.literal("Король: "
                            + (king == null ? "—" : king.getGameProfile().name()) + ", правление бессрочное. Казна: " + game.economy().treasury() + " МВ"));
                    return 1;
                })
                .then(player("shop", games, (game, p) -> game.shop().open(p)))
                .then(player("jobs", games, (game, p) -> game.quests().openJobs(p)))
                .then(player("quests", games, (game, p) -> game.quests().describe(p)))
                .then(player("treasury", games, (game, p) -> game.shop().openTreasury(p)))
                .then(player("quest", games, (game, p) -> {
                    if (game.monarchy().isKing(p.getUUID())) game.quests().openKingMenu(p);
                    else Abilities.tell(p, "Поручения назначает только король");
                }))
                .then(player("revolt", games, (game, p) -> game.uprising().vote(p)))
                .then(Commands.literal("bet")
                        .then(Commands.argument("side", StringArgumentType.word())
                                .suggests((c, b) -> { b.suggest("king"); b.suggest("challenger"); return b.buildFuture(); })
                                .then(Commands.argument("amount", IntegerArgumentType.integer(5, 50)).executes(c -> {
                                    games.get().betting().place(c.getSource().getPlayerOrException(),
                                            StringArgumentType.getString(c, "side"),
                                            IntegerArgumentType.getInteger(c, "amount"));
                                    return 1;
                                }))))
                .then(player("casino", games, (game, p) -> game.casino().open(p)))
                .then(player("judge", games, (game, p) -> game.justice().open(p)))
                .then(player("challenge", games, (game, p) -> game.challenges().openGames(p)))
                .then(Commands.literal("demandbow").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    games.get().justice().demandBow(c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player"));
                    return 1;
                })))
                .then(Commands.literal("match")
                        .executes(c -> { games.get().challenges().status(c.getSource().getPlayerOrException()); return 1; })
                        .then(Commands.literal("status").executes(c -> {
                            games.get().challenges().status(c.getSource().getPlayerOrException());
                            return 1;
                        }))
                        .then(Commands.literal("move")
                                .then(Commands.argument("from", StringArgumentType.word())
                                        .then(Commands.argument("to", StringArgumentType.word()).executes(c -> {
                                            games.get().challenges().move(c.getSource().getPlayerOrException(),
                                                    StringArgumentType.getString(c, "from"),
                                                    StringArgumentType.getString(c, "to"));
                                            return 1;
                                        }))))
                        .then(Commands.literal("roll").executes(c -> {
                            games.get().challenges().roll(c.getSource().getPlayerOrException());
                            return 1;
                        }))
                        .then(Commands.literal("pass").executes(c -> {
                            games.get().challenges().pass(c.getSource().getPlayerOrException());
                            return 1;
                        }))
                        .then(Commands.literal("answer")
                                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(c -> {
                                    games.get().challenges().answer(c.getSource().getPlayerOrException(),
                                            StringArgumentType.getString(c, "text"));
                                    return 1;
                                })))
                        .then(Commands.literal("hit").executes(c -> {
                            games.get().challenges().hit(c.getSource().getPlayerOrException());
                            return 1;
                        }))
                        .then(Commands.literal("point")
                                .then(Commands.argument("side", StringArgumentType.word())
                                        .suggests((c, b) -> { b.suggest("challenger"); b.suggest("king"); return b.buildFuture(); })
                                        .executes(c -> {
                                            games.get().challenges().point(c.getSource().getPlayerOrException(),
                                                    StringArgumentType.getString(c, "side"));
                                            return 1;
                                        }))))
                .then(Commands.literal("world").executes(c -> {
                    games.get().worldAuthority().open(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("summon")
                        .then(Commands.argument("entity_id", StringArgumentType.word())
                                .executes(c -> games.get().worldAuthority().summon(
                                        c.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(c, "entity_id"), 1) ? 1 : 0)
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 10))
                                        .executes(c -> games.get().worldAuthority().summon(
                                                c.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(c, "entity_id"),
                                                IntegerArgumentType.getInteger(c, "count")) ? 1 : 0))))
                .then(Commands.literal("law")
                        .executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            games.get().decrees().open(p);
                            return 1;
                        })
                        .then(Commands.literal("list").executes(c -> {
                            games.get().decrees().list(c.getSource().getPlayerOrException());
                            return 1;
                        }))
                        .then(Commands.literal("kill").then(Commands.argument("entity_id", StringArgumentType.word())
                                .executes(c -> games.get().decrees().toggleFromCommand(
                                        c.getSource().getPlayerOrException(), "kill",
                                        StringArgumentType.getString(c, "entity_id")) ? 1 : 0)))
                        .then(Commands.literal("spawn").then(Commands.argument("entity_id", StringArgumentType.word())
                                .executes(c -> games.get().decrees().toggleFromCommand(
                                        c.getSource().getPlayerOrException(), "spawn",
                                        StringArgumentType.getString(c, "entity_id")) ? 1 : 0)))
                        .then(Commands.literal("break").then(Commands.argument("block_id", StringArgumentType.word())
                                .executes(c -> games.get().decrees().toggleFromCommand(
                                        c.getSource().getPlayerOrException(), "break",
                                        StringArgumentType.getString(c, "block_id")) ? 1 : 0))))
                .then(Commands.literal("task").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("reward", IntegerArgumentType.integer(0, 100))
                                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(c -> {
                                    games.get().custom().text(c.getSource().getPlayerOrException(),
                                            EntityArgument.getPlayer(c, "player"),
                                            IntegerArgumentType.getInteger(c, "reward"),
                                            StringArgumentType.getString(c, "text"));
                                    return 1;
                                })))))
                .then(Commands.literal("need").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 640))
                                .then(Commands.argument("reward", IntegerArgumentType.integer(0, 100)).executes(c -> {
                                    games.get().custom().need(c.getSource().getPlayerOrException(),
                                            EntityArgument.getPlayer(c, "player"),
                                            IntegerArgumentType.getInteger(c, "count"),
                                            IntegerArgumentType.getInteger(c, "reward"));
                                    return 1;
                                })))))
                .then(Commands.literal("done").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    games.get().custom().done(c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player"));
                    return 1;
                })))
                .then(Commands.literal("cancel").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                    games.get().custom().cancel(c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player"));
                    return 1;
                })))
                .then(Commands.literal("money").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 100000)).executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            int amount = IntegerArgumentType.getInteger(c, "amount");
                            games.get().economy().grant(p.getUUID(), amount);
                            games.get().economy().stipend(amount, games.get().economy().treasury() + amount);
                            Abilities.tell(p, "Тестовые деньги: +" + amount + " МВ вам и в казну");
                            return 1;
                        })))
                .then(Commands.literal("announce").then(Commands.argument("text", StringArgumentType.greedyString())
                        .executes(c -> {
                            games.get().shop().announce(c.getSource().getPlayerOrException(),
                                    StringArgumentType.getString(c, "text"));
                            return 1;
                        })))
                .then(Commands.literal("event").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    for (RoyalEvent e : RoyalEvent.values()) b.suggest(e.name().toLowerCase(Locale.ROOT));
                                    return b.buildFuture();
                                })
                                .executes(c -> {
                                    String name = StringArgumentType.getString(c, "name");
                                    for (RoyalEvent e : RoyalEvent.values()) {
                                        if (e.name().equalsIgnoreCase(name)) {
                                            games.get().events().start(e);
                                            return 1;
                                        }
                                    }
                                    c.getSource().sendSystemMessage(Component.literal("Нет такого события"));
                                    return 0;
                                })))
                .then(Commands.literal("set").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                            games.get().monarchy().crown(EntityArgument.getPlayer(c, "player").getUUID());
                            return 1;
                        })))
                .then(Commands.literal("human").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            games.get().spawnHuman(p.level(), p.getX() + 2, p.getY(), p.getZ());
                            return 1;
                        })
                        .then(human("revolt", games, (game, h) -> game.uprising().vote(h)))
                        .then(human("remove", games, (game, h) -> game.removeHuman()))
                        .then(human("bow", games, (game, h) -> h.bow()))
                        .then(human("king", games, (game, h) -> game.monarchy().crown(h.getUUID())))
                        .then(human("cook", games, (game, h) ->
                                game.quests().takeJob(h, com.kingmod.core.Court.Role.COOK, "Личный повар")))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> player(
            String name, Supplier<KingGame> games, BiConsumer<KingGame, ServerPlayer> action) {
        return Commands.literal(name).executes(c -> {
            action.accept(games.get(), c.getSource().getPlayerOrException());
            return 1;
        });
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> human(
            String name, Supplier<KingGame> games, BiConsumer<KingGame, Human> action) {
        return Commands.literal(name).executes(c -> {
            Human h = games.get().human();
            if (h == null) {
                c.getSource().sendSystemMessage(Component.literal("Сначала создайте Человека: /king human"));
                return 0;
            }
            action.accept(games.get(), h);
            return 1;
        });
    }
}
