package com.kingmod.fabric;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Синхронизирует визуальное превращение игрока со всеми клиентами. */
public record DisguisePayload(UUID playerId, int disguiseType) implements CustomPacketPayload {
    public static final Type<DisguisePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(KingMod.ID, "player_disguise"));
    public static final StreamCodec<FriendlyByteBuf, DisguisePayload> CODEC =
            CustomPacketPayload.codec(DisguisePayload::write, DisguisePayload::new);

    private DisguisePayload(FriendlyByteBuf buf) {
        this(buf.readUUID(), buf.readVarInt());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeUUID(playerId);
        buf.writeVarInt(disguiseType);
    }

    @Override
    public Type<DisguisePayload> type() {
        return TYPE;
    }
}
