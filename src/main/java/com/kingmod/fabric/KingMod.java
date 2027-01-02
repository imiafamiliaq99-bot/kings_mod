package com.kingmod.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.world.item.BlockItem;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class KingMod implements ModInitializer {
    public static final String ID = "kingmod";
    static final Logger LOG = LoggerFactory.getLogger(ID);
    private KingGame game;
    private static KingMod instance;
    private long lastNoHitNotice;

    /** Для автоматических тестов. */
    static KingGame game() { return instance.game; }

    /** Вызывается mixin-ом до добавления нового существа в мир. */
    public static boolean isRoyalSpawnBlocked(Entity entity) {
        return instance != null && instance.game != null && instance.game.decrees().blocksSpawn(entity);
    }

    @Override
    public void onInitialize() {
        instance = this;
        RoyalItems.init();
        PayloadTypeRegistry.clientboundPlay().register(HudPayload.TYPE, HudPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DisguisePayload.TYPE, DisguisePayload.CODEC);

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || game == null
                    || !(player instanceof ServerPlayer king) || !(entity instanceof ServerPlayer target)) {
                return InteractionResult.PASS;
            }
            if (!game.monarchy().isKing(king.getUUID())) {
                return game.monarchy().isKing(target.getUUID()) && (game.custom().deliver(king, target) || game.quests().deliver(king, target))
                        ? InteractionResult.SUCCESS : InteractionResult.PASS;
            }
            Item item = king.getMainHandItem().getItem();
            if (!RoyalItems.REGALIA.contains(item)) return InteractionResult.PASS;
            game.abilities().use(king, target, item);
            return InteractionResult.SUCCESS;
        });
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (level.isClientSide() || game == null || !(player instanceof ServerPlayer king))
                return InteractionResult.PASS;
            Item item = king.getItemInHand(hand).getItem();
            if (item == RoyalItems.MENU) {
                KingMenus.open(king, game);
                return InteractionResult.SUCCESS;
            }
            if (!game.monarchy().isKing(king.getUUID())) return InteractionResult.PASS;
            if (item != RoyalItems.BELL && item != RoyalItems.HORN) return InteractionResult.PASS;
            game.abilities().useInAir(king, item);
            return InteractionResult.SUCCESS;
        });

        List<Entity> discard = new ArrayList<>();
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ItemEntity item && RoyalItems.isModItem(item.getItem())) discard.add(entity);
            if (entity.entityTags().contains(Shop.CHICKEN_TAG)
                    && (game == null || !game.shop().ownsChicken(entity))) discard.add(entity);
        });
        ServerTickEvents.START_SERVER_TICK.register(server -> {
            discard.forEach(Entity::discard);
            discard.clear();
        });

        ServerLifecycleEvents.SERVER_STARTED.register(server -> game = new KingGame(server));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (game != null) {
                game.removeHuman();
                game.save();
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> game = null);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (game != null) game.tick();
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (game != null) game.join(handler.getPlayer());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (game != null) game.leave(handler.getPlayer());
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (game != null && entity instanceof ServerPlayer victim && source.getEntity() instanceof ServerPlayer attacker
                    && attacker != victim && !game.uprising().active()) {
                if (game.monarchy().isKing(victim.getUUID())) {
                    game.justice().assault(attacker);
                } else if (game.monarchy().isKing(attacker.getUUID())) {
                    long time = attacker.level().getGameTime();
                    if (time - lastNoHitNotice >= 60 || time < lastNoHitNotice) {
                        lastNoHitNotice = time;
                        Abilities.tell(attacker, "Король не может бить людей, пока нет восстания");
                    }
                    return false;
                }
            }
            return !isProtected(entity, source);
        });
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) ->
                !isProtected(entity, source) && (game == null || game.decrees().allowDeath(entity, source)));

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (game != null && entity instanceof ServerPlayer victim) game.uprising().onDeath(victim, source);
        });

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                game == null || !(player instanceof ServerPlayer serverPlayer)
                        || game.decrees().allowBlockBreak(serverPlayer, state));

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!level.isClientSide() && game != null && player instanceof ServerPlayer p
                    && p.getItemInHand(hand).getItem() instanceof BlockItem) {
                game.quests().blockPlaced(p, hit.getBlockPos().relative(hit.getDirection()));
            }
            return InteractionResult.PASS;
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) ->
                KingCommands.register(dispatcher, () -> game));

        if (System.getenv("KINGMOD_SELFTEST") != null) SelfTest.register(() -> game);
    }

    /** Бездна и /kill пробивают защиту, иначе король падал бы бесконечно. */
    private boolean isProtected(LivingEntity entity, DamageSource source) {
        return game != null && entity instanceof ServerPlayer player
                && game.monarchy().isKing(player.getUUID())
                && !game.uprising().active()
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }
}
