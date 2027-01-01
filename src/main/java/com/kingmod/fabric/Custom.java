package com.kingmod.fabric;

import com.kingmod.core.RoyalTasks;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/** Поручения, которые придумывает сам король. */
final class Custom {
    private static final int SECONDS = 600;
    private final KingGame game;
    private final RoyalTasks tasks;
    private final Set<UUID> usedThisReign = new HashSet<>();

    Custom(KingGame game) {
        this.game = game;
        this.tasks = new RoyalTasks(game.economy());
    }

    private boolean ruler(ServerPlayer p) {
        if (game.monarchy().isKing(p.getUUID())) return true;
        Abilities.tell(p, "Это может только король");
        return false;
    }

    void text(ServerPlayer king, ServerPlayer to, int reward, String text) {
        create(king, to, text, null, 1, reward);
    }

    void need(ServerPlayer king, ServerPlayer to, int count, int reward) {
        ItemStack sample = king.getMainHandItem();
        if (sample.isEmpty() || RoyalItems.isModItem(sample)) {
            Abilities.tell(king, "Возьмите в руку обычный предмет — образец");
            return;
        }
        String id = BuiltInRegistries.ITEM.getKey(sample.getItem()).toString();
        create(king, to, "принести: " + sample.getHoverName().getString() + " ×" + count, id, count, reward);
    }

    private void create(ServerPlayer king, ServerPlayer to, String text, String item, int count, int reward) {
        if (!ruler(king) || king == to) return;
        UUID id = to.getUUID();
        if (usedThisReign.contains(id) || !tasks.create(id, text, item, count, reward, SECONDS)) {
            Abilities.tell(king, "Не вышло: у игрока уже есть (или было в это правление) ваше поручение, "
                    + "либо в казне меньше " + reward + " МВ (сейчас " + game.economy().treasury() + ")");
            return;
        }
        usedThisReign.add(id);
        Abilities.tell(to, "Поручение короля: " + text + ". Награда " + reward + " МВ, срок 10 минут"
                + (item == null ? "" : ". Отдайте предметы ПКМ по королю"));
        Abilities.tell(king, "Поручено " + to.getGameProfile().name()
                + (item == null ? ". Засчитать: /king done <ник>" : ""));
    }

    void done(ServerPlayer king, ServerPlayer to) {
        if (!ruler(king) || king == to) return;
        var task = tasks.of(to.getUUID()).orElse(null);
        if (task == null || task.item != null) {
            Abilities.tell(king, "У игрока нет задания, которое нужно засчитывать вручную");
            return;
        }
        tasks.complete(to.getUUID());
        Abilities.tell(to, "Король доволен: +" + task.reward + " МВ");
    }

    void cancel(ServerPlayer king, ServerPlayer to) {
        if (ruler(king) && tasks.cancel(to.getUUID())) Abilities.tell(to, "Поручение отменено");
    }

    boolean deliver(ServerPlayer p, ServerPlayer king) {
        ItemStack hand = p.getMainHandItem();
        if (hand.isEmpty() || RoyalItems.isModItem(hand)) return false;
        String id = BuiltInRegistries.ITEM.getKey(hand.getItem()).toString();
        var task = tasks.of(p.getUUID()).orElse(null);
        int taken = tasks.deliver(p.getUUID(), id, hand.getCount());
        if (taken == 0) return false;
        ItemStack gift = hand.split(taken);
        if (!king.getInventory().add(gift) && !gift.isEmpty()) {
            king.level().addFreshEntity(new ItemEntity(king.level(), king.getX(), king.getY(), king.getZ(), gift));
        }
        Abilities.tell(p, tasks.of(p.getUUID()).isEmpty()
                ? "Поручение выполнено: +" + task.reward + " МВ"
                : "Сдано " + task.delivered() + "/" + task.count);
        return true;
    }

    void tick(ServerPlayer king) {
        for (UUID id : tasks.tick()) {
            ServerPlayer p = game.server().getPlayerList().getPlayer(id);
            if (p == null) continue;
            Abilities.tell(p, "Поручение короля просрочено");
            if (king != null) Abilities.tell(king, p.getGameProfile().name() + " не справился. Суд: /king judge");
        }
    }

    String status(UUID id) {
        return tasks.of(id).map(t -> " | Приказ: " + t.delivered() + "/" + t.count + " (" + t.secondsLeft() + " с)")
                .orElse("");
    }

    long reserved() { return tasks.reserved(); }

    void newReign() { usedThisReign.clear(); }
}
