package com.kingmod.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Iterator;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Items;

/** Наказания. Они коротки, не убивают, не отнимают вещи и снимаются при смене короля. */
final class Justice {
    enum Kind { FINE, JAIL, SHAME, SHRINK, CHICKEN, ZOMBIE }

    private record Cell(ServerLevel level, double x, double y, double z, int until) {}

    private final KingGame game;
    private final Map<UUID, Cell> cells = new HashMap<>();
    private final Map<UUID, Integer> sentenced = new HashMap<>();
    private final Map<UUID, Integer> assaults = new HashMap<>();
    private final Map<UUID, Integer> bowRequests = new HashMap<>();
    private final Map<UUID, Integer> kneeling = new HashMap<>();
    private record Disguise(Entity proxy, int until, double oldMaxHealth, float oldHealth) {}
    private final Map<UUID, Disguise> disguises = new HashMap<>();
    private static final Identifier SHRINK_ID = Identifier.fromNamespaceAndPath(KingMod.ID, "punishment_shrink");
    private int now;

    Justice(KingGame game) { this.game = game; }

    void open(ServerPlayer king) {
        if (!game.monarchy().isKing(king.getUUID())) {
            Abilities.tell(king, "Судить может только король");
            return;
        }
        List<Menus.Button> buttons = new ArrayList<>();
        for (ServerPlayer p : game.server().getPlayerList().getPlayers()) {
            if (p == king) continue;
            buttons.add(new Menus.Button(Items.PLAYER_HEAD, p.getGameProfile().name(), "Выбрать подсудимого",
                    () -> openVerdict(king, p)));
        }
        Menus.open(king, "Королевский суд", buttons);
    }

    private void openVerdict(ServerPlayer king, ServerPlayer p) {
        Menus.open(king, "Приговор: " + p.getGameProfile().name(), List.of(
                verdict(king, p, Kind.JAIL, Items.IRON_BARS, "Темница", "20 секунд на месте"),
                verdict(king, p, Kind.SHAME, Items.BUCKET, "Позор", "Ведро и метка «Преступник» на минуту"),
                verdict(king, p, Kind.SHRINK, Items.SLIME_BALL, "Уменьшение игрока", "Миниатюрный размер на 30 секунд"),
                verdict(king, p, Kind.CHICKEN, Items.CHICKEN, "Превращение в курицу", "Здоровье курицы на 30 секунд"),
                verdict(king, p, Kind.ZOMBIE, Items.ZOMBIE_HEAD, "Превращение в зомби", "Здоровье зомби и горение на солнце, 30 секунд")));
    }

    private Menus.Button verdict(ServerPlayer king, ServerPlayer p, Kind kind, net.minecraft.world.item.Item icon,
                                 String name, String hint) {
        return new Menus.Button(icon, name, hint, () -> {
            punish(king, p, kind);
            king.closeContainer();
        });
    }

    void punish(ServerPlayer king, ServerPlayer p, Kind kind) {
        if (king == p || !game.monarchy().isKing(king.getUUID())) return;
        if (game.uprising().active()) {
            Abilities.tell(king, "Во время восстания суд не работает");
            return;
        }
        if (now < sentenced.getOrDefault(p.getUUID(), 0)) {
            Abilities.tell(king, "Этого подданного уже наказывали. Повторное наказание возможно через 2 минуты после предыдущего.");
            return;
        }
        sentenced.put(p.getUUID(), now + 120 * 20);
        switch (kind) {
            case FINE -> Abilities.tell(p, "Штраф: " + game.economy().fine(p.getUUID(), 20) + " МВ");
            case JAIL -> jail(p, 20);
            case SHAME -> {
                game.abilities().shame(p.getUUID(), 60);
                Abilities.tell(p, "Вы опозорены на минуту");
            }
            case SHRINK -> shrink(p, 30);
            case CHICKEN -> disguise(p, EntityTypes.CHICKEN, 30);
            case ZOMBIE -> disguise(p, EntityTypes.ZOMBIE, 30);
        }
        Abilities.sound(p, SoundEvents.BELL_BLOCK);
    }

    void demandBow(ServerPlayer king, ServerPlayer target) {
        if (game.uprising().active()) {
            Abilities.tell(king, "Бунтовщики не кланяются");
            return;
        }
        if (!game.monarchy().isKing(king.getUUID()) || king == target) {
            Abilities.tell(king, "Требовать поклон может только король у другого игрока.");
            return;
        }
        bowRequests.put(target.getUUID(), now + 5 * 20);
        Abilities.tell(target, "Король требует поклониться! Нажмите Shift в течение 5 секунд.");
        Abilities.tell(king, "Требование поклона отправлено игроку " + target.getGameProfile().name() + ".");
    }

