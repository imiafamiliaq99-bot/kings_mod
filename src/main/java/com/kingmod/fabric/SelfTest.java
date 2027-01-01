package com.kingmod.fabric;

import com.kingmod.core.QuestType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Проверка механик на настоящем сервере с двумя манекенами. Включается переменной KINGMOD_SELFTEST. */
final class SelfTest {
    private static int t, failures;
    private static Human a, b;
    private static float health;

    private SelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) failures++;
        KingMod.LOG.info("SELFTEST {} {}", ok ? "ok" : "FAIL", what);
    }

    static void register(Supplier<KingGame> games) {
        List<Runnable> done = new ArrayList<>();
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            KingGame game = games.get();
            if (game == null || !done.isEmpty()) return;
            try {
                step(game, server.overworld());
            } catch (Throwable e) {
                failures++;
                KingMod.LOG.error("SELFTEST FAIL exception", e);
                t = 100000;
            }
            if (t >= 900) {
                done.add(() -> {});
                KingMod.LOG.info("SELFTEST DONE failures={}", failures);
                server.halt(false);
            }
        });
    }

    private static void step(KingGame game, ServerLevel level) {
        t++;
        var economy = game.economy();
        var abilities = game.abilities();
        if (t == 20) {
            for (int x = -20; x <= 20; x++) {
                for (int z = -20; z <= 20; z++) level.setBlockAndUpdate(new BlockPos(x, 200, z), Blocks.STONE.defaultBlockState());
            }
            game.spawnHuman(level, 0.5, 201, 0.5);
            a = game.human();
            b = Human.spawn(game.server(), level, "Vtoroy", 2.5, 201, 0.5);
        }
        if (t == 120) check(game.monarchy().crown(a.getUUID()), "назначение короля");
        if (t == 130) {
            check(a.getItemBySlot(EquipmentSlot.HEAD).is(RoyalItems.CROWN), "корона на короле");
            check(!b.getItemBySlot(EquipmentSlot.HEAD).is(RoyalItems.CROWN), "у подданного нет короны");
            check(a.getInventory().countItem(RoyalItems.LEASH) == 1, "поводок выдан один раз");
            health = a.getHealth();
            a.hurtServer(level, a.damageSources().generic(), 6);
            check(a.getHealth() == health, "король не получает урон");
            float other = b.getHealth();
            b.hurtServer(level, b.damageSources().generic(), 6);
            check(b.getHealth() < other, "подданный получает урон");
            abilities.use(a, b, RoyalItems.LEASH);
            check(abilities.role(b.getUUID()).equals("Слуга"), "поводок делает слугой");
            b.teleportTo(level, 14.5, 201, 0.5, java.util.Set.of(), 0, 0, false);
        }
        if (t == 220) {
            check(b.distanceTo(a) < 8, "слуга идёт за королём, расстояние " + b.distanceTo(a));
            abilities.use(a, b, RoyalItems.ROD);
        }
        if (t == 240) {
            check(RoyalItems.HATS.contains(b.getItemBySlot(EquipmentSlot.HEAD).getItem()), "модный приговор");
            b.teleportTo(level, a.getX() + 1.5, 201, a.getZ(), java.util.Set.of(), 0, 0, false);
            a.setShiftKeyDown(true);
            abilities.use(a, b, RoyalItems.LEASH);
            a.setShiftKeyDown(false);
        }
        if (t == 260) check(a.getVehicle() == b, "король верхом на игроке");
        if (t == 262) a.setShiftKeyDown(true);
        if (t == 280) {
            check(a.getVehicle() == null, "безопасный сход");
            a.setShiftKeyDown(false);
            b.teleportTo(level, a.getX() + 2, 201, a.getZ(), java.util.Set.of(), 0, 0, false);
            check(game.quests().assign(a, b, QuestType.BOW, 0), "назначение поручения");
        }
        if (t >= 300 && t < 600 && t % 25 == 0) b.bow();
        if (t == 600) {
            check(economy.balance(b.getUUID()) >= 15, "награда за поклоны");
            long before = economy.balance(b.getUUID());
            game.quests().assign(a, b, QuestType.POTATOES, 0);
            b.getInventory().setSelectedSlot(0);
            b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.POTATO, 16));
            game.quests().deliver(b, a);
            check(economy.balance(b.getUUID()) == before + 15, "награда за картошку");
            check(a.getInventory().countItem(Items.POTATO) == 16 && b.getMainHandItem().isEmpty(), "картошка у короля");
            long money = economy.balance(b.getUUID());
            check(game.shop().buy(b, "тест", 20, () -> b.getInventory().add(new ItemStack(Items.LEAD)))
                    && economy.balance(b.getUUID()) == money - 20, "покупка");
            check(!game.shop().buy(b, "тест", 100000, () -> true), "без денег не купить");
            game.shop().open(b);
            check(b.containerMenu != b.inventoryMenu, "меню магазина открывается");
            b.closeContainer();
            check(game.monarchy().crown(b.getUUID()), "смена короля");
        }
        if (t == 620) {
            check(!a.getItemBySlot(EquipmentSlot.HEAD).is(RoyalItems.CROWN)
                    && a.getInventory().countItem(RoyalItems.LEASH) == 0, "бывший король всё потерял");
            check(b.getItemBySlot(EquipmentSlot.HEAD).is(RoyalItems.CROWN), "новый король получил корону");
            check(abilities.role(b.getUUID()).equals("Подданный"), "роли сброшены");
            game.save();
            t = 900;
        }
    }
}
