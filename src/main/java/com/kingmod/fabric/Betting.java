package com.kingmod.fabric;

import com.kingmod.core.BetPool;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

/** Зрительские ставки на текущее испытание. */
final class Betting {
    private static final int WINDOW = 60 * 20;
    private final KingGame game;
    private final BetPool pool;
    private UUID challenger, king;
    private int ticksOpen;

    Betting(KingGame game) {
        this.game = game;
        this.pool = new BetPool(game.economy());
    }

    void open(UUID newChallenger, UUID newKing) {
        challenger = newChallenger;
        king = newKing;
        ticksOpen = WINDOW;
        broadcast("Делайте ставки! 60 секунд: /king bet king|challenger <5–50> или кнопка «Ставки»");
    }

    void tick() {
        if (ticksOpen > 0 && --ticksOpen == 0) broadcast("Ставки закрыты");
    }

    boolean place(ServerPlayer p, String side, int amount) {
        UUID id = p.getUUID();
        String refusal = null;
        if (challenger == null || ticksOpen <= 0) refusal = "Сейчас ставки не принимаются";
        else if (id.equals(challenger) || id.equals(king)) refusal = "Участники испытания не делают ставок";
        else if (!side.equals("king") && !side.equals("challenger")) refusal = "Укажите king или challenger";
        else if (!pool.place(id, side.equals("king"), amount)) {
            refusal = "Ставка не принята: 5–50 МВ, одна на испытание, и монет должно хватать";
        }
        if (refusal != null) {
            Abilities.tell(p, refusal);
            return false;
        }
        broadcast(p.getGameProfile().name() + " ставит " + amount + " МВ на "
                + (side.equals("king") ? "короля" : "претендента"));
        game.save();
        return true;
    }

    void openMenu(ServerPlayer p) {
        if (challenger == null || ticksOpen <= 0) {
            Abilities.tell(p, "Сейчас ставки не принимаются");
            return;
        }
        var buttons = new java.util.ArrayList<Menus.Button>();
        for (String side : new String[] {"king", "challenger"}) {
            for (int amount : new int[] {5, 10, 25, 50}) {
                buttons.add(new Menus.Button(side.equals("king") ? Items.GOLD_INGOT : Items.IRON_INGOT,
                        (side.equals("king") ? "На короля: " : "На претендента: ") + amount + " МВ",
                        "Выигравшие делят ставки проигравших", () -> {
                    place(p, side, amount);
                    p.closeContainer();
                }));
            }
        }
        Menus.open(p, "Ставки на испытание", buttons);
    }

    /** kingWon == null: ничья или отмена, все ставки возвращаются. */
    void close(Boolean kingWon) {
        if (challenger == null) return;
        challenger = null;
        king = null;
        ticksOpen = 0;
        if (kingWon == null) {
            if (!pool.stakes().isEmpty()) broadcast("Ставки возвращены");
            pool.refund();
        } else {
            pool.settle(kingWon).forEach((id, prize) -> {
                ServerPlayer p = game.server().getPlayerList().getPlayer(id);
                if (p != null) Abilities.tell(p, "Ваша ставка выиграла: +" + prize + " МВ");
            });
        }
        game.save();
    }

    java.util.Map<UUID, Integer> stakes() { return pool.stakes(); }

    private void broadcast(String text) {
        game.server().getPlayerList().getPlayers().forEach(p -> Abilities.tell(p, text));
    }
}
