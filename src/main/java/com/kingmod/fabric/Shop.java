package com.kingmod.fabric;

import com.kingmod.core.Goods;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Магазин за личные монеты и королевская казна. */
final class Shop {
    static final String CHICKEN_TAG = "kingmod_chicken";
    private final KingGame game;
    private final Random random = new Random();
    private final List<Entity> chickens = new ArrayList<>();
    private final Set<String> tipped = new HashSet<>();
    private final Set<UUID> liveChickens = new HashSet<>();
    private int chickenTicks;

    Shop(KingGame game) { this.game = game; }

    boolean ownsChicken(Entity e) { return liveChickens.contains(e.getUUID()); }

    void open(ServerPlayer p) {
        Menus.open(p, "Королевский магазин: " + game.economy().balance(p.getUUID()) + " МВ", List.of(
                new Menus.Button(Items.LEATHER_HELMET, "Косметика", "Шляпы и одежда", () -> openCosmetics(p)),
                new Menus.Button(Items.CHEST, "Предметы", "Полезные мелочи", () -> openGoods(p)),
                new Menus.Button(Items.DIAMOND, "Ресурсы", "Еда, материалы, снаряжение", () -> openResources(p)),
                new Menus.Button(Items.EGG, "Мемные услуги", "Для ценителей", () -> openMemes(p))));
    }

    private void openCosmetics(ServerPlayer p) {
        Menus.open(p, "Косметика", List.of(
                sale(p, RoyalItems.PEASANT_HAT, "Шляпа крестьянина", 30, () -> give(p, new ItemStack(RoyalItems.PEASANT_HAT))),
                sale(p, RoyalItems.DIADEM, "Золотая диадема", 100, () -> give(p, new ItemStack(RoyalItems.DIADEM))),
                sale(p, RoyalItems.FOOL_CAP, "Шапка шута", 50, () -> give(p, new ItemStack(RoyalItems.FOOL_CAP))),
                sale(p, Items.LEATHER_CHESTPLATE, "Одежда слуги", 75, () -> {
                    ItemStack coat = new ItemStack(Items.LEATHER_CHESTPLATE);
                    coat.set(DataComponents.CUSTOM_NAME, Component.literal("Одежда слуги"));
                    return give(p, coat);
                })));
    }

