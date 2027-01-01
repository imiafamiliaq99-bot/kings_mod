package com.kingmod.core;

import java.util.*;

/** Поручения, придуманные королём. Награда резервируется из казны сразу. */
public final class RoyalTasks {
    public static final int MAX_REWARD = 100;

    public static final class Task {
        public final String text;
        /** Идентификатор требуемого предмета или null для задания, которое принимает король. */
        public final String item;
        public final int count, reward;
        private int delivered, ticksLeft;

        private Task(String text, String item, int count, int reward, int seconds) {
            this.text = text;
            this.item = item;
            this.count = count;
            this.reward = reward;
            this.ticksLeft = seconds * 20;
        }

        public int delivered() { return delivered; }
        public int secondsLeft() { return (ticksLeft + 19) / 20; }
    }

    private final Map<UUID, Task> active = new HashMap<>();
    private final Economy economy;

    public RoyalTasks(Economy economy) { this.economy = economy; }

    public boolean create(UUID player, String text, String item, int count, int reward, int seconds) {
        if (active.containsKey(player) || count < 1 || reward < 0 || reward > MAX_REWARD) return false;
        if (reward > 0 && !economy.spendTreasury(reward)) return false;
        active.put(player, new Task(text, item, count, reward, seconds));
        return true;
    }

    /** Засчитывает предметы; возвращает, сколько из них принято. */
    public int deliver(UUID player, String item, int amount) {
        Task t = active.get(player);
        if (t == null || !item.equals(t.item) || amount <= 0) return 0;
        int taken = Math.min(amount, t.count - t.delivered);
        t.delivered += taken;
        if (t.delivered >= t.count) complete(player);
        return taken;
    }

    public boolean complete(UUID player) {
        Task t = active.remove(player);
        if (t == null) return false;
        economy.grant(player, t.reward);
        return true;
    }

    public boolean cancel(UUID player) {
        Task t = active.remove(player);
        if (t == null) return false;
        economy.refundTreasury(t.reward);
        return true;
    }

    /** Возвращает игроков, чьи поручения только что просрочены. */
    public List<UUID> tick() {
        List<UUID> expired = new ArrayList<>();
        active.forEach((id, t) -> { if (--t.ticksLeft <= 0) expired.add(id); });
        expired.forEach(this::cancel);
        return expired;
    }

    public Optional<Task> of(UUID player) { return Optional.ofNullable(active.get(player)); }

    public long reserved() { return active.values().stream().mapToLong(t -> t.reward).sum(); }
}
