package com.kingmod.fabric;

import com.kingmod.core.QuestType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Проверка механик на настоящем сервере с двумя манекенами. Включается переменной KINGMOD_SELFTEST. */
final class SelfTest {
    private static int t, failures;
    private static Human a, b, c, d;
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
            if (t >= 1300) {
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
            // Король теперь b, подданный a.
            economy.grant(a.getUUID(), 200);
            economy.grant(b.getUUID(), 200);
            economy.stipend(200, 100000);
            long before = economy.balance(a.getUUID());
            game.custom().text(b, a, 30, "станцевать");
            game.custom().done(b, a);
            check(economy.balance(a.getUUID()) == before + 30, "своё поручение текстом");
            b.getInventory().setSelectedSlot(0);
            b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COBBLESTONE));
            game.custom().need(b, a, b.getMainHandItem(), 5, 20);
            a.getInventory().setSelectedSlot(0);
            a.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COBBLESTONE, 8));
            check(game.custom().deliver(a, b) && a.getMainHandItem().getCount() == 3
                    && economy.balance(a.getUUID()) == before + 50, "своё поручение на предмет");
            for (var type : com.kingmod.core.Casino.Game.values()) {
                // Первая ставка принимается, следующие сразу после неё — нет.
                long money = economy.balance(a.getUUID());
                int payout = game.casino().play(a, type, 10);
                if (type == com.kingmod.core.Casino.Game.COIN) {
                    check(payout >= 0 && economy.balance(a.getUUID()) == money - 10 + payout, "ставка в казино");
                } else {
                    check(payout == -1 && economy.balance(a.getUUID()) == money, "пауза между ставками: " + type);
                }
            }
            game.casino().open(a);
            check(a.containerMenu != a.inventoryMenu, "меню казино открывается");
            a.closeContainer();
        }
        if (t == 640) {
            long money = economy.balance(a.getUUID());
            game.justice().punish(b, a, Justice.Kind.FINE);
            check(economy.balance(a.getUUID()) == money - 20, "штраф");
        }
        if (t == 645) {
            float hp = a.getHealth();
            a.hurtServer(level, a.damageSources().playerAttack(b), 4);
            check(a.getHealth() == hp, "вне восстания король не может бить людей");

            // Король выбирает предмет щелчком в инвентаре, подданный сдаёт его издалека.
            b.getInventory().add(new ItemStack(Items.IRON_INGOT));
            game.quests().openNeed(b, a);
            var menu = b.containerMenu;
            for (int i = 27; i < menu.slots.size(); i++) {
                if (menu.slots.get(i).getItem().is(Items.IRON_INGOT)) {
                    menu.clicked(i, 0, ContainerInput.PICKUP, b);
                    break;
                }
            }
            b.containerMenu.clicked(3, 0, ContainerInput.PICKUP, b);
            b.containerMenu.clicked(7, 0, ContainerInput.PICKUP, b);
            check(game.custom().status(a.getUUID()).contains("0/2"), "предмет выбран из инвентаря, количество 2");
            a.getInventory().clearContent();
            a.getInventory().add(new ItemStack(Items.IRON_INGOT, 5));
            int had = b.getInventory().countItem(Items.IRON_INGOT);
            game.quests().deliverRemote(a);
            check(a.getInventory().countItem(Items.IRON_INGOT) == 3
                    && b.getInventory().countItem(Items.IRON_INGOT) == had + 2
                    && game.custom().status(a.getUUID()).isEmpty(), "дистанционная сдача ресурсов");
        }
        if (t == 650) {
            long treasury = economy.treasury();
            check(game.decrees().toggleFromCommand(b, "kill", "minecraft:cow")
                    && economy.treasury() == treasury - 20, "запрет убийства стоит 20 из казны");
            check(game.decrees().toggleFromCommand(b, "kill", "minecraft:cow")
                    && economy.treasury() == treasury - 20, "отмена запрета бесплатна");
            long rest = economy.treasury();
            economy.spendTreasury(rest);
            check(!game.decrees().toggleFromCommand(b, "spawn", "minecraft:zombie") && economy.treasury() == 0,
                    "без денег запрет не вводится");
            economy.stipend(rest, Long.MAX_VALUE);
        }
        if (t == 660) {
            // Повторное наказание раньше 30 секунд запрещено, поэтому темницу проверяем напрямую.
            game.justice().jail(a, 30);
            a.teleportTo(level, a.getX() + 8, 201, a.getZ(), java.util.Set.of(), 0, 0, false);
        }
        if (t == 680) {
            check(game.justice().nearCell(a), "темница возвращает на место");
            long money = economy.balance(a.getUUID());
            b.hurtServer(level, b.damageSources().playerAttack(a), 4);
            check(economy.balance(a.getUUID()) == money - 10, "покушение на короля наказуемо");
            game.monarchy().crown(a.getUUID());
        }
        if (t == 700) {
            check(!game.justice().jailed(a.getUUID()), "амнистия при смене короля");
            economy.grant(b.getUUID(), 500);
            long money = economy.balance(b.getUUID());
            b.getInventory().clearContent();
            var bread = com.kingmod.core.Goods.ALL.get(0);
            check(game.shop().buy(b, bread.name(), bread.price(),
                    () -> b.getInventory().add(new ItemStack(Items.BREAD, bread.count())))
                    && economy.balance(b.getUUID()) == money - bread.price(), "покупка ресурса");
            game.shop().openResources(b);
            check(b.containerMenu != b.inventoryMenu, "меню ресурсов открывается");
            b.closeContainer();
        }
        var all = com.kingmod.core.RoyalEvent.values();
        if (t >= 720 && t < 720 + all.length * 10 && (t - 720) % 10 == 0) {
            var event = all[(t - 720) / 10];
            long money = economy.balance(b.getUUID());
            game.events().start(event);
            check(economy.balance(b.getUUID()) >= money + 5, "событие запускается и платит: " + event.title);
            if (event == com.kingmod.core.RoyalEvent.REVERSE) {
                check(game.events().reversed(b.getUUID()) && !game.events().reversed(a.getUUID()), "наоборот только подданным");
            }
        }
        if (t == 820) {
            long now = level.getGameTime();
            ChallengeGames chess = new ChallengeGames(KingChallenges.Game.CHESS, a.getUUID(), b.getUUID(), now);
            String[][] chessMoves = {
                    {"e2","e4"},{"e7","e5"},{"f1","c4"},{"b8","c6"},
                    {"d1","h5"},{"g8","f6"},{"h5","f7"}
            };
            for (int i = 0; i < chessMoves.length; i++) {
                String message = chess.move(i % 2 == 0 ? a : b, chessMoves[i][0], chessMoves[i][1]);
                check(!message.startsWith("Недопустимый") && !message.startsWith("На исходной"), "шахматный ход " + chessMoves[i][0] + "-" + chessMoves[i][1]);
            }
            check(chess.isFinished() && chess.result() == ChallengeGames.Result.CHALLENGER, "шахматный мат");

            ChallengeGames checkers = new ChallengeGames(KingChallenges.Game.CHECKERS, a.getUUID(), b.getUUID(), now);
            String checkersFirst = checkers.move(a, "b3", "a4");
            check(checkersFirst.contains("Шашки"), "первый ход в шашках b3-a4: " + checkersFirst);
            String checkersSecond = checkers.move(b, "a6", "b5");
            check(checkersSecond.contains("Шашки"), "ответный ход в шашках: " + checkersSecond);

            ChallengeGames backgammon = new ChallengeGames(KingChallenges.Game.BACKGAMMON, a.getUUID(), b.getUUID(), now);
            check(backgammon.roll(a).startsWith("Выпало"), "бросок кубиков в нардах");

            ChallengeGames ping = new ChallengeGames(KingChallenges.Game.PING_PONG, a.getUUID(), b.getUUID(), now);
            for (int i = 0; i < 11; i++) {
                ping.point(a, "challenger");
                ping.point(b, "challenger");
            }
            check(ping.isFinished() && ping.result() == ChallengeGames.Result.CHALLENGER, "пинг-понг — подтверждённый счёт");

            ChallengeGames quiz = new ChallengeGames(KingChallenges.Game.QUIZ, a.getUUID(), b.getUUID(), now);
            check(quiz.status(now).contains("Вопрос:"), "викторина выдаёт вопрос");
            check(quiz.tick(now + 401).contains("Следующий вопрос"), "викторина обновляет вопрос по таймеру");

        }
        if (t == 740) d = Human.spawn(game.server(), level, "Chetvertyi", 0.5, 201, 8.5);
        if (t == 865) {
            long treasury = economy.treasury();
            d.hurtServer(level, a.damageSources().playerAttack(a), 1000);
            check(!d.isAlive(), "во время восстания король может бить");
            check(economy.treasury() == treasury + 50, "убийство бунтовщика пополняет казну");
        }
        if (t == 830) {
            c = Human.spawn(game.server(), level, "Tretiy", -2.5, 201, 0.5);
        }
        if (t == 840) {
            a = game.human();
            game.monarchy().crown(a.getUUID());
            economy.grant(b.getUUID(), 100);
            economy.grant(c.getUUID(), 100);
            long before = economy.balance(c.getUUID());
            game.betting().open(a.getUUID(), b.getUUID());
            check(!game.betting().place(a, "king", 10), "участник не ставит");
            check(game.betting().place(c, "king", 10) && economy.balance(c.getUUID()) == before - 10, "ставка принята");
            game.betting().close(null);
            check(economy.balance(c.getUUID()) == before, "отмена возвращает ставку");

            float healthBefore = a.getHealth();
            a.hurtServer(level, a.damageSources().generic(), 2);
            check(a.getHealth() == healthBefore, "до восстания король неуязвим");
            game.uprising().vote(b);
            check(!game.uprising().active(), "одного голоса из двух мало");
            game.uprising().vote(c);
            check(game.uprising().active(), "большинство поднимает восстание");
            check(game.uprising().secondsLeft() == 180, "восстание длится 3 минуты");
            long treasury = economy.treasury();
            check(!game.worldAuthority().summon(a, "minecraft:pig", 1) && economy.treasury() == treasury,
                    "во время восстания управление миром не работает");
        }
        if (t == 870) {
            a.hurtServer(level, b.damageSources().playerAttack(b), 1000);
            check(!a.isAlive(), "во время восстания король смертен");
            check(game.monarchy().isKing(b.getUUID()), "убийца получает корону");
            check(!game.uprising().active(), "восстание окончено");
        }
        if (t == 890) {
            game.save();
        }
        if (t == 900) {
            b.teleportTo(level, 0.5, 201, 0.5, java.util.Set.of(), 0, 0, false);
            c.teleportTo(level, 3.5, 201, 0.5, java.util.Set.of(), 0, 0, false);
        }
        if (t == 920) {
            abilities.use(b, c, RoyalItems.BELL);
            check(c.hasEffect(MobEffects.NAUSEA) && c.hasEffect(MobEffects.DARKNESS)
                    && c.hasEffect(MobEffects.SLOWNESS), "колокол оглушает");
        }
        if (t == 940) abilities.use(b, c, RoyalItems.ROD);
        if (t == 960) {
            check(c.distanceTo(b) > 5, "жезл отбрасывает, расстояние " + c.distanceTo(b));
            check(c.hasEffect(MobEffects.BLINDNESS), "жезл ослепляет");
            c.teleportTo(level, 3.5, 201, 0.5, java.util.Set.of(), 0, 0, false);
            abilities.useInAir(b, RoyalItems.HORN);
            check(game.justice().kneeling(c.getUUID()) && c.isShiftKeyDown(), "рог ставит на колени");
        }
        if (t == 990) check(c.distanceTo(b) > 4, "рог отбрасывает, расстояние " + c.distanceTo(b));
        if (t == 1085) {
            check(!game.justice().kneeling(c.getUUID()) && !c.isShiftKeyDown(), "после рога можно встать");
            c.teleportTo(level, 3.5, 201, 0.5, java.util.Set.of(), 90 + 180, 0, false);
            abilities.use(b, c, RoyalItems.CARROT);
        }
        if (t == 1095) {
            // Угол считаем по настоящим позициям: манекены могли чуть сместиться.
            float toKing = (float) Math.toDegrees(Math.atan2(b.getZ() - c.getZ(), b.getX() - c.getX())) - 90;
            float off = Math.abs(net.minecraft.util.Mth.wrapDegrees(c.getYRot() - toKing));
            check(c.hasEffect(MobEffects.GLOWING) && off < 15, "морковка поворачивает взгляд на короля, ошибка "
                    + off + "°, позиции " + c.position() + " -> " + b.position());
            abilities.use(b, c, RoyalItems.LEASH);
            check(abilities.role(c.getUUID()).equals("Слуга") && c.hasEffect(MobEffects.MINING_FATIGUE), "поводок связывает");
        }
        if (t == 1110) {
            abilities.use(b, c, RoyalItems.LEASH);
            check(!abilities.court().has(c.getUUID(), com.kingmod.core.Court.Role.SERVANT) && !c.hasEffect(MobEffects.MINING_FATIGUE),
                    "поводок снимается");
        }
        if (t == 1125) {
            b.setShiftKeyDown(true);
            abilities.use(b, c, RoyalItems.ROD);
            b.setShiftKeyDown(false);
            check(abilities.court().has(c.getUUID(), com.kingmod.core.Court.Role.JUMPER), "жезл назначает прыгуна");
            game.monarchy().crown(c.getUUID());
            check(!c.hasEffect(MobEffects.GLOWING) && abilities.role(c.getUUID()).equals("Подданный"),
                    "смена власти снимает эффекты");
        }

        // Зомби на солнце: b — подданный, король c. Шлем нарочно надет.
        if (t == 1140) {
            command(game, "time set day");
            command(game, "weather clear");
            b.teleportTo(level, 0.5, 201, 0.5, java.util.Set.of(), 0, 0, false);
            b.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            game.justice().punish(c, b, Justice.Kind.ZOMBIE);
        }
        if (t == 1170) check(b.isOnFire() && b.getHealth() < 20, "зомби горит на солнце, здоровье " + b.getHealth());
        if (t == 1171) level.setBlockAndUpdate(b.blockPosition().above(3), Blocks.GLASS.defaultBlockState());
        if (t == 1180) {
            check(!b.isOnFire(), "под блоком (даже стеклом) не горит");
            health = b.getHealth();
        }
        if (t == 1205) check(b.getHealth() >= health, "под блоком здоровье не убывает");
        if (t == 1206) level.setBlockAndUpdate(b.blockPosition().above(3), Blocks.AIR.defaultBlockState());
        if (t == 1210) {
            check(b.isOnFire(), "вышел из-под блока — снова горит");
            command(game, "time set night");
        }
        if (t == 1215) {
            check(!b.isOnFire(), "ночью не горит");
            command(game, "time set day");
            command(game, "weather rain");
        }
        if (t == 1220) {
            check(!b.isOnFire(), "в дождь не горит");
            command(game, "weather clear");
        }
        if (t == 1225) {
            check(b.isOnFire(), "после дождя снова горит");
            game.monarchy().crown(b.getUUID());
            check(!b.isOnFire() && b.getMaxHealth() == 20, "конец превращения тушит");
        }
    }

    private static void command(KingGame game, String text) {
        game.server().getCommands().performPrefixedCommand(game.server().createCommandSourceStack(), text);
    }
}
