package com.example.timecontroller.mixin;

import com.example.timecontroller.data.TimeSlowSavedData;
import com.example.timecontroller.TimeControllerMod;
import com.example.timecontroller.network.EntityPacketFilter;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.stream.IntStream;

/**
 * 玩家间视角隔离 Mixin (核心创新)
 * <p>
 * 拦截服务端→客户端的时停施法者状态包:
 * - 非施法者不会收到施法者的状态更新 (对方看到其"冻结")
 * - 生命周期包(生成/移除)始终放行,避免实体消失或残留
 * <p>
 * 这实现了"时间维度隔离": 时缓玩家之间可以互相看到动作,
 * 非时缓玩家看到的时缓玩家是静止的。
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplMixin {

    @Shadow
    public ServerPlayer player;

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), cancellable = true)
    private void onSend(Packet<?> packet, CallbackInfo ci) {
        // 快速排除: 没有活跃时缓时直接放行
        MinecraftServer server = player.getServer();
        if (server == null) return;
        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        if (data.getAllCasterUUIDs().isEmpty()) return;
        long currentTick = TimeControllerMod.getUnifiedGameTime(server);
        if (data.isActiveCaster(player.getUUID(), player.serverLevel().dimension().location(), currentTick)) return;
        if (EntityPacketFilter.isLifecyclePacket(packet)) return;

        if (containsTimeStoppedPlayer(packet, data, currentTick)) {
            ci.cancel();
        }
    }

    private boolean containsTimeStoppedPlayer(Packet<?> packet, TimeSlowSavedData data, long currentTick) {
        IntStream entityIds = EntityPacketFilter.extractEntityIds(packet);
        return entityIds
                .mapToObj(id -> player.level().getEntity(id))
                .filter(ServerPlayer.class::isInstance)
                .map(ServerPlayer.class::cast)
                .anyMatch(targetPlayer -> data.isActiveCaster(
                        targetPlayer.getUUID(), targetPlayer.serverLevel().dimension().location(), currentTick));
    }
}
