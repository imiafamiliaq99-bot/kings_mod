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
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;

/** Королевские способности. Всё состояние живёт на сервере и сбрасывается при смене короля. */
final class Abilities {
    private static final int FOLLOW_TICKS = 30 * 20;
    private static final int ORDER_TICKS = 60 * 20;
    private static final int HAT_TICKS = 20 * 20;
    private static final int RIDE_TICKS = 20 * 20;
    private static final List<String> ORDERS = List.of(
            "станцуйте для короля", "скажите королю комплимент", "изобразите курицу", "принесите королю цветок");

    private record Hat(Item item, int until) {}
    private record Ride(UUID rider, UUID mount, int until) {}

    private final MinecraftServer server;
    private final KingConfig config;
    private final Court court = new Court();
    private final Wages wages;
    private final Random random = new Random();
    private final Map<UUID, Integer> following = new HashMap<>();
    private final Map<UUID, Integer> orders = new HashMap<>();
    private final Map<UUID, Integer> greeted = new HashMap<>();
    private final Map<UUID, Integer> bowDeadlines = new HashMap<>();
    private final Set<UUID> bowedForOrder = new java.util.HashSet<>();
    private final Map<UUID, Boolean> sneaking = new HashMap<>();
    private final Map<UUID, Hat> hats = new HashMap<>();
    private record Title(String text, int until) {}
    private final Map<UUID, Title> titles = new HashMap<>();
    private final java.util.Set<UUID> confirmedOrders = new java.util.HashSet<>();
    private final Economy economy;
    private Ride ride;
    private UUID pendingMount;
    private int pendingUntil;
    private int now, nextUse, nextHorn;

    Abilities(MinecraftServer server, KingConfig config, Economy economy) {
        this.server = server;
        this.config = config;
        this.economy = economy;
        this.wages = new Wages(economy);
    }

