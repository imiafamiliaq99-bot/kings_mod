package com.kingmod.fabric;

import com.kingmod.core.Casino;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

final class CasinoMenu {
    private static final String[] SYMBOLS = {"Корона", "Курица", "Картофель", "Ведро", "Колокол"};
    private final KingGame game;
    private final Random random = new Random();
    private final Map<UUID, Integer> readyAt = new HashMap<>();
    private int now;

    CasinoMenu(KingGame game) { this.game = game; }

    void tick() { now++; }

    void open(ServerPlayer p) {
        Menus.open(p, "Казино: " + game.economy().balance(p.getUUID()) + " МВ", List.of(
                table(p, Casino.Game.COIN, Items.GOLD_NUGGET, "Монетка", "47% выиграть ×2"),
                table(p, Casino.Game.DICE, Items.QUARTZ, "Кости", "Сумма двух костей 9+ — ×3"),
                table(p, Casino.Game.SLOTS, Items.EMERALD, "Барабаны", "Три одинаковых ×10, пара возвращает ставку")));
    }

    private Menus.Button table(ServerPlayer p, Casino.Game type, Item icon, String name, String hint) {
        return new Menus.Button(icon, name, hint, () -> openBets(p, type, name));
    }

    private void openBets(ServerPlayer p, Casino.Game type, String name) {
        List<Menus.Button> buttons = new ArrayList<>();
        for (int bet : new int[] {5, 10, 25, 50}) {
            buttons.add(new Menus.Button(Items.GOLD_INGOT, "Ставка " + bet + " МВ",
                    "Баланс: " + game.economy().balance(p.getUUID()), () -> {
                play(p, type, bet);
                openBets(p, type, name);
            }));
        }
        Menus.open(p, name + ": " + game.economy().balance(p.getUUID()) + " МВ", buttons);
    }

    /** Возвращает выплату или -1, если ставка не принята. */
    int play(ServerPlayer p, Casino.Game type, int bet) {
        if (now < readyAt.getOrDefault(p.getUUID(), 0)) return -1;
        Casino.Result result = Casino.play(game.economy(), p.getUUID(), type, bet, random);
        if (result == null) {
            Abilities.tell(p, "Ставка не принята: не хватает монет");
            return -1;
        }
        readyAt.put(p.getUUID(), now + 20);
        int[] r = result.roll();
        String shown = switch (type) {
            case COIN -> result.payout() > 0 ? "Орёл" : "Решка";
            case DICE -> r[0] + " и " + r[1];
            case SLOTS -> SYMBOLS[r[0]] + " | " + SYMBOLS[r[1]] + " | " + SYMBOLS[r[2]];
        };
        Abilities.tell(p, shown + " — " + (result.payout() > bet ? "выигрыш " + result.payout() + " МВ"
                : result.payout() == bet ? "ставка вернулась" : "проигрыш"));
        if (result.payout() > bet) Abilities.sound(p, SoundEvents.VILLAGER_CELEBRATE);
        game.save();
        return result.payout();
    }
}
