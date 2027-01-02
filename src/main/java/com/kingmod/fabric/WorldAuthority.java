package com.kingmod.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Королевское управление погодой, природой, мобами и мировыми событиями. */
final class WorldAuthority {
    private final KingGame game;
    private int ticks;
    private int blessingTicks;
    private int disasterTicks;
    private int omenTicks;

    WorldAuthority(KingGame game) { this.game = game; }

    void open(ServerPlayer king) {
        if (!requireKing(king)) return;
        Menus.open(king, "Власть над миром", List.of(
                new Menus.Button(Items.WATER_BUCKET, "Управление погодой", "Ясно, дождь или гроза",
                        () -> weatherMenu(king)),
                new Menus.Button(Items.WHEAT, "Благословение земли", "Ускорить рост культур рядом с королём",
                        () -> bless(king)),
                new Menus.Button(Items.ZOMBIE_HEAD, "Королевские бедствия", "Запустить ограниченное нашествие",
                        () -> disasterMenu(king)),
                new Menus.Button(Items.NETHER_STAR, "Небесные знамения", "Запустить редкое небесное событие",
                        () -> omen(king)),
                new Menus.Button(Items.SHIELD, "Королевская гвардия", "Призвать волков-защитников",
                        () -> guard(king, 3)),
                new Menus.Button(Items.VILLAGER_SPAWN_EGG, "Указы для деревень", "Объявить королевскую поставку",
                        () -> villageDecree(king)),
                new Menus.Button(Items.SPAWNER, "Мобилизация монстров", "Запустить ограниченную волну мобов",
                        () -> mobilize(king)),
                new Menus.Button(Items.EGG, "Призвать любого моба", "Выбрать тип существа командой /king summon",
                        () -> Abilities.tell(king, "Команда: /king summon minecraft:zombie [количество]"))
        ));
    }

    private void weatherMenu(ServerPlayer king) {
        if (!requireKing(king)) return;
        Menus.open(king, "Королевская погода", List.of(
                new Menus.Button(Items.SUNFLOWER, "Ясная погода", "Цена: 5 МВ; ясно на 10 минут", () -> {
                    if (!charge(king, 5)) return;
                    game.server().setWeatherParameters(12000, 0, false, false);
                    announce("Король приказал: отныне ясная погода!");
                }),
                new Menus.Button(Items.WATER_BUCKET, "Дождь", "Цена: 5 МВ; дождь на 10 минут", () -> {
                    if (!charge(king, 5)) return;
                    game.server().setWeatherParameters(0, 12000, true, false);
                    announce("Король повелел вызвать дождь!");
                }),
                new Menus.Button(Items.TRIDENT, "Гроза", "Цена: 10 МВ; гроза на 5 минут", () -> {
                    if (!charge(king, 10)) return;
                    game.server().setWeatherParameters(0, 6000, true, true);
                    announce("Король повелел: да начнётся гроза!");
                }),
                new Menus.Button(Items.ARROW, "Назад", "К управлению миром", () -> open(king))
        ));
    }

    private void bless(ServerPlayer king) {
        if (!requireKing(king)) return;
        if (!charge(king, 12)) return;
        blessingTicks = 20 * 60;
        announce("Король благословил землю! Культуры рядом с ним растут быстрее в течение минуты.");
        ((ServerLevel) king.level()).sendParticles(ParticleTypes.HAPPY_VILLAGER, king.getX(), king.getY() + 1,
                king.getZ(), 50, 8, 3, 8, 0.1);
    }

    private void disasterMenu(ServerPlayer king) {
        if (!requireKing(king)) return;
        Menus.open(king, "Королевские бедствия", List.of(
                new Menus.Button(Items.ZOMBIE_HEAD, "Нашествие", "Ограниченная волна зомби и скелетов", () -> disaster(king)),
                new Menus.Button(Items.ARROW, "Назад", "К управлению миром", () -> open(king))
        ));
    }

    private void disaster(ServerPlayer king) {
        if (!requireKing(king)) return;
        if (disasterTicks > 0) { Abilities.tell(king, "Бедствие уже активно или ещё перезаряжается."); return; }
        if (!charge(king, 25)) return;
        disasterTicks = 20 * 180;
        spawnRing(king, entityType("zombie"), 4);
        spawnRing(king, entityType("skeleton"), 2);
        announce("КОРОЛЕВСКОЕ БЕДСТВИЕ: началось нашествие!");
    }

    private void omen(ServerPlayer king) {
        if (!requireKing(king)) return;
        if (omenTicks > 0) { Abilities.tell(king, "Небесное знамение ещё перезаряжается."); return; }
        if (!charge(king, 7)) return;
        omenTicks = 20 * 120;
        ServerLevel level = (ServerLevel) king.level();
        level.sendParticles(ParticleTypes.END_ROD, king.getX(), king.getY() + 18, king.getZ(),
                180, 18, 3, 18, 0.08);
        level.sendParticles(ParticleTypes.FIREWORK, king.getX(), king.getY() + 16, king.getZ(),
                90, 14, 4, 14, 0.12);
        announce("Небеса откликнулись на волю короля! Знамение замечено над королевством.");
    }

