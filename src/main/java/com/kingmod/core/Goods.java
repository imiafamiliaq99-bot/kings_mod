package com.kingmod.core;

import java.util.List;

/** Полезные ресурсы в магазине. Дешёвые цены: часть товаров выгодно сдавать по поручениям, но выплаты ограничены окнами. */
public record Goods(String item, String name, int count, int price) {
    public static final List<Goods> ALL = List.of(
            new Goods("minecraft:bread", "Хлеб", 8, 23),
            new Goods("minecraft:cooked_beef", "Стейк", 8, 23),
            new Goods("minecraft:golden_carrot", "Золотая морковь", 8, 30),
            new Goods("minecraft:golden_apple", "Золотое яблоко", 1, 40),
            new Goods("minecraft:torch", "Факелы", 32, 10),
            new Goods("minecraft:oak_log", "Дубовые брёвна", 32, 15),
            new Goods("minecraft:cobblestone", "Булыжник", 64, 10),
            new Goods("minecraft:coal", "Уголь", 16, 18),
            new Goods("minecraft:iron_ingot", "Железные слитки", 8, 35),
            new Goods("minecraft:gold_ingot", "Золотой слиток", 1, 20),
            new Goods("minecraft:diamond", "Алмаз", 1, 60),
            new Goods("minecraft:arrow", "Стрелы", 32, 18),
            new Goods("minecraft:ender_pearl", "Жемчуг Края", 2, 35),
            new Goods("minecraft:experience_bottle", "Пузырьки опыта", 8, 40),
            new Goods("minecraft:obsidian", "Обсидиан", 8, 30),
            new Goods("minecraft:shield", "Щит", 1, 30),
            new Goods("minecraft:bow", "Лук", 1, 25),
            new Goods("minecraft:water_bucket", "Ведро воды", 1, 20));
}
