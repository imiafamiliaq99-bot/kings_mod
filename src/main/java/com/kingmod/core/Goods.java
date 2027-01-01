package com.kingmod.core;

import java.util.List;

/** Полезные ресурсы в магазине. Цены не позволяют зарабатывать на их сдаче по поручениям. */
public record Goods(String item, String name, int count, int price) {
    public static final List<Goods> ALL = List.of(
            new Goods("minecraft:bread", "Хлеб", 8, 45),
            new Goods("minecraft:cooked_beef", "Стейк", 8, 45),
            new Goods("minecraft:golden_carrot", "Золотая морковь", 8, 60),
            new Goods("minecraft:golden_apple", "Золотое яблоко", 1, 80),
            new Goods("minecraft:torch", "Факелы", 32, 20),
            new Goods("minecraft:oak_log", "Дубовые брёвна", 32, 30),
            new Goods("minecraft:cobblestone", "Булыжник", 64, 20),
            new Goods("minecraft:coal", "Уголь", 16, 35),
            new Goods("minecraft:iron_ingot", "Железные слитки", 8, 70),
            new Goods("minecraft:gold_ingot", "Золотой слиток", 1, 40),
            new Goods("minecraft:diamond", "Алмаз", 1, 120),
            new Goods("minecraft:arrow", "Стрелы", 32, 35),
            new Goods("minecraft:ender_pearl", "Жемчуг Края", 2, 70),
            new Goods("minecraft:experience_bottle", "Пузырьки опыта", 8, 80),
            new Goods("minecraft:obsidian", "Обсидиан", 8, 60),
            new Goods("minecraft:shield", "Щит", 1, 60),
            new Goods("minecraft:bow", "Лук", 1, 50),
            new Goods("minecraft:water_bucket", "Ведро воды", 1, 40));
}
