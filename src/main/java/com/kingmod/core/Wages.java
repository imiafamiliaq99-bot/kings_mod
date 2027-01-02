package com.kingmod.core;

import java.util.*;

/** Повременная оплата: не больше заданного числа выплат за один расчётный период. */
public final class Wages {
    public enum Job {
        SERVANT, BODYGUARD, PORTER
    }

    private final Map<String, Integer> seconds = new HashMap<>();
    private final Economy economy;

    public Wages(Economy economy) { this.economy = economy; }

    /** Вызывается раз в секунду службы. Возвращает выплаченную сумму или 0. */
    public int second(Job job, UUID player, long period, int needed, int reward, int maxPayments) {
        int total = seconds.merge(job + "-" + period + "-" + player, 1, Integer::sum);
        if (total % needed != 0 || total / needed > maxPayments) return 0;
        String key = "wage-" + job + "-" + period + "-" + player + "-" + total / needed;
        return economy.rewardOnce(key, player, reward) ? reward : 0;
    }
}
