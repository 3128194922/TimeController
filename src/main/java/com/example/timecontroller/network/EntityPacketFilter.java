package com.example.timecontroller.network;

import com.example.timecontroller.mixin.ClientboundMoveEntityPacketAccessor;
import com.example.timecontroller.mixin.accessor.ClientboundEntityEventPacketAccessor;
import com.example.timecontroller.mixin.accessor.ClientboundRemoveMobEffectPacketAccessor;
import com.example.timecontroller.mixin.accessor.ClientboundRotateHeadPacketAccessor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityLinkPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;

import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * 时停玩家网络包分类辅助。
 * 未知包不猜字段、不拦截，避免在映射或下游模组变化时误伤兼容性。
 */
public final class EntityPacketFilter {

    private EntityPacketFilter() {
    }

    public static IntStream extractEntityIds(Packet<?> packet) {
        if (packet instanceof ClientboundMoveEntityPacket p) {
            return IntStream.of(((ClientboundMoveEntityPacketAccessor) p).getId());
        }
        if (packet instanceof ClientboundTeleportEntityPacket p) {
            return IntStream.of(p.getId());
        }
        if (packet instanceof ClientboundSetEntityMotionPacket p) {
            return IntStream.of(p.getId());
        }
        if (packet instanceof ClientboundAnimatePacket p) {
            return IntStream.of(p.getId());
        }
        if (packet instanceof ClientboundSetEntityDataPacket p) {
            return IntStream.of(p.id());
        }
        if (packet instanceof ClientboundHurtAnimationPacket p) {
            return IntStream.of(p.id());
        }
        if (packet instanceof ClientboundSetEquipmentPacket p) {
            return IntStream.of(p.getEntity());
        }
        if (packet instanceof ClientboundUpdateAttributesPacket p) {
            return IntStream.of(p.getEntityId());
        }
        if (packet instanceof ClientboundSetPassengersPacket p) {
            return IntStream.concat(IntStream.of(p.getVehicle()), Arrays.stream(p.getPassengers()));
        }
        if (packet instanceof ClientboundSetEntityLinkPacket p) {
            return IntStream.of(p.getSourceId(), p.getDestId());
        }
        if (packet instanceof ClientboundRotateHeadPacket p) {
            return IntStream.of(((ClientboundRotateHeadPacketAccessor) p).timecontroller$getEntityId());
        }
        if (packet instanceof ClientboundEntityEventPacket p) {
            return IntStream.of(((ClientboundEntityEventPacketAccessor) p).timecontroller$getEntityId());
        }
        if (packet instanceof ClientboundUpdateMobEffectPacket p) {
            return IntStream.of(p.getEntityId());
        }
        if (packet instanceof ClientboundRemoveMobEffectPacket p) {
            return IntStream.of(((ClientboundRemoveMobEffectPacketAccessor) p).timecontroller$getEntityId());
        }
        return IntStream.empty();
    }

    public static boolean isLifecyclePacket(Packet<?> packet) {
        return packet instanceof ClientboundAddEntityPacket
                || packet instanceof ClientboundRemoveEntitiesPacket;
    }
}
