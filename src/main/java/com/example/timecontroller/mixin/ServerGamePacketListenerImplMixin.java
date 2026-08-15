package com.example.timecontroller.mixin;

import com.example.timecontroller.data.TimeSlowSavedData;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 玩家间视角隔离 Mixin (核心创新)
 * <p>
 * 拦截服务端→客户端的实体广播包:
 * - 时缓玩家(caster)的移动包 → 不转发给非时缓玩家 (对方看到其"冻结")
 * - 时缓玩家的移动包 → 正常转发给其他时缓玩家 (互相可见)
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

        // 提取包关联的实体 id
        int entityId = extractEntityId(packet);
        if (entityId == -1) return;

        // 查找实体
        Entity entity = player.level().getEntity(entityId);
        if (entity == null) return;

        // 只过滤玩家实体的移动包 (非玩家实体的冻结由 tick 跳过实现)
        if (!(entity instanceof ServerPlayer targetPlayer)) return;

        boolean targetIsCaster = data.isCaster(targetPlayer.getUUID());
        boolean receiverIsCaster = data.isCaster(player.getUUID());

        // 核心: 时缓玩家 → 非时缓玩家 = 搁置
        if (targetIsCaster && !receiverIsCaster) {
            ci.cancel();
        }
    }

    /**
     * 从各种实体相关包中提取实体 id
     * (ClientboundSetEntityDataPacket 暂不支持: 该类为 final,无法通过 accessor mixin 注入)
     */
    private int extractEntityId(Packet<?> packet) {
        if (packet instanceof ClientboundMoveEntityPacket p)
            return ((ClientboundMoveEntityPacketAccessor) p).getId();
        if (packet instanceof ClientboundTeleportEntityPacket p) return p.getId();
        if (packet instanceof ClientboundSetEntityMotionPacket p) return p.getId();
        if (packet instanceof ClientboundAnimatePacket p) return p.getId();
        return -1;
    }
}
