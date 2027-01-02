package com.kingmod.fabric;

import com.kingmod.core.Court;
import com.kingmod.core.Court.Role;
import com.kingmod.core.Economy;
import com.kingmod.core.KingConfig;
import com.kingmod.core.Wages;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;

/** Королевские способности. Всё состояние живёт на сервере и сбрасывается при смене короля. */
final class Abilities {
    private static final int CARROT_TICKS = 15 * 20;
    private static final int HAT_TICKS = 20 * 20;
    private static final int RIDE_TICKS = 20 * 20;
    private static final int SERVANT_TICKS = 60 * 20;
    private static final int RINGER_TICKS = 30 * 20;
    private static final int JESTER_TICKS = 30 * 20;
    private static final int JUMPER_TICKS = 20 * 20;
    /** Повторить помеху на том же игроке можно не раньше чем через это время. */
    private static final int TARGET_COOLDOWN = 20 * 20;
    private static final double ITEM_RANGE = 12;

    private record Hat(Item item, int until) {}
    private record Ride(UUID rider, UUID mount, int until) {}

    private final MinecraftServer server;
    private final KingConfig config;
    private final Court court = new Court();
    private final Wages wages;
    private final Random random = new Random();
    private final Map<UUID, Integer> following = new HashMap<>();
    private final Map<UUID, Integer> greeted = new HashMap<>();
    private final Map<UUID, Integer> bowDeadlines = new HashMap<>();
    private final Set<UUID> bowedForOrder = new java.util.HashSet<>();
    private final Map<UUID, Boolean> sneaking = new HashMap<>();
    private final Map<UUID, Hat> hats = new HashMap<>();
    private record Title(String text, int until) {}
    private final Map<UUID, Title> titles = new HashMap<>();
    private record Timed(UUID player, Role role) {}
    private final Map<Timed, Integer> timedRoles = new HashMap<>();
    private final Map<String, Integer> targetCooldowns = new HashMap<>();
    /** Эффекты, наложенные предметами короля: их снимаем при смене власти. */
    private final Map<UUID, Set<Holder<MobEffect>>> cursed = new HashMap<>();
    private final Economy economy;
    private Ride ride;
    private UUID pendingMount;
    private int pendingUntil;
    private int now, nextUse, nextBell, nextHorn;

    Abilities(MinecraftServer server, KingConfig config, Economy economy) {
        this.server = server;
        this.config = config;
        this.economy = economy;
        this.wages = new Wages(economy);
    }

    /** Действие регалией по игроку. */
    void use(ServerPlayer king, ServerPlayer target, Item item) {
        if (king == target || target.isSpectator() || now < nextUse || blockedByUprising(king)) return;
        nextUse = now + 10;
        UUID id = target.getUUID();
        boolean shift = king.isShiftKeyDown();
        if (item == RoyalItems.LEASH) {
            if (shift) {
                pendingMount = id;
                pendingUntil = now + 5 * 20;
                tell(king, "Отпустите Shift, чтобы сесть");
                return;
            }
            if (court.has(id, Role.SERVANT)) {
                endRole(target, Role.SERVANT);
                lift(target, MobEffects.SLOWNESS, MobEffects.WEAKNESS, MobEffects.MINING_FATIGUE);
                tell(target, "поводок снят");
            } else {
                if (!ready(king, target, "leash")) return;
                appoint(target, Role.SERVANT, SERVANT_TICKS);
                curse(target, MobEffects.SLOWNESS, SERVANT_TICKS, 1);
                curse(target, MobEffects.WEAKNESS, SERVANT_TICKS, 1);
                curse(target, MobEffects.MINING_FATIGUE, SERVANT_TICKS, 1);
                tell(target, "Вы на поводке! Минуту вы слуга: слабость, медлительность и не отойти от короля");
            }
        } else if (item == RoyalItems.BELL) {
            if (shift) {
                if (court.has(id, Role.JESTER)) {
                    endRole(target, Role.JESTER);
                    lift(target, MobEffects.WEAKNESS);
                    tell(target, "вы больше не шут");
                } else {
                    if (!ready(king, target, "jester")) return;
                    appoint(target, Role.JESTER, JESTER_TICKS);
                    curse(target, MobEffects.WEAKNESS, JESTER_TICKS, 1);
                    tell(target, "Вы дворцовый шут: полминуты вас будет крутить и подбрасывать");
                }
            } else {
                if (!ready(king, target, "bell")) return;
                appoint(target, Role.BELL_RINGER, RINGER_TICKS);
                stun(target, 10 * 20);
                tell(target, "Колокол гремит прямо в голове! Вы оглушены на 10 секунд");
            }
        } else if (item == RoyalItems.ROD) {
            if (shift) {
                if (court.has(id, Role.JUMPER)) {
                    endRole(target, Role.JUMPER);
                    tell(target, "можно больше не прыгать");
                } else {
                    if (!ready(king, target, "jumper")) return;
                    appoint(target, Role.JUMPER, JUMPER_TICKS);
                    tell(target, "Приговор: прыгать 20 секунд без остановки!");
                }
            } else {
                if (!ready(king, target, "rod")) return;
                verdict(king, target);
            }
        } else if (item == RoyalItems.CARROT) {
            if (!ready(king, target, "carrot")) return;
            following.put(id, now + CARROT_TICKS);
            curse(target, MobEffects.GLOWING, CARROT_TICKS, 0);
            curse(target, MobEffects.WEAKNESS, CARROT_TICKS, 1);
            tell(target, "Морковка власти! 15 секунд вы идёте за королём и не сводите с него глаз");
        } else {
            return;
        }
        sound(target, SoundEvents.SLIME_JUMP);
        king.sendSystemMessage(Component.literal("Исполнено: " + target.getGameProfile().name()));
    }

