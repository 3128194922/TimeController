package com.example.timecontroller.network;

import com.example.timecontroller.client.ClientTimeSlowManager;
import com.example.timecontroller.data.TimeSlowData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * S2C: 完整同步所有活跃时缓状态 (玩家加入/维度切换时发送)
 */
public class TimeSlowSyncS2CPacket {

    private final List<TimeSlowData> slows;

    public TimeSlowSyncS2CPacket(List<TimeSlowData> slows) {
        this.slows = slows;
    }

    public TimeSlowSyncS2CPacket(FriendlyByteBuf buf) {
        int count = buf.readInt();
        this.slows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            slows.add(TimeSlowData.decode(buf));
        }
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(slows.size());
        for (TimeSlowData data : slows) {
            data.encode(buf);
        }
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientTimeSlowManager.handleSync(slows));
        ctx.get().setPacketHandled(true);
    }
}
