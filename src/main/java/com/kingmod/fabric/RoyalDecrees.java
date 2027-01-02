package com.kingmod.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Глобальные королевские указы. Состояние хранится в kingmod.properties мира.
 * Существующие существа не удаляются при введении запрета на появление.
 */
final class RoyalDecrees {
    private static final String PREFIX = "decree.";
    private static final String[] KILL_MOBS = {
            "minecraft:cow", "minecraft:sheep", "minecraft:pig", "minecraft:chicken",
            "minecraft:villager", "minecraft:iron_golem", "minecraft:wolf", "minecraft:horse"
    };
    private static final String[] SPAWN_MOBS = {
            "minecraft:zombie", "minecraft:skeleton", "minecraft:creeper", "minecraft:spider",
            "minecraft:enderman", "minecraft:phantom", "minecraft:witch", "minecraft:slime"
    };
    private static final String[] BLOCKS = {
            "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore", "minecraft:ancient_debris",
            "minecraft:gold_ore", "minecraft:deepslate_gold_ore", "minecraft:iron_ore",
            "minecraft:deepslate_iron_ore", "minecraft:oak_log", "minecraft:stone"
    };

    /** Цена введения запрета из казны; отмена бесплатна. */
    static final int KILL_PRICE = 20, SPAWN_PRICE = 30, BREAK_PRICE = 25;

    private final KingGame game;
    private final Set<String> killBans = new HashSet<>();
    private final Set<String> spawnBans = new HashSet<>();
    private final Set<String> blockBans = new HashSet<>();
    private final Map<String, Integer> spawnNotices = new HashMap<>();
    private int ticks;

    RoyalDecrees(KingGame game, Properties data) {
        this.game = game;
        for (String key : data.stringPropertyNames()) {
            if (!key.startsWith(PREFIX) || !"true".equalsIgnoreCase(data.getProperty(key))) continue;
            String value = key.substring(PREFIX.length());
            if (value.startsWith("kill.")) killBans.add(value.substring(5));
            else if (value.startsWith("spawn.")) spawnBans.add(value.substring(6));
            else if (value.startsWith("break.")) blockBans.add(value.substring(6));
        }
    }

    void save(Properties data) {
        data.stringPropertyNames().stream().filter(k -> k.startsWith(PREFIX)).toList()
                .forEach(data::remove);
        killBans.forEach(id -> data.setProperty(PREFIX + "kill." + id, "true"));
        spawnBans.forEach(id -> data.setProperty(PREFIX + "spawn." + id, "true"));
        blockBans.forEach(id -> data.setProperty(PREFIX + "break." + id, "true"));
    }

    void open(ServerPlayer king) {
        if (!requireKing(king)) return;
        Menus.open(king, "Королевские указы", List.of(
                new Menus.Button(Items.IRON_SWORD, "Запрет убийства",
                        "Запретить убивать существ — " + KILL_PRICE + " МВ из казны", () -> openMobList(king, "kill")),
                new Menus.Button(Items.SPAWNER, "Запрет появления",
                        "Запретить появление — " + SPAWN_PRICE + " МВ из казны", () -> openMobList(king, "spawn")),
                new Menus.Button(Items.BARRIER, "Запрет добычи",
                        "Запретить добычу — " + BREAK_PRICE + " МВ из казны", () -> openBlockList(king))));
    }

    private void openMobList(ServerPlayer king, String law) {
        if (!requireKing(king)) return;
        String[] ids = law.equals("kill") ? KILL_MOBS : SPAWN_MOBS;
        Set<String> active = law.equals("kill") ? killBans : spawnBans;
        List<Menus.Button> buttons = new ArrayList<>();
        Item icon = law.equals("kill") ? Items.IRON_SWORD : Items.SPAWNER;
        for (String id : ids) {
            String name = displayName(id);
            boolean enabled = active.contains(id);
            buttons.add(new Menus.Button(icon, (enabled ? "ЗАПРЕЩЕНО: " : "РАЗРЕШЕНО: ") + name,
                    enabled ? "Отменить запрет бесплатно"
                            : "Ввести запрет: " + price(law) + " МВ из казны (" + game.economy().treasury() + ")",
                    () -> {
                        toggleKnown(law, id);
                        game.save();
                        openMobList(king, law);
                    }));
        }
        buttons.add(new Menus.Button(Items.ARROW, "Назад", "К списку указов", () -> open(king)));
        Menus.open(king, law.equals("kill") ? "Запрет убийства" : "Запрет появления", buttons);
    }

    private void openBlockList(ServerPlayer king) {
        if (!requireKing(king)) return;
        List<Menus.Button> buttons = new ArrayList<>();
        for (String id : BLOCKS) {
            boolean enabled = blockBans.contains(id);
            buttons.add(new Menus.Button(Items.IRON_PICKAXE,
                    (enabled ? "§a[ЗАПРЕЩЕНО] " : "§7[РАЗРЕШЕНО] ") + displayName(id),
                    enabled ? "Отменить запрет бесплатно"
                            : "Ввести запрет: " + BREAK_PRICE + " МВ из казны (" + game.economy().treasury() + ")",
                    () -> {
                        toggleKnown("break", id);
                        game.save();
                        openBlockList(king);
                    }));
        }
        buttons.add(new Menus.Button(Items.ARROW, "Назад", "К списку указов", () -> open(king)));
        Menus.open(king, "Запрет добычи", buttons);
    }