    /** Действие регалией в воздух. */
    void useInAir(ServerPlayer king, Item item) {
        if (blockedByUprising(king)) return;
        if (item == RoyalItems.BELL && now >= nextBell) {
            nextBell = now + 20 * 20;
            sound(king, SoundEvents.BELL_BLOCK);
            List<ServerPlayer> hit = around(king);
            for (ServerPlayer p : hit) {
                stun(p, 7 * 20);
                sound(p, SoundEvents.BELL_BLOCK);
                tell(p, "Королевский набат оглушил вас!");
            }
            tell(king, "Набат: оглушены игроки — " + hit.size());
        } else if (item == RoyalItems.HORN && now >= nextHorn) {
            nextHorn = now + 45 * 20;
            sound(king, SoundEvents.RAID_HORN.value());
            List<ServerPlayer> hit = around(king);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p == king || p.isSpectator()) continue;
                UUID id = p.getUUID();
                bowDeadlines.put(id, now + 5 * 20);
                bowedForOrder.remove(id);
                if (hit.contains(p)) {
                    p.stopRiding();
                    knockback(king, p, 1.2, 0.5);
                    curse(p, MobEffects.SLOWNESS, 5 * 20, 3);
                    curse(p, MobEffects.DARKNESS, 5 * 20, 0);
                    KingMod.game().justice().kneel(p, 5);
                    bowedForOrder.add(id);
                    tell(p, "Рог величия сбил вас с ног: 5 секунд на коленях!");
                } else {
                    tell(p, "Приказ короля: поклонитесь (Shift)! Проверка через 5 секунд.");
                }
            }
        }
    }

    /** Телохранитель назначается из меню и остаётся до отмены. */
    void toggleBodyguard(ServerPlayer king, ServerPlayer target) {
        boolean on = court.toggle(target.getUUID(), Role.BODYGUARD);
        tell(target, on ? "вы личный телохранитель короля" : "вы больше не телохранитель");
        tell(king, target.getGameProfile().name() + (on ? " теперь телохранитель" : " больше не телохранитель"));
        labels();
    }

    private boolean blockedByUprising(ServerPlayer king) {
        if (!KingMod.game().uprising().active()) return false;
        tell(king, "Во время восстания королевские предметы не действуют");
        return true;
    }

    private boolean ready(ServerPlayer king, ServerPlayer target, String action) {
        String key = action + ":" + target.getUUID();
        int until = targetCooldowns.getOrDefault(key, 0);
        if (now < until) {
            tell(king, "На этом игроке повторить можно через " + ((until - now + 19) / 20) + " с");
            return false;
        }
        targetCooldowns.put(key, now + TARGET_COOLDOWN);
        return true;
    }

    private void appoint(ServerPlayer target, Role role, int ticks) {
        if (!court.has(target.getUUID(), role)) court.toggle(target.getUUID(), role);
        timedRoles.put(new Timed(target.getUUID(), role), now + ticks);
    }

    private void endRole(ServerPlayer target, Role role) {
        endRole(target.getUUID(), role);
    }

    private void endRole(UUID id, Role role) {
        if (court.has(id, role)) court.toggle(id, role);
        timedRoles.remove(new Timed(id, role));
    }

    private void curse(ServerPlayer p, Holder<MobEffect> effect, int ticks, int level) {
        p.addEffect(new MobEffectInstance(effect, ticks, level));
        cursed.computeIfAbsent(p.getUUID(), k -> new java.util.HashSet<>()).add(effect);
    }

    @SafeVarargs
    private void lift(ServerPlayer p, Holder<MobEffect>... effects) {
        for (Holder<MobEffect> effect : effects) p.removeEffect(effect);
    }

    private void liftAll(ServerPlayer p) {
        Set<Holder<MobEffect>> effects = cursed.remove(p.getUUID());
        if (effects != null) effects.forEach(p::removeEffect);
    }

    private void stun(ServerPlayer p, int ticks) {
        curse(p, MobEffects.NAUSEA, ticks, 0);
        curse(p, MobEffects.DARKNESS, ticks, 0);
        curse(p, MobEffects.SLOWNESS, ticks, 3);
        curse(p, MobEffects.MINING_FATIGUE, ticks, 2);
    }

    private List<ServerPlayer> around(ServerPlayer king) {
        return server.getPlayerList().getPlayers().stream()
                .filter(p -> p != king && p.isAlive() && !p.isSpectator() && p.level() == king.level()
                        && p.distanceTo(king) <= ITEM_RANGE)
                .toList();
    }

    private static void knockback(ServerPlayer from, ServerPlayer p, double force, double up) {
        Vec3 away = new Vec3(p.getX() - from.getX(), 0, p.getZ() - from.getZ());
        if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
        away = away.normalize();
        push(p, new Vec3(away.x * force, up, away.z * force));
    }

    /** Жезл правосудия: отбрасывает, ослепляет и, если голова свободна, надевает позорный убор. */
    private void verdict(ServerPlayer king, ServerPlayer target) {
        if (target.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()) {
            Item[] choices = {RoyalItems.JOKE_BUCKET, RoyalItems.JOKE_PUMPKIN, RoyalItems.JOKE_POT};
            hats.put(target.getUUID(), new Hat(choices[random.nextInt(choices.length)], now + HAT_TICKS));
        }
        target.stopRiding();
        knockback(king, target, 1.5, 0.65);
        curse(target, MobEffects.BLINDNESS, 5 * 20, 0);
        curse(target, MobEffects.SLOWNESS, 8 * 20, 2);
        tell(target, "Приговор жезла: вы отлетаете, слепнете и еле волочите ноги!");
    }

    private void startRide(ServerPlayer king, ServerPlayer mount) {
        if (ride != null || mount.isPassenger() || mount.isVehicle() || king.isPassenger()) return;
        ride = new Ride(king.getUUID(), mount.getUUID(), now + RIDE_TICKS);
        RideRules.allow(king, mount);
        boolean ok = king.startRiding(mount, true, true);
        RideRules.clear();
        if (!ok) {
            ride = null;
            return;
        }
        mount.connection.send(new ClientboundSetPassengersPacket(mount));
        tell(mount, "Вы королевский транспорт!");
        tell(king, "Слезть: Shift. Поездка длится 20 секунд");
    }

    private void stopRide() {
        if (ride == null) return;
        ServerPlayer rider = server.getPlayerList().getPlayer(ride.rider());
        ServerPlayer mount = server.getPlayerList().getPlayer(ride.mount());
        ride = null;
        if (rider != null) rider.stopRiding();
        if (mount != null) mount.connection.send(new ClientboundSetPassengersPacket(mount));
    }

    Item hatFor(UUID player) {
        if (court.has(player, Role.JESTER)) return RoyalItems.JESTER_CAP;
        Hat hat = hats.get(player);
        return hat == null ? null : hat.item();
    }

    void tick(ServerPlayer king, long period) {
        now++;
        following.values().removeIf(until -> until <= now);
        var expired = timedRoles.entrySet().stream().filter(e -> e.getValue() <= now).map(Map.Entry::getKey).toList();
        for (Timed timed : expired) {
            endRole(timed.player(), timed.role());
            ServerPlayer p = server.getPlayerList().getPlayer(timed.player());
            if (p != null) tell(p, "Королевская повинность окончена");
        }
        hats.values().removeIf(h -> h.until() <= now);
        if (pendingMount != null) {
            ServerPlayer mount = server.getPlayerList().getPlayer(pendingMount);
            if (king == null || mount == null || now >= pendingUntil) {
                pendingMount = null;
            } else if (!king.isShiftKeyDown()) {
                pendingMount = null;
                if (king.level() == mount.level() && king.distanceTo(mount) <= 5) startRide(king, mount);
            }
        }
        if (ride != null) {
            ServerPlayer rider = server.getPlayerList().getPlayer(ride.rider());
            ServerPlayer mount = server.getPlayerList().getPlayer(ride.mount());
            if (rider == null || mount == null || rider.getVehicle() != mount || now >= ride.until()) stopRide();
        }
        Iterator<Map.Entry<UUID, Integer>> bowIterator = bowDeadlines.entrySet().iterator();
        while (bowIterator.hasNext()) {
            var order = bowIterator.next();
            ServerPlayer target = server.getPlayerList().getPlayer(order.getKey());
            if (target == null || !target.isAlive()) {
                bowedForOrder.remove(order.getKey());
                bowIterator.remove();
                continue;
            }
            if (target.isShiftKeyDown()) bowedForOrder.add(order.getKey());
            if (now >= order.getValue()) {
                if (!bowedForOrder.contains(order.getKey()) && king != null) {
                    tell(target, "Вы не поклонились королю. Назначено взыскание.");
                    KingMod.game().justice().automaticBowFailure(target);
                } else if (bowedForOrder.contains(order.getKey())) {
                    tell(target, "Поклон принят. Приказ выполнен.");
                }
                bowedForOrder.remove(order.getKey());
                bowIterator.remove();
            }
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isAlive() || p.isSpectator()) continue;
            UUID id = p.getUUID();
            boolean shift = p.isShiftKeyDown();
            Boolean before = sneaking.put(id, shift);
            if (shift && (before == null || !before)) {
                if (court.has(id, Role.BELL_RINGER)) sound(p, SoundEvents.BELL_BLOCK);
                if (court.has(id, Role.JESTER)) sound(p, SoundEvents.VILLAGER_CELEBRATE);
            }
            if (court.has(id, Role.JUMPER) && now % 15 == 0 && p.onGround() && !p.isVehicle()) {
                push(p, new Vec3(0, 0.65, 0));
            }
            if (court.has(id, Role.JESTER) && now % 40 == 0) {
                // Шута крутит: взгляд уводит в случайную сторону и слегка подбрасывает.
                double angle = random.nextDouble() * Math.PI * 2;
                p.lookAt(EntityAnchorArgument.Anchor.EYES,
                        p.getEyePosition().add(Math.cos(angle), random.nextDouble() - 0.5, Math.sin(angle)));
                if (p.onGround()) push(p, new Vec3(Math.cos(angle) * 0.35, 0.4, Math.sin(angle) * 0.35));
                sound(p, SoundEvents.VILLAGER_CELEBRATE);
            }
            if (king == null || p == king) continue;
            boolean servant = court.has(id, Role.SERVANT);
            if ((servant || following.containsKey(id)) && now % 5 == 0 && (ride == null || !ride.mount().equals(id))) {
                follow(p, king);
            }
            if (following.containsKey(id) && now % 4 == 0 && p.level() == king.level()) {
                p.lookAt(EntityAnchorArgument.Anchor.EYES, king.getEyePosition());
            }
            if (now % 20 == 0) second(p, king, period);
        }
        if (now % 20 == 0) labels();
    }

    private void second(ServerPlayer p, ServerPlayer king, long period) {
        UUID id = p.getUUID();
        boolean near = p.level() == king.level() && p.distanceTo(king) <= 8;
        int paid = 0;
        if (near && court.has(id, Role.SERVANT)) {
            paid += wages.second(Wages.Job.SERVANT, id, period, config.serviceSeconds(),
                    config.serviceReward(), config.servicePaymentsPerReign());
        }
        if (near && court.has(id, Role.BODYGUARD)) {
            paid += wages.second(Wages.Job.BODYGUARD, id, period, 30, 10, 1);
        }
        if (ride != null && ride.mount().equals(id)) {
            paid += wages.second(Wages.Job.PORTER, id, period, 10, 8, 1);
        }
        if (paid > 0) tell(p, "Жалованье: +" + paid + " МВ");
        if (near && p.distanceTo(king) <= 5 && now >= greeted.getOrDefault(id, 0)) {
            greeted.put(id, now + 30 * 20);
            tell(p, "Рядом король — поклонитесь (Shift)!");
        }
    }

    private void follow(ServerPlayer p, ServerPlayer king) {
        if (p.isPassenger()) return;
        if (p.level() != king.level() || p.distanceTo(king) > 12) {
            p.teleportTo(king.level(), king.getX(), king.getY(), king.getZ(), Set.of(), p.getYRot(), p.getXRot(), false);
            return;
        }
        double distance = p.distanceTo(king);
        if (distance <= 3) return;
        // Чем дальше подданный отошёл, тем сильнее его дёргает назад.
        Vec3 dir = new Vec3(king.getX() - p.getX(), 0, king.getZ() - p.getZ()).normalize()
                .scale(Math.min(0.9, 0.3 + 0.1 * (distance - 3)));
        double up = !p.onGround() ? -0.2 : king.getY() > p.getY() + 0.5 ? 0.45 : 0.15;
        push(p, new Vec3(dir.x, up, dir.z));
    }

    private static void push(ServerPlayer p, Vec3 motion) {
        p.setDeltaMovement(motion);
        p.connection.send(new ClientboundSetEntityMotionPacket(p));
    }

    /** Метка перед ником через команды скорборда. Чужие команды не трогаем. */
    private void labels() {
        var board = server.getScoreboard();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            UUID id = p.getUUID();
            String name = p.getGameProfile().name();
            String team = null, prefix = null;
            Title title = titles.get(id);
            if (title != null && title.until() <= now) titles.remove(id);
            if (titles.containsKey(id)) {
                team = "km_t" + Math.abs(title.text().hashCode() % 1000000);
                prefix = "[" + title.text() + "] ";
            } else if (court.has(id, Role.BODYGUARD)) { team = "km_guard"; prefix = "[Телохранитель] "; }
            else if (court.has(id, Role.JESTER)) { team = "km_jester"; prefix = "[Шут] "; }
            else if (court.has(id, Role.BELL_RINGER)) { team = "km_bell"; prefix = "[Звонарь] "; }
            else if (court.has(id, Role.SERVANT)) { team = "km_servant"; prefix = "[Слуга] "; }
            if (team == null && p instanceof Human) { team = "km_human"; prefix = "[Человек] "; }
            PlayerTeam current = board.getPlayersTeam(name);
            if (current != null && !current.getName().startsWith("km_")) continue;
            if (team == null) {
                if (current != null) board.removePlayerFromTeam(name);
            } else if (current == null || !current.getName().equals(team)) {
                PlayerTeam target = board.getPlayerTeam(team);
                if (target == null) {
                    target = board.addPlayerTeam(team);
                    target.setPlayerPrefix(Component.literal(prefix));
                }
                board.addPlayerToTeam(name, target);
            }
        }
    }

    Court court() { return court; }

    void dress(UUID id, Item hat, int seconds) { hats.put(id, new Hat(hat, now + seconds * 20)); }

    void shame(UUID id, int seconds) {
        hats.put(id, new Hat(RoyalItems.JOKE_BUCKET, now + seconds * 20));
        title(id, "Преступник", seconds);
    }

    void pardon(UUID id) {
        hats.remove(id);
        titles.computeIfPresent(id, (k, t) -> t.text().equals("Преступник") ? null : t);
    }

    void title(UUID id, String text, int seconds) { titles.put(id, new Title(text, now + seconds * 20)); }

    String role(UUID id) {
        if (court.has(id, Role.COOK)) return "Повар";
        if (court.has(id, Role.PORTER)) return "Носильщик";
        if (court.has(id, Role.BODYGUARD)) return "Телохранитель";
        if (court.has(id, Role.JESTER)) return "Шут";
        if (court.has(id, Role.SERVANT)) return "Слуга";
        if (court.has(id, Role.BELL_RINGER)) return "Звонарь";
        if (court.has(id, Role.JUMPER)) return "Прыгун";
        return "Подданный";
    }

    /** Отпускает всех из-под действия предметов: при восстании и смене короля. */
    void release() {
        stopRide();
        pendingMount = null;
        following.clear();
        bowDeadlines.clear();
        bowedForOrder.clear();
        for (Timed timed : List.copyOf(timedRoles.keySet())) endRole(timed.player(), timed.role());
        server.getPlayerList().getPlayers().forEach(this::liftAll);
        cursed.clear();
        labels();
    }

    /** Смена короля. */
    void reset() {
        release();
        court.clear();
        hats.clear();
        greeted.clear();
        targetCooldowns.clear();
        labels();
    }

    void forget(ServerPlayer p) {
        UUID id = p.getUUID();
        if (ride != null && (ride.rider().equals(id) || ride.mount().equals(id))) stopRide();
        court.forget(id);
        following.remove(id);
        liftAll(p);
        timedRoles.keySet().removeIf(timed -> timed.player().equals(id));
        hats.remove(id);
        greeted.remove(id);
        bowDeadlines.remove(id);
        bowedForOrder.remove(id);
        sneaking.remove(id);
        String name = p.getGameProfile().name();
        PlayerTeam team = server.getScoreboard().getPlayersTeam(name);
        if (team != null && team.getName().startsWith("km_")) server.getScoreboard().removePlayerFromTeam(name);
    }

    static void tell(ServerPlayer p, String text) {
        p.sendSystemMessage(Component.literal("[King Mod] " + text));
    }

    static void sound(ServerPlayer at, SoundEvent sound) {
        at.level().playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, 1f, 1f);
    }
}
