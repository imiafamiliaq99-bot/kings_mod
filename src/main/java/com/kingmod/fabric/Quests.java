package com.kingmod.fabric;

import com.kingmod.core.Court.Role;
import com.kingmod.core.QuestBoard;
import com.kingmod.core.QuestType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Поручения и работы биржи слуг. */
final class Quests {
    private static final List<Item> COOKED = List.of(Items.COOKED_BEEF, Items.COOKED_PORKCHOP, Items.COOKED_CHICKEN,
            Items.COOKED_MUTTON, Items.COOKED_RABBIT, Items.COOKED_COD, Items.COOKED_SALMON, Items.BAKED_POTATO,
            Items.BREAD);
    private static final Set<Item> MOB_LOOT = Set.of(Items.ROTTEN_FLESH, Items.BONE, Items.STRING, Items.SPIDER_EYE,
            Items.GUNPOWDER, Items.ENDER_PEARL, Items.SLIME_BALL, Items.FEATHER, Items.LEATHER);
    private static final Set<Item> VALUABLES = Set.of(Items.DIAMOND, Items.EMERALD, Items.GOLD_INGOT,
            Items.NETHERITE_INGOT);
    private static final Item[] ICONS = {Items.POTATO, Items.LEATHER_BOOTS, Items.BRICKS, Items.CLOCK, Items.BONE,
            Items.DIAMOND, Items.BREAD, Items.FEATHER};

    private final KingGame game;
    private final QuestBoard board;
    private final Set<String> assignedThisReign = new HashSet<>();
    private final Map<UUID, Integer> bonus = new HashMap<>();
    private final Map<UUID, Integer> cookBaseline = new HashMap<>();
    private final Map<UUID, Boolean> sneaking = new HashMap<>();
    private final Map<UUID, Integer> lastBow = new HashMap<>();
    private final Map<UUID, Integer> jesterBows = new HashMap<>();
    private final Map<UUID, Integer> cooked = new HashMap<>();
    private final Map<UUID, BlockPos> lastPos = new HashMap<>();
    private final Map<UUID, Set<BlockPos>> towers = new HashMap<>();
    private final Map<UUID, BlockPos> pendingBlocks = new HashMap<>();
    private long nextId = System.currentTimeMillis();
    private int now;

    Quests(KingGame game) {
        this.game = game;
        this.board = new QuestBoard(game.economy());
    }

    void openFromDecree(ServerPlayer king) {
        // Клик по игроку тоже присылает «использование в воздух» — его пропускаем.
        if (!game.abilities().recentlyUsed()) openKingMenu(king);
    }

    void openKingMenu(ServerPlayer king) {
        List<Menus.Button> buttons = new ArrayList<>();
        for (QuestType type : QuestType.values()) {
            buttons.add(new Menus.Button(ICONS[type.ordinal()], type.title,
                    type.description + " — " + type.reward + " МВ", () -> openTargets(king, type, 0)));
        }
        buttons.add(new Menus.Button(Items.WRITABLE_BOOK, "Своё поручение текстом",
                "/king task <ник> <награда> <что сделать>", king::closeContainer));
        buttons.add(new Menus.Button(Items.HOPPER, "Потребовать предмет из руки",
                "/king need <ник> <количество> <награда>", king::closeContainer));
        Menus.open(king, "Королевские поручения", buttons);
    }

    private void openTargets(ServerPlayer king, QuestType type, int extra) {
        List<Menus.Button> buttons = new ArrayList<>();
        buttons.add(new Menus.Button(Items.BELL, "Объявить для всех", type.title, () -> {
            for (ServerPlayer p : game.server().getPlayerList().getPlayers()) assign(king, p, type, extra);
            king.closeContainer();
        }));
        int nextExtra = extra == 0 ? 10 : extra == 10 ? 25 : 0;
        buttons.add(new Menus.Button(Items.GOLD_INGOT, "Премия из казны: " + extra + " МВ", "Нажмите, чтобы изменить",
                () -> openTargets(king, type, nextExtra)));
        for (ServerPlayer p : game.server().getPlayerList().getPlayers()) {
            if (p == king) continue;
            buttons.add(new Menus.Button(Items.PLAYER_HEAD, p.getGameProfile().name(), "Назначить: " + type.title, () -> {
                assign(king, p, type, extra);
                king.closeContainer();
            }));
        }
        Menus.open(king, type.title, buttons);
    }

