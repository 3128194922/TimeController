package com.example.timecontroller.network;

import com.example.timecontroller.data.ProjectileGravityManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * S2C: 同步数据包重力表 (玩家登录/数据包重载时发送)
 */
public class GravityTableSyncS2CPacket {

    private final Map<ResourceLocation, Double> table;

    public GravityTableSyncS2CPacket(Map<ResourceLocation, Double> table) {
        this.table = table;
    }

    public GravityTableSyncS2CPacket(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        this.table = new HashMap<>(count);
        for (int i = 0; i < count; i++) {
            table.put(buf.readResourceLocation(), buf.readDouble());
        }
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(table.size());
        for (Map.Entry<ResourceLocation, Double> e : table.entrySet()) {
            buf.writeResourceLocation(e.getKey());
            buf.writeDouble(e.getValue());
        }
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ProjectileGravityManager.setClientTable(table));
        ctx.get().setPacketHandled(true);
    }
}
