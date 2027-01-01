package com.kingmod.core;

import java.util.*;

/** Король сохраняет титул до поражения в испытании или выхода с сервера. */
public final class Monarchy {
    public interface Listener {
        void onKingChanged(UUID previous, UUID current);
    }

    private final Set<UUID> online = new LinkedHashSet<>();
    private final Random random;
    private final Listener listener;
    private UUID king;
    private long reignId;

    public Monarchy(KingConfig config, Random random, long lastReignId, Listener listener) {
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

    /** Назначение нового короля после испытания или административной команды. */
    public boolean crown(UUID player) {
        if (!online.contains(player)) return false;
        UUID previous = king;
        king = player;
        if (!player.equals(previous)) {
            reignId++;
            listener.onKingChanged(previous, king);
        }
        return true;
    }

    /** Правление больше не ограничено временем. */
    public void tick() { }

    private void elect() {
        UUID previous = king;
        List<UUID> candidates = new ArrayList<>(online);
        king = candidates.isEmpty() ? null : candidates.get(random.nextInt(candidates.size()));
        if (!Objects.equals(previous, king)) {
            if (king != null) reignId++;
            listener.onKingChanged(previous, king);
        }
    }

    public Optional<UUID> king() { return Optional.ofNullable(king); }
    public boolean isKing(UUID player) { return player != null && player.equals(king); }
    public int secondsLeft() { return 0; }
    public long reignId() { return reignId; }
}