    void openResources(ServerPlayer p) {
        Menus.open(p, "Ресурсы: " + game.economy().balance(p.getUUID()) + " МВ", Goods.ALL.stream().map(g -> {
            Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(g.item()));
            return new Menus.Button(item, g.name() + " — от " + g.price() + " МВ",
                    "Выберите количество", () -> openResourceQuantity(p, g, item));
        }).toList());
    }

    private void openResourceQuantity(ServerPlayer p, Goods goods, Item item) {
        List<Menus.Button> choices = new ArrayList<>();
        for (int packs : new int[] {1, 2, 4}) {
            int count = goods.count() * packs;
            int price = goods.price() * packs;
            choices.add(new Menus.Button(item, goods.name() + " ×" + count,
                    "Цена: " + price + " МВ", () -> {
                boolean bought = buy(p, goods.name() + " ×" + count, price,
                        () -> give(p, new ItemStack(item, count)));
                if (bought) openResources(p);
                else openResourceQuantity(p, goods, item);
            }));
        }
        Menus.open(p, "Количество: " + goods.name(), choices);
    }

    private void openGoods(ServerPlayer p) {
        Menus.open(p, "Предметы", List.of(
                sale(p, Items.FIREWORK_ROCKET, "Фейерверк", 15, () -> give(p, new ItemStack(Items.FIREWORK_ROCKET))),
                sale(p, Items.GOAT_HORN, "Рог призыва", 40, () -> give(p, new ItemStack(Items.GOAT_HORN))),
                sale(p, Items.NAME_TAG, "Именная табличка", 25, () -> give(p, new ItemStack(Items.NAME_TAG))),
                sale(p, Items.LEAD, "Поводок", 20, () -> give(p, new ItemStack(Items.LEAD)))));
    }

    private void openMemes(ServerPlayer p) {
        Menus.open(p, "Мемные услуги", List.of(
                sale(p, Items.FEATHER, "Кудахтанье случайному игроку", 50, () -> {
                    Abilities.sound(randomPlayer(), SoundEvents.CHICKEN_AMBIENT_BABY.value());
                    return true;
                }),
                sale(p, Items.FIREWORK_STAR, "Персональный фейерверк", 75, () -> {
                    firework(p);
                    return true;
                }),
                new Menus.Button(Items.PAPER, "Объявление — 100 МВ", "Команда: /king announce <текст>", p::closeContainer),
                sale(p, Items.BAKED_POTATO, "Титул «Главный картофель»", 150, () -> {
                    game.abilities().title(randomPlayer().getUUID(), "Главный картофель", 300);
                    return true;
                }),
                sale(p, Items.EGG, "Мини-дождь из куриц", 200, () -> chickenRain(randomPlayer()))));
    }

    private Menus.Button sale(ServerPlayer p, Item icon, String name, int price, BooleanSupplier deliver) {
        return new Menus.Button(icon, name + " — " + price + " МВ", "Нажмите, чтобы купить", () -> buy(p, name, price, deliver));
    }

    boolean buy(ServerPlayer p, String name, int price, BooleanSupplier deliver) {
        boolean ok = game.economy().purchase(p.getUUID(), price, deliver);
        Abilities.tell(p, ok ? "Куплено: " + name : "Покупка невозможна: мало денег или нет места");
        if (ok) game.save();
        return ok;
    }

    private static boolean give(ServerPlayer p, ItemStack stack) {
        // Только в свободный слот, чтобы часть покупки не пропала.
        return p.getInventory().getFreeSlot() >= 0 && p.getInventory().add(stack);
    }

    private ServerPlayer randomPlayer() {
        var players = game.server().getPlayerList().getPlayers();
        return players.get(random.nextInt(players.size()));
    }

    void firework(ServerPlayer p) {
        p.level().sendParticles(ParticleTypes.FIREWORK, p.getX(), p.getY() + 3, p.getZ(), 150, 0.3, 0.3, 0.3, 0.25);
        Abilities.sound(p, SoundEvents.FIREWORK_ROCKET_BLAST);
    }

    boolean chickenRain(ServerPlayer target) {
        if (!chickens.isEmpty()) return false;
        for (int i = 0; i < 10; i++) {
            var chicken = EntityTypes.CHICKEN.create(target.level(), EntitySpawnReason.MOB_SUMMONED);
            if (chicken == null) continue;
            chicken.snapTo(target.getX() + random.nextInt(7) - 3, target.getY() + 5, target.getZ() + random.nextInt(7) - 3);
            chicken.addTag(CHICKEN_TAG);
            liveChickens.add(chicken.getUUID());
            target.level().addFreshEntity(chicken);
            chickens.add(chicken);
        }
        chickenTicks = 30 * 20;
        return !chickens.isEmpty();
    }

    void tick() {
        if (chickenTicks > 0 && --chickenTicks == 0) {
            chickens.forEach(Entity::discard);
            chickens.clear();
            liveChickens.clear();
        }
    }

    void openTreasury(ServerPlayer king) {
        if (!game.monarchy().isKing(king.getUUID())) {
            Abilities.tell(king, "Казной распоряжается только король");
            return;
        }
        List<Menus.Button> buttons = new ArrayList<>();
        buttons.add(new Menus.Button(Items.FIREWORK_ROCKET, "Массовый фейерверк — 100 МВ", "Всем сразу", () -> {
            if (spend(king, 100)) game.server().getPlayerList().getPlayers().forEach(this::firework);
        }));
        buttons.add(new Menus.Button(Items.NAME_TAG, "Титул «Великолепный» — 50 МВ", "На 5 минут", () -> {
            if (spend(king, 50)) game.abilities().title(king.getUUID(), "Великолепный", 300);
        }));
        buttons.add(new Menus.Button(Items.PAPER, "Объявление — 50 МВ", "Команда: /king announce <текст>",
                king::closeContainer));
        for (ServerPlayer p : game.server().getPlayerList().getPlayers()) {
            if (p == king) continue;
            buttons.add(new Menus.Button(Items.PLAYER_HEAD, "Чаевые: " + p.getGameProfile().name(),
                    "10 МВ, раз в " + game.config().payPeriodMinutes() + " мин", () -> tip(king, p)));
        }
        Menus.open(king, "Казна: " + game.economy().treasury() + " МВ", buttons);
    }

    private boolean spend(ServerPlayer king, int price) {
        // Деньги из казны «сгорают»: зачислять их некому.
        boolean ok = game.monarchy().isKing(king.getUUID()) && game.economy().spendTreasury(price);
        if (!ok) Abilities.tell(king, "В казне не хватает монет");
        return ok;
    }

    void tip(ServerPlayer king, ServerPlayer to) {
        String key = game.period() + "-" + to.getUUID();
        if (!game.monarchy().isKing(king.getUUID()) || king == to || tipped.contains(key)) return;
        if (game.economy().payFromTreasury(to.getUUID(), 10)) {
            tipped.add(key);
            Abilities.tell(to, "Королевские чаевые: +10 МВ");
        }
    }

    void announce(ServerPlayer p, String text) {
        boolean paid = game.monarchy().isKing(p.getUUID())
                ? spend(p, 50)
                : game.economy().purchase(p.getUUID(), 100, () -> true);
        if (!paid) {
            Abilities.tell(p, "Не хватает монет");
            return;
        }
        Component message = Component.literal("[Объявление] " + p.getGameProfile().name() + ": " + text);
        game.server().getPlayerList().getPlayers().forEach(o -> o.sendSystemMessage(message));
    }
}