    boolean assign(ServerPlayer king, ServerPlayer p, QuestType type, int extra) {
        UUID id = p.getUUID();
        if (p == king || !game.monarchy().isKing(king.getUUID())) return false;
        if (assignedThisReign.contains(id + "-" + type) || !board.assign(nextId++, type, id)) {
            Abilities.tell(king, p.getGameProfile().name() + ": уже есть поручение или это уже назначалось");
            return false;
        }
        assignedThisReign.add(id + "-" + type);
        bonus.put(id, extra);
        cookBaseline.put(id, cookedTotal(p));
        towers.remove(id);
        Abilities.tell(p, "Поручение «" + type.title + "»: " + type.description + ". Награда " + type.reward
                + " МВ, срок " + type.limitSeconds + " с");
        return true;
    }

    /** Возвращает true при выполнении поручения этим вызовом. */
    boolean progress(ServerPlayer p, QuestType type, int amount) {
        if (!board.progress(p.getUUID(), type, amount)) return false;
        int extra = bonus.getOrDefault(p.getUUID(), 0);
        boolean paid = extra > 0 && game.economy().payFromTreasury(p.getUUID(), extra);
        Abilities.tell(p, "Выполнено «" + type.title + "»: +" + (type.reward + (paid ? extra : 0)) + " МВ");
        Abilities.sound(p, SoundEvents.VILLAGER_CELEBRATE);
        return true;
    }

    /** Подданный отдаёт королю то, что держит в руке. */
    boolean deliver(ServerPlayer p, ServerPlayer king) {
        ItemStack hand = p.getMainHandItem();
        if (hand.isEmpty() || RoyalItems.isModItem(hand)) return false;
        Item item = hand.getItem();
        UUID id = p.getUUID();
        QuestBoard.Quest q = board.of(id).orElse(null);
        if (q != null && (q.type == QuestType.POTATOES && item == Items.POTATO
                || q.type == QuestType.MOB_LOOT && MOB_LOOT.contains(item)
                || q.type == QuestType.VALUABLE && VALUABLES.contains(item))) {
            int count = Math.min(hand.getCount(), q.type.goal - q.progress());
            give(king, hand.split(count));
            progress(p, q.type, count);
            return true;
        }
        if (game.abilities().court().has(id, Role.COOK) && COOKED.contains(item)
                && cooked.getOrDefault(id, 0) < 4) {
            int count = Math.min(hand.getCount(), 4 - cooked.getOrDefault(id, 0));
            give(king, hand.split(count));
            if (cooked.merge(id, count, Integer::sum) == 4) pay(p, "cook", 20);
            else Abilities.tell(p, "Повар: " + cooked.get(id) + "/4 блюд");
            return true;
        }
        return false;
    }