    private boolean requireKing(ServerPlayer player) {
        if (game.monarchy().isKing(player.getUUID())) return true;
        Abilities.tell(player, "Издавать указы может только король");
        return false;
    }

    private static String displayName(String id) {
        int split = id.indexOf(':');
        String path = split >= 0 ? id.substring(split + 1) : id;
        String[] words = path.replace('_', ' ').split(" ");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (!result.isEmpty()) result.append(' ');
            result.append(word);
        }
        return result.toString();
    }

    private static int price(String law) {
        return switch (law) {
            case "kill" -> KILL_PRICE;
            case "spawn" -> SPAWN_PRICE;
            default -> BREAK_PRICE;
        };
    }

    private boolean toggleKnown(String law, String id) {
        Set<String> target = switch (law) {
            case "kill" -> killBans;
            case "spawn" -> spawnBans;
            case "break" -> blockBans;
            default -> throw new IllegalArgumentException("Unknown decree: " + law);
        };
        boolean enabled;
        if (target.remove(id)) enabled = false;
        else if (game.economy().spendTreasury(price(law))) { target.add(id); enabled = true; }
        else {
            ServerPlayer ruler = game.king();
            if (ruler != null) Abilities.tell(ruler, "Не хватает денег в казне: запрет стоит " + price(law)
                    + " МВ, есть " + game.economy().treasury());
            return false;
        }
        String text = switch (law) {
            case "kill" -> "убийство";
            case "spawn" -> "появление";
            default -> "добычу";
        };
        ServerPlayer king = game.king();
        if (king != null) Abilities.tell(king, "Указ: " + text + " — " + displayName(id)
                + (enabled ? " запрещено" : " разрешено"));
        game.server().getPlayerList().getPlayers().stream()
                .filter(p -> p != king)
                .forEach(p -> Abilities.tell(p, "Королевский указ: " + text + " — " + displayName(id)
                        + (enabled ? " запрещено" : " разрешено")));
        return true;
    }

    boolean toggleFromCommand(ServerPlayer king, String law, String rawId) {
        if (!requireKing(king)) return false;
        Identifier id;
        try {
            id = Identifier.parse(rawId);
        } catch (RuntimeException ex) {
            Abilities.tell(king, "Неверный ID. Пример: minecraft:zombie");
            return false;
        }
        boolean exists = switch (law) {
            case "kill", "spawn" -> BuiltInRegistries.ENTITY_TYPE.containsKey(id);
            case "break" -> BuiltInRegistries.BLOCK.containsKey(id);
            default -> false;
        };
        if (!exists) {
            Abilities.tell(king, "Неизвестный объект: " + rawId);
            return false;
        }
        if (!toggleKnown(law, id.toString())) return false;
        game.save();
        return true;
    }

    void list(ServerPlayer player) {
        Abilities.tell(player, "Запрет убийства: " + summary(killBans));
        Abilities.tell(player, "Запрет появления: " + summary(spawnBans));
        Abilities.tell(player, "Запрет добычи: " + summary(blockBans));
    }

    private static String summary(Set<String> values) {
        return values.isEmpty() ? "нет" : String.join(", ", values);
    }

    boolean allowDeath(LivingEntity victim, DamageSource source) {
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).toString();
        if (!killBans.contains(id) || !(source.getEntity() instanceof ServerPlayer attacker)) return true;
        // ALLOW_DEATH сам по себе не сбрасывает состояние смертельного урона.
        victim.setHealth(1.0f);
        Abilities.tell(attacker, "Королевский указ запрещает убивать: " + displayName(id));
        ServerPlayer king = game.king();
        if (king != null && king != attacker) {
            Abilities.tell(king, attacker.getGameProfile().name() + " нарушил указ об убийстве " + displayName(id));
        }
        return false;
    }

    boolean allowBlockBreak(ServerPlayer player, BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (!blockBans.contains(id)) return true;
        Abilities.tell(player, "Королевский указ запрещает добывать: " + displayName(id));
        ServerPlayer king = game.king();
        if (king != null && king != player) {
            Abilities.tell(king, player.getGameProfile().name() + " пытался добыть запрещённый блок: " + displayName(id));
        }
        return false;
    }

    boolean blocksSpawn(Entity entity) {
        if (!(entity instanceof LivingEntity) || entity instanceof ServerPlayer) return false;
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        if (!spawnBans.contains(id)) return false;
        if (ticks >= spawnNotices.getOrDefault(id, 0)) {
            spawnNotices.put(id, ticks + 200);
            ServerPlayer king = game.king();
            if (king != null) Abilities.tell(king, "Указ действует: появление " + displayName(id) + " заблокировано");
        }
        return true;
    }

    void tick() { ticks++; }
}
