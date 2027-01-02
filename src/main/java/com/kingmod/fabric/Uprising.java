package com.kingmod.fabric;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;

/** Народное восстание: большинство подданных голосует, и король на 2 минуты теряет бессмертие. */
final class Uprising {
    private static final int DURATION = 120 * 20;
    private final KingGame game;
    private final Set<UUID> votes = new HashSet<>();
    private final Random random = new Random();
    private int ticksLeft, cooldown, now;

    Uprising(KingGame game) { this.game = game; }

    boolean active() { return ticksLeft > 0; }
    int secondsLeft() { return (ticksLeft + 19) / 20; }

    private List<ServerPlayer> subjects() {
        List<ServerPlayer> list = new ArrayList<>(game.server().getPlayerList().getPlayers());
        list.removeIf(p -> game.monarchy().isKing(p.getUUID()));
        return list;
    }

    void vote(ServerPlayer p) {
        if (game.king() == null || game.monarchy().isKing(p.getUUID())) {
            Abilities.tell(p, "Восставать можно только против действующего короля, будучи подданным");
        } else if (active()) {
            Abilities.tell(p, "Восстание уже идёт!");
        } else if (cooldown > 0) {
            Abilities.tell(p, "Народ ещё не отдохнул: подождите " + (cooldown / 20) + " с");
        } else if (votes.add(p.getUUID())) {
            broadcast(p.getGameProfile().name() + " против короля: " + votes.size() + "/" + needed()
                    + ". Присоединиться: /king revolt");
            checkVotes();
        } else {
            Abilities.tell(p, "Ваш голос уже учтён");
        }
    }

    /** Строго больше половины подданных на сервере. */
    private int needed() { return subjects().size() / 2 + 1; }

    private void checkVotes() {
        if (active() || cooldown > 0 || votes.isEmpty() || game.king() == null) return;
        long present = subjects().stream().filter(p -> votes.contains(p.getUUID())).count();
        if (present < needed()) return;
        ticksLeft = DURATION;
        game.abilities().release();
        game.justice().amnesty();
        game.challenges().cancel("Испытание прервано восстанием.");
        for (ServerPlayer p : game.server().getPlayerList().getPlayers()) {
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("ВОССТАНИЕ!")));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("Король смертен 2 минуты")));
            Abilities.sound(p, SoundEvents.RAID_HORN.value());
        }
    }

    void tick() {
        now++;
        if (cooldown > 0) cooldown--;
        if (active()) {
            if (--ticksLeft == 0) {
                broadcast("Король выстоял! Восстание подавлено.");
                end();
            }
        } else if (now % 20 == 0) {
            checkVotes();
        }
    }

    /** Гибель короля во время восстания: корона достаётся убийце, иначе случайному бунтовщику. */
    void onDeath(ServerPlayer victim, DamageSource source) {
        if (!active()) return;
        if (!game.monarchy().isKing(victim.getUUID())) {
            rewardKing(victim, source);
            return;
        }
        ServerPlayer next = source.getEntity() instanceof ServerPlayer killer && killer != victim ? killer : null;
        if (next == null) {
            List<ServerPlayer> rebels = subjects();
            rebels.removeIf(p -> !votes.contains(p.getUUID()) || !p.isAlive());
            if (!rebels.isEmpty()) next = rebels.get(random.nextInt(rebels.size()));
        }
        end();
        if (next != null && game.monarchy().crown(next.getUUID())) {
            broadcast("Король свергнут! Корона достаётся: " + next.getGameProfile().name());
        } else {
            broadcast("Король пал, но преемника нет: трон остаётся за ним.");
        }
        game.save();
    }

    /** Король убил подданного во время восстания: казна получает награду. */
    private void rewardKing(ServerPlayer victim, DamageSource source) {
        ServerPlayer king = game.king();
        int reward = game.config().uprisingKillReward();
        if (king == null || reward <= 0) return;
        var killer = source.getEntity() != null ? source.getEntity() : victim.getKillCredit();
        if (killer != king) return;
        game.economy().stipend(reward, Long.MAX_VALUE);
        broadcast("Король подавил бунтовщика " + victim.getGameProfile().name() + ": +" + reward + " МВ в казну");
        game.save();
    }

    private void end() {
        ticksLeft = 0;
        cooldown = game.config().payPeriodMinutes() * 60 * 20;
        votes.clear();
    }

    /** Смена короля любым способом отменяет голоса и идущее восстание. */
    void onKingChanged() {
        if (active()) end();
        votes.clear();
    }

    void forget(UUID player) { votes.remove(player); }

    private void broadcast(String text) {
        game.server().getPlayerList().getPlayers().forEach(p -> Abilities.tell(p, text));
    }
}
