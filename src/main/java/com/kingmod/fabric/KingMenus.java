package com.kingmod.fabric;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

/** Единая точка входа в интерфейсы мода для каждого игрока. */
final class KingMenus {
    private KingMenus() {}

    static void open(ServerPlayer player, KingGame game) {
        List<Menus.Button> buttons = new ArrayList<>();
        buttons.add(new Menus.Button(Items.EMERALD, "Магазин", "Купить ресурсы и предметы",
                () -> game.shop().open(player)));
        buttons.add(new Menus.Button(Items.WRITABLE_BOOK, "Поручения", "Работа и задания",
                () -> game.quests().openJobs(player)));
        buttons.add(new Menus.Button(Items.GOLD_NUGGET, "Казино", "Монетка, кости и барабаны на МВ",
                () -> game.casino().open(player)));
        buttons.add(new Menus.Button(Items.GOLD_INGOT, "Ставки", "На идущее испытание за трон",
                () -> game.betting().openMenu(player)));
        if (!game.monarchy().isKing(player.getUUID())) {
            buttons.add(new Menus.Button(Items.TORCH, "Восстание", "Проголосовать против короля", () -> {
                game.uprising().vote(player);
                player.closeContainer();
            }));
            buttons.add(new Menus.Button(Items.GOLDEN_SWORD, "Вызвать короля", "Предложить королю испытание за трон",
                    () -> game.challenges().openGames(player)));
        }
        if (game.monarchy().isKing(player.getUUID())) {
            buttons.add(new Menus.Button(Items.IRON_BARS, "Королевский суд", "Назначить наказание",
                    () -> game.justice().open(player)));
            buttons.add(new Menus.Button(Items.CHEST, "Казна", "Распорядиться казной",
                    () -> game.shop().openTreasury(player)));
            buttons.add(new Menus.Button(Items.PAPER, "Назначить поручение", "Выбрать подданного",
                    () -> game.quests().openKingMenu(player)));
            buttons.add(new Menus.Button(Items.SHIELD, "Телохранитель", "Назначить или снять",
                    () -> openGuards(player, game)));
            buttons.add(new Menus.Button(Items.WRITABLE_BOOK, "Королевские указы",
                    "Запреты на мобов и добычу блоков", () -> game.decrees().open(player)));
            buttons.add(new Menus.Button(Items.COMPASS, "Власть над миром",
                    "Погода, природа, гвардия и события", () -> game.worldAuthority().open(player)));
        }
        Menus.open(player, "Королевское меню", buttons);
    }

    private static void openGuards(ServerPlayer king, KingGame game) {
        List<Menus.Button> buttons = new ArrayList<>();
        for (ServerPlayer p : game.server().getPlayerList().getPlayers()) {
            if (p == king) continue;
            buttons.add(new Menus.Button(Items.PLAYER_HEAD, p.getGameProfile().name(), "Назначить или снять",
                    () -> {
                        if (game.monarchy().isKing(king.getUUID())) game.abilities().toggleBodyguard(king, p);
                        king.closeContainer();
                    }));
        }
        Menus.open(king, "Телохранитель", buttons);
    }
}
