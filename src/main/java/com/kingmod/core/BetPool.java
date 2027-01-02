package com.kingmod.core;

import java.util.*;

/** Ставки на испытание: проигравшие платят выигравшим, новые монеты не создаются. */
public final class BetPool {
    public static final int MIN_BET = 5, MAX_BET = 50;

    private record Bet(boolean onKing, int amount) {}

    private final Map<UUID, Bet> bets = new LinkedHashMap<>();
    private final Economy economy;

    public BetPool(Economy economy) { this.economy = economy; }

    /** Одна ставка на игрока. Деньги списываются сразу. */
    public boolean place(UUID player, boolean onKing, int amount) {
        if (amount < MIN_BET || amount > MAX_BET || bets.containsKey(player) || !economy.take(player, amount)) {
            return false;
        }
        bets.put(player, new Bet(onKing, amount));
        return true;
    }

    /** Возвращает, сколько получил каждый выигравший. Без выигравших все ставки возвращаются. */
    public Map<UUID, Long> settle(boolean kingWon) {
        long winning = total(kingWon), losing = total(!kingWon);
        if (winning == 0) {
            refund();
            return Map.of();
        }
        Map<UUID, Long> paid = new LinkedHashMap<>();
        bets.forEach((id, bet) -> {
            if (bet.onKing() != kingWon) return;
            long prize = bet.amount() + losing * bet.amount() / winning;
            economy.grant(id, prize);
            paid.put(id, prize);
        });
        bets.clear();
        return paid;
    }

    public void refund() {
        bets.forEach((id, bet) -> economy.grant(id, bet.amount()));
        bets.clear();
    }

    public long total(boolean onKing) {
        return bets.values().stream().filter(b -> b.onKing() == onKing).mapToLong(Bet::amount).sum();
    }

    /** Незакрытые ставки, чтобы не потерять их при сохранении. */
    public Map<UUID, Integer> stakes() {
        Map<UUID, Integer> out = new LinkedHashMap<>();
        bets.forEach((id, bet) -> out.put(id, bet.amount()));
        return out;
    }
}
