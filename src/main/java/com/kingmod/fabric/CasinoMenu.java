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
        openBets(p, type, name, 5);
    }

    private void openBets(ServerPlayer p, Casino.Game type, String name, int selected) {
        int max = (int)Math.min(Casino.MAX_BET, game.economy().balance(p.getUUID()));
        int bet = Math.max(1, Math.min(selected, Math.max(1, max)));
        List<Menus.Button> buttons = new ArrayList<>();
        buttons.add(new Menus.Button(Items.REDSTONE, "−10", "Уменьшить ставку", () ->
                openBets(p, type, name, Math.max(1, bet - 10))));
        buttons.add(new Menus.Button(Items.REDSTONE, "−1", "Уменьшить ставку", () ->
                openBets(p, type, name, Math.max(1, bet - 1))));
        buttons.add(new Menus.Button(Items.GOLD_INGOT, "Ставка: " + bet + " МВ",
                "Максимум: " + max + " МВ", () -> openBets(p, type, name, bet)));
        buttons.add(new Menus.Button(Items.EMERALD, "+1", "Увеличить ставку", () ->
                openBets(p, type, name, Math.min(Casino.MAX_BET, bet + 1))));
        buttons.add(new Menus.Button(Items.EMERALD, "+10", "Увеличить ставку", () ->
                openBets(p, type, name, Math.min(Casino.MAX_BET, bet + 10))));
        buttons.add(new Menus.Button(Items.LIME_DYE, "Сделать ставку", "Поставить " + bet + " МВ", () -> {
            play(p, type, bet);
            openBets(p, type, name, bet);
        }));
        Menus.open(p, name + " — баланс " + game.economy().balance(p.getUUID()) + " МВ", buttons);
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
