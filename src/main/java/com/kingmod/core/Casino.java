package com.kingmod.core;

import java.util.Random;
import java.util.UUID;

/** Казино на игровые монеты. Все игры в среднем возвращают меньше ставки, поэтому фармить нельзя. */
public final class Casino {
    public enum Game { COIN, DICE, SLOTS }

    /** payout — сколько вернулось игроку (0 при проигрыше), roll — выпавшие числа. */
    public record Result(int payout, int[] roll) {}

    public static final int MAX_BET = 50;

    private Casino() {}

    /** Возвращает null, если ставка недопустима или денег не хватает. */
    public static Result play(Economy economy, UUID player, Game game, int bet, Random random) {
        if (bet <= 0 || bet > MAX_BET || economy.balance(player) < bet) return null;
        int[] roll;
        int payout;
        switch (game) {
            case COIN -> {
                roll = new int[] {random.nextInt(100)};
                payout = roll[0] < 47 ? bet * 2 : 0;
            }
            case DICE -> {
                roll = new int[] {random.nextInt(6) + 1, random.nextInt(6) + 1};
                payout = roll[0] + roll[1] >= 9 ? bet * 3 : 0;
            }
            default -> {
                roll = new int[] {random.nextInt(5), random.nextInt(5), random.nextInt(5)};
                boolean three = roll[0] == roll[1] && roll[1] == roll[2];
                boolean two = roll[0] == roll[1] || roll[1] == roll[2] || roll[0] == roll[2];
                payout = three ? bet * 10 : two ? bet : 0;
            }
        }
        economy.settle(player, bet, payout);
        return new Result(payout, roll);
    }
}