    private static void give(ServerPlayer to, ItemStack stack) {
        if (!to.getInventory().add(stack) && !stack.isEmpty()) {
            to.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                    to.level(), to.getX(), to.getY(), to.getZ(), stack));
        }
    }

    private void pay(ServerPlayer p, String job, int reward) {
        String key = "job-" + job + "-" + game.monarchy().reignId() + "-" + p.getUUID();
        if (game.economy().rewardOnce(key, p.getUUID(), reward)) Abilities.tell(p, "Работа выполнена: +" + reward + " МВ");
    }

    void blockPlaced(ServerPlayer p, BlockPos pos) {
        if (board.of(p.getUUID()).map(q -> q.type == QuestType.TOWER).orElse(false)
                && p.level().getBlockState(pos).canBeReplaced()) {
            pendingBlocks.put(p.getUUID(), pos.immutable());
        }
    }

    private void checkTower(ServerPlayer p, BlockPos pos) {
        if (p.level().getBlockState(pos).isAir()) return;
        Set<BlockPos> placed = towers.computeIfAbsent(p.getUUID(), k -> new HashSet<>());
        placed.add(pos);
        int best = 0;
        for (BlockPos base : placed) {
            int h = 0;
            while (placed.contains(base.above(h))) h++;
            best = Math.max(best, h);
        }
        int have = board.of(p.getUUID()).map(QuestBoard.Quest::progress).orElse(0);
        progress(p, QuestType.TOWER, best - have);
    }

    private int cookedTotal(ServerPlayer p) {
        int total = 0;
        for (Item item : COOKED) total += p.getStats().getValue(Stats.ITEM_CRAFTED.get(item));
        return total;
    }

    void tick(ServerPlayer king) {
        now++;
        board.tick();
        for (ServerPlayer p : game.server().getPlayerList().getPlayers()) {
            UUID id = p.getUUID();
            BlockPos placed = pendingBlocks.remove(id);
            if (placed != null) checkTower(p, placed);
            if (king == null || p == king || !p.isAlive()) continue;
            boolean near = p.level() == king.level() && p.distanceTo(king) <= 10;
            boolean shift = p.isShiftKeyDown();
            boolean before = Boolean.TRUE.equals(sneaking.put(id, shift));
            if (near && shift && !before && now - lastBow.getOrDefault(id, -100) >= 10) {
                lastBow.put(id, now);
                progress(p, QuestType.BOW, 1);
                if (game.abilities().court().has(id, Role.JESTER) && jesterBows.merge(id, 1, Integer::sum) == 5) {
                    pay(p, "jester", 10);
                }
            }
            if (now % 20 != 0) continue;
            BlockPos pos = p.blockPosition();
            BlockPos old = lastPos.put(id, pos);
            if (near) {
                progress(p, QuestType.STAY_NEAR, 1);
                if (old != null && !old.equals(pos)) progress(p, QuestType.FOLLOW, 1);
            }
            QuestBoard.Quest q = board.of(id).orElse(null);
            if (q != null && q.type == QuestType.COOK) {
                progress(p, QuestType.COOK, cookedTotal(p) - cookBaseline.getOrDefault(id, 0) - q.progress());
            }
        }
    }

    String status(UUID id) {
        return board.of(id).map(q -> " | " + q.type.title + " " + q.progress() + "/" + q.type.goal + " ("
                + q.secondsLeft() + " с)").orElse("");
    }

    void describe(ServerPlayer p) {
        board.of(p.getUUID()).ifPresentOrElse(
                q -> Abilities.tell(p, q.type.title + ": " + q.type.description + ". " + q.progress() + "/"
                        + q.type.goal + ", осталось " + q.secondsLeft() + " с, награда " + q.type.reward + " МВ"),
                () -> Abilities.tell(p, "У вас нет поручения"));
    }

    void openJobs(ServerPlayer p) {
        Menus.open(p, "Биржа слуг", List.of(
                job(p, Role.BODYGUARD, Items.IRON_SWORD, "Телохранитель", "30 с рядом с королём — 10 МВ"),
                job(p, Role.COOK, Items.COOKED_BEEF, "Личный повар", "Отдайте королю 4 блюда — 20 МВ"),
                job(p, Role.PORTER, Items.SADDLE, "Королевский носильщик", "Катайте короля 10 с — 8 МВ"),
                job(p, Role.JESTER, Items.BELL, "Главный шут", "5 поклонов королю — 10 МВ")));
    }

    private Menus.Button job(ServerPlayer p, Role role, Item icon, String name, String hint) {
        return new Menus.Button(icon, name, hint, () -> {
            takeJob(p, role, name);
            p.closeContainer();
        });
    }

    /** Повторный выбор увольняет. Одновременно только одна работа. */
    void takeJob(ServerPlayer p, Role role, String name) {
        var court = game.abilities().court();
        UUID id = p.getUUID();
        if (game.monarchy().isKing(id)) {
            Abilities.tell(p, "Король не работает");
            return;
        }
        boolean had = court.has(id, role);
        if (!had && role == Role.BODYGUARD && game.server().getPlayerList().getPlayers().stream()
                .anyMatch(o -> court.has(o.getUUID(), Role.BODYGUARD))) {
            Abilities.tell(p, "Место телохранителя занято");
            return;
        }
        for (Role r : new Role[] {Role.BODYGUARD, Role.COOK, Role.PORTER, Role.JESTER}) {
            if (court.has(id, r)) court.toggle(id, r);
        }
        if (!had) court.toggle(id, role);
        Abilities.tell(p, (had ? "Вы уволились: " : "Вы приняты: ") + name);
    }

    void newReign() {
        assignedThisReign.clear();
        cooked.clear();
        jesterBows.clear();
    }
}
