package com.kingmod.core;

import java.util.*;

/** Поручения живут по своему таймеру и переживают смену короля. */
public final class QuestBoard {
    public static final class Quest {
        public final long id;
        public final QuestType type;
        public final UUID player;
        private int progress, ticksLeft;

        private Quest(long id, QuestType type, UUID player) {
            this.id = id;
            this.type = type;
            this.player = player;
            this.ticksLeft = type.limitSeconds * 20;
        }

        public int progress() { return progress; }
        public int secondsLeft() { return (ticksLeft + 19) / 20; }
    }

    private final Map<UUID, Quest> active = new HashMap<>();
    private final Economy economy;

    public QuestBoard(Economy economy) { this.economy = economy; }

    /** У игрока может быть только одно активное поручение. id уникален в пределах мира. */
    public boolean assign(long id, QuestType type, UUID player) {
        return active.putIfAbsent(player, new Quest(id, type, player)) == null;
    }

    /** Возвращает true, если поручение выполнено именно этим вызовом. */
    public boolean progress(UUID player, QuestType type, int amount) {
        Quest q = active.get(player);
        if (q == null || q.type != type || amount <= 0) return false;
        q.progress = Math.min(type.goal, q.progress + amount);
        if (q.progress < type.goal) return false;
        active.remove(player);
        return economy.rewardOnce("quest-" + q.id, player, type.reward);
    }

    public void tick() {
        active.values().removeIf(q -> --q.ticksLeft <= 0);
    }

    public Optional<Quest> of(UUID player) { return Optional.ofNullable(active.get(player)); }
}
