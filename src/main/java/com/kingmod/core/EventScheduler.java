package com.kingmod.core;

import java.util.*;

/** Случайные события: не более одного одновременно, вероятности берутся из конфига. */
public final class EventScheduler {
    private final KingConfig config;
    private final Random random;
    private final Map<RoyalEvent, Integer> weights = new EnumMap<>(RoyalEvent.class);
    private RoyalEvent active;
    private int ticksLeft, wait;

    public EventScheduler(KingConfig config, Properties properties, Random random) {
        this.config = config;
        this.random = random;
        for (RoyalEvent e : RoyalEvent.values()) {
            int weight = 10;
            try {
                weight = Math.max(0, Integer.parseInt(properties.getProperty(key(e), "10").trim()));
            } catch (NumberFormatException ignored) {
                // остаётся значение по умолчанию
            }
            weights.put(e, weight);
        }
    }

    public static String key(RoyalEvent e) { return "event." + e.name().toLowerCase(Locale.ROOT); }

    /** Возвращает событие, если оно началось на этом тике. */
    public Optional<RoyalEvent> tick() {
        if (active != null) {
            if (--ticksLeft <= 0) active = null;
            return Optional.empty();
        }
        if (++wait < config.eventIntervalSeconds() * 20) return Optional.empty();
        wait = 0;
        if (random.nextDouble() >= config.eventChance()) return Optional.empty();
        int total = weights.values().stream().mapToInt(Integer::intValue).sum();
        if (total <= 0) return Optional.empty();
        int pick = random.nextInt(total);
        for (var entry : weights.entrySet()) {
            pick -= entry.getValue();
            if (pick < 0) {
                start(entry.getKey());
                return Optional.of(entry.getKey());
            }
        }
        return Optional.empty();
    }

    public void start(RoyalEvent e) {
        active = e;
        ticksLeft = e.seconds * 20;
        wait = 0;
    }

    public Optional<RoyalEvent> active() { return Optional.ofNullable(active); }
    public int secondsLeft() { return active == null ? 0 : (ticksLeft + 19) / 20; }
}