    private void guard(ServerPlayer king, int count) {
        if (!requireKing(king)) return;
        if (game.economy().treasury() < 19) { charge(king, 19); return; }
        int made = 0;
        for (int i = 0; i < count; i++) {
            Entity entity = entityType("wolf").create((ServerLevel) king.level(), EntitySpawnReason.COMMAND);
            if (entity instanceof Wolf wolf) {
                double angle = Math.PI * 2 * i / count;
                wolf.setPos(king.getX() + Math.cos(angle) * 2, king.getY(), king.getZ() + Math.sin(angle) * 2);
                wolf.setYRot(king.getYRot());
                wolf.tame(king);
                if (((ServerLevel) king.level()).addFreshEntity(wolf)) made++;
            }
        }
        if (made > 0) game.economy().spendTreasury(19);
        Abilities.tell(king, "Королевская гвардия призвана: " + made + " волков.");
        announce("Королевская гвардия прибыла защищать монарха!");
    }

    private void villageDecree(ServerPlayer king) {
        if (!requireKing(king)) return;
        if (!charge(king, 12)) return;
        announce("Королевский указ деревням: жители обязаны подготовить поставки ресурсов для казны!");
        Abilities.tell(king, "Первая версия указа объявляет поставку всем игрокам; учёт ресурсов деревень будет расширен отдельно.");
    }

    private void mobilize(ServerPlayer king) { disaster(king); }

    boolean summon(ServerPlayer king, String rawId, int count) {
        if (!requireKing(king)) return false;
        Identifier id;
        try { id = Identifier.parse(rawId); }
        catch (RuntimeException ex) { Abilities.tell(king, "Неверный ID существа."); return false; }
        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
            Abilities.tell(king, "Неизвестный тип существа: " + rawId);
            return false;
        }
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(id);
        if (type == null || id.equals(Identifier.parse("minecraft:player"))) {
            Abilities.tell(king, "Этот тип существа нельзя призвать.");
            return false;
        }
        int requested = Math.min(10, Math.max(1, count));
        long price = requested * 2L;
        if (game.economy().treasury() < price) { charge(king, price); return false; }
        int made = 0;
        for (int i = 0; i < requested; i++) {
            Entity entity = type.create((ServerLevel) king.level(), EntitySpawnReason.COMMAND);
            if (entity == null) continue;
            double angle = i * 2.399963;
            entity.setPos(king.getX() + Math.cos(angle) * (1.5 + i * 0.25),
                    king.getY(), king.getZ() + Math.sin(angle) * (1.5 + i * 0.25));
            entity.setYRot(king.getYRot());
            if (((ServerLevel) king.level()).addFreshEntity(entity)) made++;
        }
        if (made > 0) game.economy().spendTreasury(made * 2L);
        Abilities.tell(king, "По королевскому приказу призвано: " + made + " × " + id + " (цена " + (made * 2) + " МВ)");
        return made > 0;
    }

    private void spawnRing(ServerPlayer king, EntityType<?> type, int count) {
        for (int i = 0; i < count; i++) {
            Entity entity = type.create((ServerLevel) king.level(), EntitySpawnReason.EVENT);
            if (entity == null) continue;
            double angle = Math.PI * 2 * i / count;
            entity.setPos(king.getX() + Math.cos(angle) * 7, king.getY(), king.getZ() + Math.sin(angle) * 7);
            entity.setYRot(king.getYRot());
            ((ServerLevel) king.level()).addFreshEntity(entity);
        }
    }

    void tick() {
        ticks++;
        if (blessingTicks > 0) {
            blessingTicks--;
            ServerPlayer king = game.king();
            if (king != null && ticks % 40 == 0) growNearbyCrops(king);
        }
        if (disasterTicks > 0) disasterTicks--;
        if (omenTicks > 0) omenTicks--;
    }

    private void growNearbyCrops(ServerPlayer king) {
        ServerLevel level = (ServerLevel) king.level();
        BlockPos center = king.blockPosition();
        int grown = 0;
        for (int dx = -8; dx <= 8 && grown < 12; dx++) {
            for (int dz = -8; dz <= 8 && grown < 12; dz++) {
                for (int dy = -2; dy <= 2 && grown < 12; dy++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    BlockState state = level.getBlockState(pos);
                    if (state.getBlock() instanceof CropBlock crop && crop.getAge(state) < crop.getMaxAge()
                            && level.getRandom().nextInt(3) == 0) {
                        level.setBlock(pos, crop.getStateForAge(crop.getAge(state) + 1), 2);
                        grown++;
                    }
                }
            }
        }
        if (grown > 0) level.sendParticles(ParticleTypes.HAPPY_VILLAGER, king.getX(), king.getY() + 1,
                king.getZ(), 8, 4, 2, 4, 0.02);
    }

    private EntityType<?> entityType(String path) {
        return BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.fromNamespaceAndPath("minecraft", path));
    }

    private boolean charge(ServerPlayer king, long price) {
        if (game.economy().spendTreasury(price)) return true;
        Abilities.tell(king, "В казне недостаточно средств. Требуется " + price + " МВ.");
        return false;
    }

    private void announce(String message) {
        game.server().getPlayerList().getPlayers().forEach(p -> Abilities.tell(p, message));
    }

    /** Единая проверка для меню, всех кнопок и /king summon. */
    private boolean requireKing(ServerPlayer player) {
        if (game.uprising().active()) {
            Abilities.tell(player, "Во время восстания управление миром не работает");
            return false;
        }
        if (game.monarchy().isKing(player.getUUID())) return true;
        Abilities.tell(player, "Управлять миром может только король.");
        return false;
    }
}
