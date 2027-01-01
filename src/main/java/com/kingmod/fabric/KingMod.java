package com.kingmod.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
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

    @Override
    public void onInitialize() {
        CrownItems.init();

        ServerLifecycleEvents.SERVER_STARTED.register(server -> game = new KingGame(server));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (game != null) game.save();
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

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !isProtected(entity, source));
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !isProtected(entity, source));

        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> dispatcher.register(
                Commands.literal("king").executes(c -> {
                    if (game == null) return 0;
                    String king = game.monarchy().king().map(game::name).orElse("—");
                    c.getSource().sendSystemMessage(Component.literal("Король: " + king + ", до смены "
                            + game.monarchy().secondsLeft() + " с. Казна: " + game.economy().treasury() + " МВ"));
                    return 1;
                })));
    }

    /** Бездна и /kill пробивают защиту, иначе король падал бы бесконечно. */
    private boolean isProtected(LivingEntity entity, DamageSource source) {
        return game != null && entity instanceof ServerPlayer player
                && game.monarchy().isKing(player.getUUID())
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }
}