    boolean kneeling(UUID id) { return kneeling.getOrDefault(id, 0) > now; }

    /** Принудительный поклон: клиент удерживает Shift, пока это приходит в HUD. */
    void kneel(ServerPlayer p, int seconds) {
        kneeling.merge(p.getUUID(), now + seconds * 20, Math::max);
        if (p instanceof Human human) human.kneel(seconds * 20);
        game.sendStatus(p);
    }

    void automaticBowFailure(ServerPlayer p) {
        long taken = game.economy().fine(p.getUUID(), 5);
        game.abilities().shame(p.getUUID(), 30);
        Abilities.tell(p, "За неподчинение приказу: штраф " + taken + " МВ и позор на 30 секунд");
        game.save();
    }

    void jail(ServerPlayer p, int seconds) {
        p.stopRiding();
        cells.put(p.getUUID(), new Cell(p.level(), p.getX(), p.getY(), p.getZ(), now + seconds * 20));
        Abilities.tell(p, "Вы в темнице на " + seconds + " с");
    }

    private void shrink(ServerPlayer p, int seconds) {
        clearDisguise(p.getUUID(), p);
        restoreShrink(p);
        var attribute = p.getAttribute(Attributes.SCALE);
        if (attribute == null) {
            Abilities.tell(p, "Уменьшение недоступно в этой версии игры");
            return;
        }
        attribute.addTransientModifier(new AttributeModifier(SHRINK_ID, -0.5,
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        shrunk.put(p.getUUID(), now + seconds * 20);
        Abilities.tell(p, "Король уменьшил вас на " + seconds + " секунд");
    }

    private final Map<UUID, Integer> shrunk = new HashMap<>();

    private void disguise(ServerPlayer p, EntityType<? extends Entity> type, int seconds) {
        clearDisguise(p.getUUID(), p);
        restoreShrink(p);
        Entity proxy = type.create(p.level(), EntitySpawnReason.MOB_SUMMONED);
        if (proxy == null) {
            Abilities.tell(p, "Не удалось применить превращение");
            return;
        }
        proxy.setNoGravity(true);
        proxy.setSilent(true);
        if (proxy instanceof net.minecraft.world.entity.Mob mob) mob.setNoAi(type != EntityTypes.ZOMBIE);
        var maxHealth = p.getAttribute(Attributes.MAX_HEALTH);
        double oldMaxHealth = maxHealth == null ? 20.0 : maxHealth.getBaseValue();
        float oldHealth = p.getHealth();
        double mobHealth = type == EntityTypes.CHICKEN ? 4.0 : 20.0;
        if (maxHealth != null) maxHealth.setBaseValue(mobHealth);
        p.setHealth((float) mobHealth);
        proxy.setPos(p.getX(), p.getY(), p.getZ());
        proxy.setYRot(p.getYRot());
        p.level().addFreshEntity(proxy);
        p.setInvisible(true);
        disguises.put(p.getUUID(), new Disguise(proxy, now + seconds * 20, oldMaxHealth, oldHealth));
        Abilities.tell(p, "Король превратил вас в моба на " + seconds + " секунд");
    }

    private void clearDisguise(UUID id, ServerPlayer player) {
        Disguise old = disguises.remove(id);
        if (old != null) old.proxy().discard();
        if (player != null) {
            player.setInvisible(false);
            restoreHealth(player, old);
        }
    }

    private void restoreHealth(ServerPlayer player, Disguise disguise) {
        if (disguise == null) return;
        var attribute = player.getAttribute(Attributes.MAX_HEALTH);
        if (attribute != null) attribute.setBaseValue(disguise.oldMaxHealth());
        player.setHealth(Math.min(disguise.oldHealth(), player.getMaxHealth()));
    }

    private void restoreShrink(ServerPlayer player) {
        var attribute = player.getAttribute(Attributes.SCALE);
        if (attribute != null) attribute.removeModifier(SHRINK_ID);
        shrunk.remove(player.getUUID());
    }

    /** Удар по королю: штраф и позор, не чаще раза в минуту. */
    void assault(ServerPlayer attacker) {
        UUID id = attacker.getUUID();
        if (now < assaults.getOrDefault(id, 0)) return;
        assaults.put(id, now + 60 * 20);
        long taken = game.economy().fine(id, 10);
        game.abilities().shame(id, 30);
        Abilities.tell(attacker, "Покушение на короля! Штраф " + taken + " МВ и позор на 30 с");
    }

    boolean jailed(UUID id) { return cells.containsKey(id); }

    boolean nearCell(ServerPlayer p) {
        Cell c = cells.get(p.getUUID());
        return c != null && p.level() == c.level() && p.distanceToSqr(c.x(), c.y(), c.z()) < 4;
    }

    void tick() {
        now++;
        Iterator<Map.Entry<UUID, Integer>> bows = bowRequests.entrySet().iterator();
        while (bows.hasNext()) {
            var entry = bows.next();
            ServerPlayer p = game.server().getPlayerList().getPlayer(entry.getKey());
            if (p != null && p.isShiftKeyDown()) {
                bows.remove();
                Abilities.tell(p, "Поклон принят. Король доволен.");
            } else if (entry.getValue() <= now) {
                bows.remove();
                if (p != null) {
                    kneeling.put(p.getUUID(), now + 30 * 20);
                    Abilities.tell(p, "Вы не поклонились королю. Наказание: обязательный поклон на 30 секунд.");
                }
            }
        }
        kneeling.entrySet().removeIf(entry -> {
            if (entry.getValue() > now) return false;
            ServerPlayer p = game.server().getPlayerList().getPlayer(entry.getKey());
            if (p != null) Abilities.tell(p, "Наказание окончено. Вы можете встать.");
            return true;
        });
        shrunk.entrySet().removeIf(entry -> {
            if (entry.getValue() > now) return false;
            ServerPlayer p = game.server().getPlayerList().getPlayer(entry.getKey());
            if (p != null) {
                var attribute = p.getAttribute(Attributes.SCALE);
                if (attribute != null) attribute.removeModifier(SHRINK_ID);
                Abilities.tell(p, "Ваш обычный размер восстановлен");
            }
            return true;
        });
        Iterator<Map.Entry<UUID, Disguise>> it = disguises.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            ServerPlayer p = game.server().getPlayerList().getPlayer(entry.getKey());
            Disguise disguise = entry.getValue();
            if (p == null || disguise.until() <= now || !p.isAlive() || !disguise.proxy().isAlive()) {
                disguise.proxy().discard();
                if (p != null) {
                    p.setInvisible(false);
                    var maxHealth = p.getAttribute(Attributes.MAX_HEALTH);
                    if (maxHealth != null) maxHealth.setBaseValue(disguise.oldMaxHealth());
                    if (p.isAlive()) p.setHealth(Math.min(disguise.oldHealth(), p.getMaxHealth()));
                }
                it.remove();
            } else {
                disguise.proxy().setPos(p.getX(), p.getY(), p.getZ());
                disguise.proxy().setYRot(p.getYRot());
                if (disguise.proxy().getType() == EntityTypes.ZOMBIE) {
                    // Зомби горит только под открытым небом днём, без дождя и грозы.
                    long timeOfDay = Math.floorMod(p.level().getDayTime(), 24000L);
                    boolean exposedToSun = timeOfDay < 12000L
                            && !p.level().isRaining()
                            && !p.level().isThundering()
                            && p.level().canSeeSky(p.blockPosition());
                    if (!exposedToSun || !disguise.proxy().isOnFire()) {
                        disguise.proxy().setRemainingFireTicks(0);
                        p.setRemainingFireTicks(0);
                    } else {
                        p.setRemainingFireTicks(disguise.proxy().getRemainingFireTicks());
                    }
                }
            }
        }
        cells.values().removeIf(c -> c.until() <= now);
        if (now % 5 != 0) return;
        cells.forEach((id, c) -> {
            ServerPlayer p = game.server().getPlayerList().getPlayer(id);
            if (p != null && p.isAlive() && !nearCell(p)) {
                p.teleportTo(c.level(), c.x(), c.y(), c.z(), Set.of(), p.getYRot(), p.getXRot(), false);
            }
        });
    }

    void forget(ServerPlayer p) {
        UUID id = p.getUUID();
        cells.remove(id);
        sentenced.remove(id);
        bowRequests.remove(id);
        kneeling.remove(id);
        restoreShrink(p);
        clearDisguise(id, p);
    }

    void amnesty() {
        cells.clear();
        sentenced.clear();
        bowRequests.clear();
        kneeling.clear();
        for (ServerPlayer p : game.server().getPlayerList().getPlayers()) {
            restoreShrink(p);
            clearDisguise(p.getUUID(), p);
            game.abilities().pardon(p.getUUID());
        }
    }
}
