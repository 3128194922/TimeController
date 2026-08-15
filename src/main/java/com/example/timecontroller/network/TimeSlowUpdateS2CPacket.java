package com.example.timecontroller.network;

import com.example.timecontroller.client.ClientTimeSlowManager;
import com.example.timecontroller.data.TimeSlowData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * S2C: 单条时缓状态更新 (新增/移除时广播)
 */
public class TimeSlowUpdateS2CPacket {

    private final UUID casterUUID;
    private final TimeSlowData data;   // removed=true 时为 null
    private final boolean removed;

    public TimeSlowUpdateS2CPacket(TimeSlowData data, boolean removed) {
        this.casterUUID = data.casterUUID();
        this.data = removed ? null : data;
        this.removed = removed;
    }

    /** 移除时使用: 只需 casterUUID,无需完整 data */
    public TimeSlowUpdateS2CPacket(UUID casterUUID, boolean removed) {
        this.casterUUID = casterUUID;
        this.data = null;
        this.removed = removed;
    }

    public TimeSlowUpdateS2CPacket(FriendlyByteBuf buf) {
        this.casterUUID = buf.readUUID();
        this.removed = buf.readBoolean();
        this.data = removed ? null : TimeSlowData.decode(buf);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(casterUUID);
        buf.writeBoolean(removed);
        if (!removed && data != null) {
            data.encode(buf);
        }
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (removed) {
                ClientTimeSlowManager.handleRemove(casterUUID);
            } else {
                ClientTimeSlowManager.handleAdd(data);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
