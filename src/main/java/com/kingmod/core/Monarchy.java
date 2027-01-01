package com.kingmod.core;

import java.util.*;

/** Кто король и сколько осталось до смены. Вызывается только из серверного потока. */
public final class Monarchy {
    /** Смена монарха. previous или current могут быть null. */
    public interface Listener {
        void onKingChanged(UUID previous, UUID current);
    }

    private final Set<UUID> online = new LinkedHashSet<>();
    private final Random random;
    private final int reignTicks;
    private final Listener listener;
    private UUID king;
    private int ticksLeft;
    private long reignId;

    public Monarchy(KingConfig config, Random random, long lastReignId, Listener listener) {
        this.reignTicks = config.reignSeconds() * 20;
        this.random = random;
        this.reignId = lastReignId;
        this.listener = listener;
    }

    public void join(UUID player) {
        online.add(player);
        if (king == null) elect();
    }

    public void leave(UUID player) {
        online.remove(player);
        if (player.equals(king)) elect();
    }

    /** Принудительное назначение (команда администратора). */
    public boolean crown(UUID player) {
        if (!online.contains(player)) return false;
        UUID previous = king;
        king = player;
        ticksLeft = reignTicks;
        if (!player.equals(previous)) {
            reignId++;
            listener.onKingChanged(previous, king);
        }
        return true;
    }

    public void tick() {
        if (king != null && --ticksLeft <= 0) elect();
    }

    private void elect() {
        UUID previous = king;
        List<UUID> candidates = new ArrayList<>(online);
        king = candidates.isEmpty() ? null : candidates.get(random.nextInt(candidates.size()));
        ticksLeft = king == null ? 0 : reignTicks;
        if (!Objects.equals(previous, king)) {
            if (king != null) reignId++;
            listener.onKingChanged(previous, king);
        }
    }

    public Optional<UUID> king() { return Optional.ofNullable(king); }
    public boolean isKing(UUID player) { return player != null && player.equals(king); }
    public int secondsLeft() { return (ticksLeft + 19) / 20; }
    public long reignId() { return reignId; }
}