    /** Действие регалией по игроку. */
    void use(ServerPlayer king, ServerPlayer target, Item item) {
        if (king == target || now < nextUse) return;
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
            toggle(target, Role.SERVANT, "теперь вы слуга короля", "поводок снят");
        } else if (item == RoyalItems.BELL) {
            if (shift) toggle(target, Role.JESTER, "вы назначены дворцовым шутом", "вы больше не шут");
            else toggle(target, Role.BELL_RINGER, "вы звонарь: приседайте, чтобы звонить", "вы больше не звонарь");
        } else if (item == RoyalItems.ROD) {
            if (shift) toggle(target, Role.JUMPER, "вы прыгающий подданный", "можно больше не прыгать");
            else fashion(king, target);
        } else if (item == RoyalItems.DECREE) {
            if (shift && orders.remove(id) != null) {
                if (confirmedOrders.add(id)) {
                    economy.rewardOnce("order-" + System.currentTimeMillis() + "-" + id, id, 25);
                    tell(target, "Приказ выполнен: +25 МВ");
                }
            } else if (shift) {
                orders.put(id, now + ORDER_TICKS);
                tell(target, "Королевский приказ: " + ORDERS.get(random.nextInt(ORDERS.size())) + "!");
            } else {
                toggle(target, Role.BODYGUARD, "вы личный телохранитель короля", "вы больше не телохранитель");
            }
        } else if (item == RoyalItems.CARROT) {
            following.put(id, now + FOLLOW_TICKS);
            tell(target, "Морковка власти манит вас за королём!");
        } else {
            return;
        }
        sound(target, SoundEvents.SLIME_JUMP);
        king.sendSystemMessage(Component.literal("Исполнено: " + target.getGameProfile().name()));
    }

    /** Действие регалией в воздух. */
    void useInAir(ServerPlayer king, Item item) {
        if (item == RoyalItems.BELL && now >= nextUse) {
            nextUse = now + 10;
            sound(king, SoundEvents.BELL_BLOCK);
        } else if (item == RoyalItems.BELL && now >= nextUse) {
            nextUse = now + 15 * 20;
            sound(king, SoundEvents.BELL_BLOCK);
            int affected = 0;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p == king || p.level() != king.level() || p.distanceToSqr(king) > 64) continue;
                Vec3 away = new Vec3(p.getX() - king.getX(), 0, p.getZ() - king.getZ());
                if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
                away = away.normalize();
                push(p, new Vec3(away.x * 0.85, 0.38, away.z * 0.85));
                tell(p, "Королевский звон отбросил вас!");
                affected++;
            }
            tell(king, "Волна королевского звона: задеты игроки — " + affected);
        } else if (item == RoyalItems.HORN && now >= nextHorn) {
            nextHorn = now + 30 * 20;
            sound(king, SoundEvents.RAID_HORN.value());
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p != king) {
                    bowDeadlines.put(p.getUUID(), now + 5 * 20);
                    bowedForOrder.remove(p.getUUID());
                    tell(p, "Приказ короля: поклонитесь (Shift)! Проверка через 5 секунд.");
                }
            }
        }
    }

    private void toggle(ServerPlayer target, Role role, String on, String off) {
        tell(target, court.toggle(target.getUUID(), role) ? on : off);
    }

    private void fashion(ServerPlayer king, ServerPlayer target) {
        if (!target.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()) {
            king.sendSystemMessage(Component.literal("Голова занята: приговор возможен только без шлема"));
            return;
        }
        Item[] choices = {RoyalItems.JOKE_BUCKET, RoyalItems.JOKE_PUMPKIN, RoyalItems.JOKE_POT};
        hats.put(target.getUUID(), new Hat(choices[random.nextInt(choices.length)], now + HAT_TICKS));
        Vec3 away = new Vec3(target.getX() - king.getX(), 0, target.getZ() - king.getZ());
        if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
        away = away.normalize();
        push(target, new Vec3(away.x * 0.65, 0.62, away.z * 0.65));
        tell(target, "Модный приговор вынесен! Королевская сила отбросила вас.");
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
        Iterator<Map.Entry<UUID, Integer>> orderIterator = orders.entrySet().iterator();
        while (orderIterator.hasNext()) {
            var entry = orderIterator.next();
            if (entry.getValue() > now) continue;
            ServerPlayer target = server.getPlayerList().getPlayer(entry.getKey());
            if (target != null && king != null) {
                tell(target, "Срок королевского поручения истёк!");
                KingMod.game().justice().royalOrderFailure(target);
            }
            orderIterator.remove();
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
            if (court.has(id, Role.JUMPER) && now % 40 == 0 && p.onGround() && !p.isVehicle()) {
                push(p, new Vec3(0, 0.78, 0));
            }
            if (king == null || p == king) continue;
            boolean servant = court.has(id, Role.SERVANT);
            if ((servant || following.containsKey(id)) && now % 5 == 0 && (ride == null || !ride.mount().equals(id))) {
                follow(p, king);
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
        if (p.level() != king.level() || p.distanceTo(king) > 24) {
            p.teleportTo(king.level(), king.getX(), king.getY(), king.getZ(), Set.of(), p.getYRot(), p.getXRot(), false);
            return;
        }
        if (p.distanceTo(king) <= 4) return;
        Vec3 dir = new Vec3(king.getX() - p.getX(), 0, king.getZ() - p.getZ()).normalize().scale(0.35);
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
            } else if (orders.containsKey(id)) { team = "km_order"; prefix = "[Приказ] "; }
            else if (court.has(id, Role.BODYGUARD)) { team = "km_guard"; prefix = "[Телохранитель] "; }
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

    boolean recentlyUsed() { return now < nextUse; }

    void title(UUID id, String text, int seconds) { titles.put(id, new Title(text, now + seconds * 20)); }

    String role(UUID id) {
        if (court.has(id, Role.COOK)) return "Повар";
        if (court.has(id, Role.PORTER)) return "Носильщик";
        if (court.has(id, Role.BODYGUARD)) return "Телохранитель";
        if (court.has(id, Role.JESTER)) return "Шут";
        if (court.has(id, Role.SERVANT)) return "Слуга";
        if (court.has(id, Role.BELL_RINGER)) return "Звонарь";
        return "Подданный";
    }

    void newPeriod() { confirmedOrders.clear(); }

    /** Смена короля. */
    void reset() {
        stopRide();
        pendingMount = null;
        court.clear();
        following.clear();
        orders.clear();
        hats.clear();
        greeted.clear();
        bowDeadlines.clear();
        bowedForOrder.clear();
        labels();
    }

    void forget(ServerPlayer p) {
        UUID id = p.getUUID();
        if (ride != null && (ride.rider().equals(id) || ride.mount().equals(id))) stopRide();
        court.forget(id);
        following.remove(id);
        orders.remove(id);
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
