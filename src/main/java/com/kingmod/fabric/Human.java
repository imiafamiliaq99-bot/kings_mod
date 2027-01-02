package com.kingmod.fabric;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

/** «Человек»: серверный игрок-манекен без клиента. Для проверки механик в одиночку. */
final class Human extends ServerPlayer {
    static final String NAME = "Chelovek";

    /** Соединение, которое никуда ничего не отправляет. */
    private static final class SilentConnection extends net.minecraft.network.Connection {
        SilentConnection() {
            super(PacketFlow.SERVERBOUND);
        }

        @Override
        public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {
            // Получателя нет.
        }
    }

    private int sneakTicks;

    private Human(MinecraftServer server, ServerLevel level, GameProfile profile) {
        super(server, level, profile, ClientInformation.createDefault());
    }

    static Human spawn(MinecraftServer server, ServerLevel level, String name, double x, double y, double z) {
        GameProfile profile = new GameProfile(
                UUID.nameUUIDFromBytes(("kingmod:" + name).getBytes(StandardCharsets.UTF_8)), name);
        Human human = new Human(server, level, profile);
        SilentConnection connection = new SilentConnection();
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, human, CommonListenerCookie.createInitial(profile, false));
        human.setHealth(human.getMaxHealth());
        human.teleportTo(level, x, y, z, java.util.Set.of(), 0, 0, false);
        return human;
    }

    /** Один «поклон»: присесть на полсекунды. */
    void bow() {
        sneakTicks = 10;
        setShiftKeyDown(true);
    }

    /** Принудительный поклон на заданное время. */
    void kneel(int ticks) {
        sneakTicks = ticks;
        setShiftKeyDown(true);
    }

    @Override
    public void tick() {
        if (sneakTicks > 0 && --sneakTicks == 0) setShiftKeyDown(false);
        connection.tickClientLoadTimeout();
        if (tickCount % 10 == 0) {
            connection.resetPosition();
            level().getChunkSource().move(this);
        }
        super.tick();
        Vec3 before = position();
        Vec3 velocity = getDeltaMovement();
        doTick();
        // Движение игрока обычно считает клиент. Если игра сама не сдвинула манекен, считаем здесь.
        if (!isPassenger() && position().equals(before)) {
            Vec3 step = new Vec3(velocity.x, velocity.y - 0.08, velocity.z);
            move(MoverType.SELF, step);
            setDeltaMovement(step.x * 0.6, onGround() ? 0 : step.y * 0.98, step.z * 0.6);
        }
    }
}
