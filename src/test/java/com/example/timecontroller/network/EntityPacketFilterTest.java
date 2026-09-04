package com.example.timecontroller.network;

import com.example.timecontroller.mixin.EntityPacketFilter;
import com.example.timecontroller.mixin.ClientboundMoveEntityPacketAccessor;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityLinkPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class EntityPacketFilterTest {

    private EntityPacketFilterTest() {
    }

    public static void main(String[] args) {
        shouldExtractStatePacketEntityIds();
        shouldClassifyLifecyclePackets();
        shouldNotTreatStatePacketsAsLifecyclePackets();
    }

    private static void shouldExtractStatePacketEntityIds() {
        assertIds(movePacket(11), 11);
        assertIds(teleportPacket(12), 12);
        assertIds(new ClientboundSetEntityMotionPacket(13, Vec3.ZERO), 13);
        assertIds(animatePacket(14), 14);
        assertIds(new ClientboundSetEntityDataPacket(15, List.of()), 15);
        assertIds(new ClientboundHurtAnimationPacket(16, 90.0F), 16);
        assertIds(new ClientboundSetEquipmentPacket(17, List.of()), 17);
        assertIds(updateAttributesPacket(18), 18);
        assertIds(passengersPacket(19, 20, 21), 19, 20, 21);
        assertIds(entityLinkPacket(22, 23), 22, 23);
    }

    private static void shouldClassifyLifecyclePackets() {
        require(EntityPacketFilter.isLifecyclePacket(addEntityPacket(24)),
                "生成包应识别为生命周期包");
        require(EntityPacketFilter.isLifecyclePacket(new ClientboundRemoveEntitiesPacket(25, 26)),
                "移除包应识别为生命周期包");
    }

    private static void shouldNotTreatStatePacketsAsLifecyclePackets() {
        require(!EntityPacketFilter.isLifecyclePacket(new ClientboundSetEntityDataPacket(27, List.of())),
                "实体元数据包不应识别为生命周期包");
        require(!EntityPacketFilter.isLifecyclePacket(passengersPacket(28, 29)),
                "骑乘关系包不应识别为生命周期包");
    }

    private static void assertIds(Packet<?> packet, int... expected) {
        int[] actual = EntityPacketFilter.extractEntityIds(packet).toArray();
        require(Arrays.equals(actual, expected),
                "实体 ID 提取错误, expected=" + Arrays.toString(expected) + ", actual=" + Arrays.toString(actual));
    }

    private static ClientboundTeleportEntityPacket teleportPacket(int entityId) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(entityId);
        buf.writeDouble(1.0D);
        buf.writeDouble(2.0D);
        buf.writeDouble(3.0D);
        buf.writeByte(0);
        buf.writeByte(0);
        buf.writeBoolean(true);
        return new ClientboundTeleportEntityPacket(buf);
    }

    private static ClientboundAnimatePacket animatePacket(int entityId) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(entityId);
        buf.writeByte(ClientboundAnimatePacket.SWING_MAIN_HAND);
        return new ClientboundAnimatePacket(buf);
    }

    private static ClientboundUpdateAttributesPacket updateAttributesPacket(int entityId) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(entityId);
        buf.writeCollection(List.of(), (packetBuf, ignored) -> {
        });
        return new ClientboundUpdateAttributesPacket(buf);
    }

    private static ClientboundSetPassengersPacket passengersPacket(int vehicleId, int... passengers) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(vehicleId);
        buf.writeVarIntArray(passengers);
        return new ClientboundSetPassengersPacket(buf);
    }

    private static ClientboundSetEntityLinkPacket entityLinkPacket(int sourceId, int destId) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeInt(sourceId);
        buf.writeInt(destId);
        return new ClientboundSetEntityLinkPacket(buf);
    }

    private static ClientboundMoveEntityPacket movePacket(int entityId) {
        return new TestMovePacket(entityId);
    }

    private static ClientboundAddEntityPacket addEntityPacket(int entityId) {
        return new ClientboundAddEntityPacket(entityId,
                new UUID(0L, entityId),
                1.0D,
                2.0D,
                3.0D,
                0.0F,
                0.0F,
                EntityType.BAT,
                0,
                Vec3.ZERO,
                0.0D);
    }

    private static final class TestMovePacket extends ClientboundMoveEntityPacket.Pos
            implements ClientboundMoveEntityPacketAccessor {
        private final int entityId;

        private TestMovePacket(int entityId) {
            super(entityId, (short) 1, (short) 2, (short) 3, true);
            this.entityId = entityId;
        }

        @Override
        public int getId() {
            return entityId;
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
