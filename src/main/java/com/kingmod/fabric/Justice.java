package com.kingmod.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Items;

/** Наказания. Они коротки, не убивают, не отнимают вещи и снимаются при смене короля. */
final class Justice {
    enum Kind { FINE, JAIL, SHAME }

    private record Cell(ServerLevel level, double x, double y, double z, int until) {}

    private final KingGame game;
    private final Map<UUID, Cell> cells = new HashMap<>();
    private final Map<UUID, Integer> sentenced = new HashMap<>();
    private final Map<UUID, Integer> assaults = new HashMap<>();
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
                verdict(king, p, Kind.FINE, Items.GOLD_NUGGET, "Штраф", "До 20 МВ в казну"),
                verdict(king, p, Kind.JAIL, Items.IRON_BARS, "Темница", "20 секунд на месте"),
                verdict(king, p, Kind.SHAME, Items.BUCKET, "Позор", "Ведро и метка «Преступник» на минуту")));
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
        if (now < sentenced.getOrDefault(p.getUUID(), 0)) {
            Abilities.tell(king, "Этого подданного наказывали меньше 30 секунд назад");
            return;
        }
        sentenced.put(p.getUUID(), now + 30 * 20);
        switch (kind) {
            case FINE -> Abilities.tell(p, "Штраф: " + game.economy().fine(p.getUUID(), 20) + " МВ");
            case JAIL -> jail(p, 20);
            case SHAME -> {
                game.abilities().shame(p.getUUID(), 60);
                Abilities.tell(p, "Вы опозорены на минуту");
            }
        }
        Abilities.sound(p, SoundEvents.BELL_BLOCK);
    }

    void jail(ServerPlayer p, int seconds) {
        p.stopRiding();
        cells.put(p.getUUID(), new Cell(p.level(), p.getX(), p.getY(), p.getZ(), now + seconds * 20));
        Abilities.tell(p, "Вы в темнице на " + seconds + " с");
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
        cells.values().removeIf(c -> c.until() <= now);
        if (now % 5 != 0) return;
        cells.forEach((id, c) -> {
            ServerPlayer p = game.server().getPlayerList().getPlayer(id);
            if (p != null && p.isAlive() && !nearCell(p)) {
                p.teleportTo(c.level(), c.x(), c.y(), c.z(), Set.of(), p.getYRot(), p.getXRot(), false);
            }
        });
    }

    void amnesty() {
        cells.clear();
        sentenced.clear();
        game.server().getPlayerList().getPlayers().forEach(p -> game.abilities().pardon(p.getUUID()));
    }
}
