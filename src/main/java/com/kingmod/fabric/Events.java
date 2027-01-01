package com.kingmod.fabric;

import com.kingmod.core.Court.Role;
import com.kingmod.core.EventScheduler;
import com.kingmod.core.RoyalEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Мемные события и визуальные эффекты. */
final class Events {
    private final KingGame game;
    private final EventScheduler scheduler;
    private final Random random = new Random();
    private UUID fan;
    private boolean fanSneaked;
    private long instance = System.currentTimeMillis();
    private int now, fanReadyAt;

    Events(KingGame game, Properties config) {
        this.game = game;
        this.scheduler = new EventScheduler(game.config(), config, random);
    }

    String title() { return scheduler.active().map(e -> e.title).orElse(""); }
    int secondsLeft() { return scheduler.secondsLeft(); }

    boolean reversed(UUID player) {
        return scheduler.active().filter(e -> e == RoyalEvent.REVERSE).isPresent() && !game.monarchy().isKing(player);
    }

    void start(RoyalEvent e) {
        scheduler.start(e);
        run(e);
    }

    void tick(ServerPlayer king) {
        now++;
        if (king != null) scheduler.tick().ifPresent(this::run);
        if (king == null) return;
        var level = king.level();
        var active = scheduler.active().orElse(null);
        if (now % 10 == 0 && !king.isInvisible()) {
            level.sendParticles(ParticleTypes.END_ROD, king.getX(), king.getY() + 2.5, king.getZ(), 2, 0.25, 0.05, 0.25, 0);
        }
        if (active == RoyalEvent.LUCK && now % 4 == 0) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, king.getX(), king.getY() + 2.4, king.getZ(), 6, 0.6, 0.3, 0.6, 0);
        }
        if (active == RoyalEvent.FAN && fan != null) {
            ServerPlayer p = game.server().getPlayerList().getPlayer(fan);
            if (p == null) return;
            boolean sneak = p.isShiftKeyDown();
            if (sneak && !fanSneaked && now >= fanReadyAt && p.level() == level && p.distanceTo(king) <= 10) {
                fanReadyAt = now + 40;
                game.shop().firework(king);
            }
            fanSneaked = sneak;
        }
    }

    /** Всплеск при коронации. */
    static void coronation(ServerPlayer king) {
        king.level().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, king.getX(), king.getY() + 1.5, king.getZ(),
                60, 0.5, 0.8, 0.5, 0.3);
    }

    private void run(RoyalEvent event) {
        instance++;
        ServerPlayer king = game.king();
        if (king == null) return;
        List<ServerPlayer> all = new ArrayList<>(game.server().getPlayerList().getPlayers());
        List<ServerPlayer> subjects = new ArrayList<>(all);
        subjects.remove(king);
        var abilities = game.abilities();
        switch (event) {
            case CHICKENS -> game.shop().chickenRain(king);
            case REVERSE -> { /* клиент получает флаг вместе с данными интерфейса */ }
            case CIRCUS -> {
                Item[] hats = RoyalItems.HATS.toArray(Item[]::new);
                subjects.forEach(p -> abilities.dress(p.getUUID(), hats[random.nextInt(hats.length)], event.seconds));
            }
            case WEDDING -> {
                List<ServerPlayer> pair = new ArrayList<>(all);
                Collections.shuffle(pair, random);
                if (pair.size() >= 2) {
                    abilities.dress(pair.get(0).getUUID(), RoyalItems.VEIL, event.seconds);
                    abilities.dress(pair.get(1).getUUID(), RoyalItems.TOP_HAT, event.seconds);
                    pair.subList(0, 2).forEach(p -> p.level().sendParticles(ParticleTypes.HEART,
                            p.getX(), p.getY() + 2, p.getZ(), 12, 0.5, 0.4, 0.5, 0));
                }
            }
            case JUBILATION -> all.forEach(p -> p.getInventory().add(new ItemStack(Items.FIREWORK_ROCKET, 3)));
            case LUCK -> { /* частицы в tick */ }
            case ALL_SERVANTS -> subjects.forEach(p -> {
                if (!abilities.court().has(p.getUUID(), Role.SERVANT)) abilities.court().toggle(p.getUUID(), Role.SERVANT);
                if (p.getInventory().countItem(Items.LEAD) == 0) p.getInventory().add(new ItemStack(Items.LEAD));
            });
            case KING_SICK -> {
                king.addEffect(new MobEffectInstance(MobEffects.NAUSEA, event.seconds * 20, 0));
                king.addEffect(new MobEffectInstance(MobEffects.GLOWING, event.seconds * 20, 0));
                king.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, event.seconds * 20, 0));
            }
            case FAN -> {
                fan = subjects.isEmpty() ? null : subjects.get(random.nextInt(subjects.size())).getUUID();
                ServerPlayer p = fan == null ? null : game.server().getPlayerList().getPlayer(fan);
                if (p != null) Abilities.tell(p, "Вы королевский фанат: приседайте рядом с королём — будет салют!");
            }
        }
        for (ServerPlayer p : all) {
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(event.title)));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("Случайное событие")));
            Abilities.sound(p, SoundEvents.VILLAGER_CELEBRATE);
        }
        for (ServerPlayer p : subjects) {
            int reward = 5 + random.nextInt(16);
            if (game.economy().rewardOnce("event-" + instance + "-" + p.getUUID(), p.getUUID(), reward)) {
                Abilities.tell(p, "За участие в событии: +" + reward + " МВ");
            }
        }
    }
}
