package com.kingmod.core;

import java.util.*;
import java.util.function.BooleanSupplier;

/** Личные балансы, казна и защита от повторных выплат. */
public final class Economy {
    private final Map<UUID, Long> balances = new HashMap<>();
    private final Set<String> paidKeys = new HashSet<>();
    private long treasury;

    public long balance(UUID player) { return balances.getOrDefault(player, 0L); }
    public long treasury() { return treasury; }

    /** Начисляет награду один раз для каждого уникального ключа. */
    public boolean rewardOnce(String key, UUID player, long amount) {
        if (amount <= 0 || !paidKeys.add(key)) return false;
        balances.merge(player, amount, Long::sum);
        return true;
    }

    public void stipend(long amount, long cap) {
        if (treasury < cap) treasury = Math.min(cap, treasury + amount);
    }

    /** Деньги списываются только если товар действительно выдан. Цена уходит в казну. */
    public boolean purchase(UUID buyer, long price, BooleanSupplier deliver) {
        if (price <= 0 || balance(buyer) < price || !deliver.getAsBoolean()) return false;
        balances.merge(buyer, -price, Long::sum);
        treasury += price;
        return true;
    }

    public boolean payFromTreasury(UUID player, long amount) {
        if (amount <= 0 || treasury < amount) return false;
        treasury -= amount;
        balances.merge(player, amount, Long::sum);
        return true;
    }

    public boolean spendTreasury(long amount) {
        if (amount <= 0 || treasury < amount) return false;
        treasury -= amount;
        return true;
    }

    void settle(UUID player, long bet, long payout) {
        balances.merge(player, payout - bet, Long::sum);
    }

    /** Снимает монеты целиком или не снимает ничего. */
    boolean take(UUID player, long amount) {
        if (amount <= 0 || balance(player) < amount) return false;
        balances.merge(player, -amount, Long::sum);
        return true;
    }

    public void grant(UUID player, long amount) {
        if (amount > 0) balances.merge(player, amount, Long::sum);
    }

    void refundTreasury(long amount) { treasury += amount; }

    /** Штраф в казну. Баланс не уходит в минус; возвращает, сколько снято. */
    public long fine(UUID player, long amount) {
        long taken = Math.max(0, Math.min(amount, balance(player)));
        balances.merge(player, -taken, Long::sum);
        treasury += taken;
        return taken;
    }

    public Properties save() {
        Properties p = new Properties();
        p.setProperty("treasury", Long.toString(treasury));
        balances.forEach((id, v) -> p.setProperty("balance." + id, Long.toString(v)));
        paidKeys.forEach(k -> p.setProperty("paid." + k, "1"));
        return p;
    }

    public static Economy load(Properties p) {
        Economy e = new Economy();
        for (String name : p.stringPropertyNames()) {
            if (name.equals("treasury")) e.treasury = Long.parseLong(p.getProperty(name));
            else if (name.startsWith("balance."))
                e.balances.put(UUID.fromString(name.substring(8)), Long.parseLong(p.getProperty(name)));
            else if (name.startsWith("paid.")) e.paidKeys.add(name.substring(5));
        }
        return e;
    }
}
