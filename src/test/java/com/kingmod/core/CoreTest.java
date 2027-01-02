package com.kingmod.core;

import java.nio.file.*;
import java.util.*;

public final class CoreTest {
    static int checks;

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        checks++;
    }

    static void check0(boolean ok) {
        if (!ok) throw new AssertionError("повторный запуск события");
    }

    public static void main(String[] args) throws Exception {
        KingConfig cfg = KingConfig.defaults();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        List<UUID> changes = new ArrayList<>();
        Monarchy m = new Monarchy(cfg, new Random(1), 0, (old, now) -> changes.add(now));

        m.tick();
        check(m.king().isEmpty(), "без игроков нет короля");
        m.join(a);
        check(m.isKing(a), "единственный игрок — король");
        for (int i = 0; i < 1200; i++) m.tick();
        check(m.isKing(a) && m.secondsLeft() == 0 && changes.size() == 1, "правление бессрочное");
        m.join(b);
        for (int i = 0; i < 1200 * 100; i++) m.tick();
        check(m.isKing(a), "второй игрок не отбирает корону автоматически");
        check(m.crown(b) && m.isKing(b) && !m.isKing(a), "победитель испытания получает корону");
        m.leave(b);
        check(m.king().isPresent() && !m.isKing(b), "выход короля — новый король");
        m.leave(m.king().orElseThrow());
        check(m.king().isEmpty(), "все вышли");

        Economy e = new Economy();
        check(!e.purchase(a, 10, () -> true), "без денег купить нельзя");
        check(e.rewardOnce("k", a, 100) && !e.rewardOnce("k", a, 100), "награда один раз");
        check(!e.purchase(a, 30, () -> false) && e.balance(a) == 100, "товар не выдан — деньги целы");
        check(e.purchase(a, 30, () -> true) && e.balance(a) == 70 && e.treasury() == 30, "покупка");
        check(!e.payFromTreasury(b, 31) && e.payFromTreasury(b, 30) && e.balance(b) == 30, "чаевые из казны");
        e.stipend(1000, 500);
        check(e.treasury() == 500, "лимит казны");

        QuestBoard q = new QuestBoard(e);
        check(q.assign(1, QuestType.POTATOES, b) && !q.assign(2, QuestType.BOW, b), "одно поручение");
        check(!q.progress(b, QuestType.BOW, 10), "чужой тип не засчитан");
        check(!q.progress(b, QuestType.POTATOES, 15) && q.progress(b, QuestType.POTATOES, 5), "выполнение");
        check(!q.progress(b, QuestType.POTATOES, 16) && e.balance(b) == 45, "нет повторной выплаты");
        q.assign(3, QuestType.BOW, a);
        for (int i = 0; i < 90 * 20; i++) q.tick();
        check(q.of(a).isEmpty(), "поручение просрочено");

        Path dir = Files.createTempDirectory("king");
        Path file = dir.resolve("economy.properties");
        EconomyStore.save(file, e.save());
        Economy r = Economy.load(EconomyStore.load(file));
        check(r.balance(a) == e.balance(a) && r.balance(b) == 45 && r.treasury() == 500, "сохранение балансов");
        check(!r.rewardOnce("k", a, 100), "защита от повтора после перезапуска");

        Court c = new Court();
        c.toggle(a, Court.Role.BODYGUARD);
        c.toggle(b, Court.Role.BODYGUARD);
        check(!c.has(a, Court.Role.BODYGUARD) && c.has(b, Court.Role.BODYGUARD), "один телохранитель");
        c.clear();
        check(!c.has(b, Court.Role.BODYGUARD), "роли сброшены");

        Economy we = new Economy();
        Wages w = new Wages(we);
        int paid = 0;
        for (int i = 0; i < 300; i++) paid += w.second(Wages.Job.SERVANT, a, 1, 30, 5, 2);
        check(paid == 10 && we.balance(a) == 10, "лимит выплат слуге за период");
        for (int i = 0; i < 30; i++) w.second(Wages.Job.SERVANT, a, 2, 30, 5, 2);
        check(we.balance(a) == 15, "новый период — новые выплаты");

        Monarchy forced = new Monarchy(cfg, new Random(2), 0, (old, now) -> {});
        forced.join(a);
        forced.join(b);
        check(forced.crown(b) && forced.isKing(b) && !forced.crown(UUID.randomUUID()), "назначение короля");

        Economy ce = new Economy();
        check(Casino.play(ce, a, Casino.Game.COIN, 10, new Random(1)) == null, "без денег не сыграть");
        ce.grant(a, 100);
        check(Casino.play(ce, a, Casino.Game.COIN, 51, new Random(1)) == null, "лимит ставки");
        for (Casino.Game g : Casino.Game.values()) {
            ce.grant(a, 10_000_000);
            Random rnd = new Random(7);
            long back = 0;
            for (int i = 0; i < 100_000; i++) back += Casino.play(ce, a, g, 10, rnd).payout();
            check(back < 1_000_000 && back > 750_000, "казино в среднем забирает часть ставки: " + g + " " + back);
        }

        Economy te = new Economy();
        RoyalTasks tasks = new RoyalTasks(te);
        te.stipend(100, 500);
        check(!tasks.create(a, "x", null, 1, 101, 60), "награда ограничена");
        check(tasks.create(a, "x", null, 1, 100, 60), "поручение создано");
        check(te.treasury() == 0 && tasks.reserved() == 100 && !tasks.create(b, "y", null, 1, 1, 60), "резерв казны");
        check(tasks.complete(a) && !tasks.complete(a) && te.balance(a) == 100, "выплата один раз");
        te.stipend(40, 500);
        tasks.create(b, "камень", "minecraft:stone", 3, 40, 1);
        check(tasks.deliver(b, "minecraft:dirt", 3) == 0 && tasks.deliver(b, "minecraft:stone", 2) == 2, "сдача предметов");
        for (int i = 0; i < 20; i++) tasks.tick();
        check(tasks.of(b).isEmpty() && te.treasury() == 40, "просрочка возвращает деньги в казну");
        check(te.fine(a, 500) == 100 && te.balance(a) == 0 && te.treasury() == 140, "штраф не уводит в минус");

        Properties quick = new Properties();
        quick.setProperty("eventChance", "1");
        quick.setProperty("eventIntervalSeconds", "5");
        for (RoyalEvent ev : RoyalEvent.values()) quick.setProperty(EventScheduler.key(ev), ev == RoyalEvent.LUCK ? "1" : "0");
        EventScheduler es = new EventScheduler(KingConfig.from(quick), quick, new Random(3));
        int started = 0;
        for (int i = 0; i < 100; i++) if (es.tick().isPresent()) started++;
        check(started == 1 && es.active().orElseThrow() == RoyalEvent.LUCK, "событие с учётом весов");
        for (int i = 0; i < 99; i++) check0(es.tick().isEmpty());
        check(es.active().isPresent(), "пока событие идёт, новое не начинается");

        for (Goods good : Goods.ALL) {
            double unit = (double) good.price() / good.count();
            if (good.item().endsWith("bread") || good.item().endsWith("cooked_beef")) check(unit * 4 > 20, "не фармится поваром: " + good.name());
            if (good.item().endsWith("gold_ingot") || good.item().endsWith("diamond")) check(unit > QuestType.VALUABLE.reward, "не фармится данью: " + good.name());
            if (good.item().endsWith("ender_pearl")) check(unit * 5 > QuestType.MOB_LOOT.reward, "не фармится трофеями");
        }

        check(PayPeriod.of(599_999, 10) == 0 && PayPeriod.of(600_000, 10) == 1, "период 10 минут");
        check(KingConfig.defaults().payPeriodMinutes() == 10, "период по умолчанию");

        Economy be = new Economy();
        UUID third = UUID.randomUUID();
        be.grant(a, 100);
        be.grant(b, 100);
        be.grant(third, 100);
        BetPool pool = new BetPool(be);
        check(!pool.place(a, true, 4) && !pool.place(a, true, 51), "границы ставки");
        check(pool.place(a, true, 10) && !pool.place(a, false, 10) && be.balance(a) == 90, "одна ставка");
        pool.place(b, true, 30);
        pool.place(third, false, 20);
        pool.settle(true);
        check(be.balance(a) == 105 && be.balance(b) == 115 && be.balance(third) == 80, "выигрыш за счёт проигравших");
        pool.place(a, true, 10);
        check(pool.settle(false).isEmpty() && be.balance(a) == 105, "без выигравших — возврат");

        System.out.println("OK: " + checks + " проверок пройдено");
    }
}
