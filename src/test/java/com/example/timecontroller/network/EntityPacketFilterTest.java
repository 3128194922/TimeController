package com.example.timecontroller.network;

import com.example.timecontroller.mixin.ClientboundMoveEntityPacketAccessor;
import com.example.timecontroller.mixin.accessor.ClientboundEntityEventPacketAccessor;
import com.example.timecontroller.mixin.accessor.ClientboundRemoveMobEffectPacketAccessor;
import com.example.timecontroller.mixin.accessor.ClientboundRotateHeadPacketAccessor;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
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
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.lang.reflect.Field;
import sun.misc.Unsafe;

public final class EntityPacketFilterTest {

    private EntityPacketFilterTest() {
    }

    public static void main(String[] args) {
        shouldExtractStatePacketEntityIds();
        shouldClassifyLifecyclePackets();
        shouldNotTreatStatePacketsAsLifecyclePackets();
        shouldPassUnknownPackets();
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
        assertIds(rotateHeadPacket(24), 24);
        assertIds(entityEventPacket(25), 25);
        assertIds(updateMobEffectPacket(26), 26);
        assertIds(removeMobEffectPacket(27), 27);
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

    private static void shouldPassUnknownPackets() {
        assertIds(new UnknownPacket());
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

    private static ClientboundUpdateMobEffectPacket updateMobEffectPacket(int entityId) {
        try {
            ClientboundUpdateMobEffectPacket packet = (ClientboundUpdateMobEffectPacket)
                    UNSAFE.allocateInstance(ClientboundUpdateMobEffectPacket.class);
            ENTITY_ID_FIELD.setInt(packet, entityId);
            return packet;
        } catch (InstantiationException | IllegalAccessException exception) {
            throw new AssertionError("无法构造药效更新包测试夹具", exception);
        }
    }

    private static ClientboundRemoveMobEffectPacket removeMobEffectPacket(int entityId) {
        return new TestRemoveMobEffectPacket(entityId);
    }

    private static ClientboundRotateHeadPacket rotateHeadPacket(int entityId) {
        return new TestRotateHeadPacket(entityId);
    }

    private static ClientboundEntityEventPacket entityEventPacket(int entityId) {
        return new TestEntityEventPacket(entityId);
    }

    private static final class TestRotateHeadPacket extends ClientboundRotateHeadPacket
            implements ClientboundRotateHeadPacketAccessor {
        private final int entityId;

        private TestRotateHeadPacket(int entityId) {
            super(packetBuffer(entityId, false));
            this.entityId = entityId;
        }

        @Override
        public int timecontroller$getEntityId() {
            return entityId;
        }
    }

    private static final class TestEntityEventPacket extends ClientboundEntityEventPacket
            implements ClientboundEntityEventPacketAccessor {
        private final int entityId;

        private TestEntityEventPacket(int entityId) {
            super(packetBuffer(entityId, true));
            this.entityId = entityId;
        }

        @Override
        public int timecontroller$getEntityId() {
            return entityId;
        }
    }

    private static final class TestRemoveMobEffectPacket extends ClientboundRemoveMobEffectPacket
            implements ClientboundRemoveMobEffectPacketAccessor {
        private final int entityId;

        private TestRemoveMobEffectPacket(int entityId) {
            super(entityId, null);
            this.entityId = entityId;
        }

        @Override
        public int timecontroller$getEntityId() {
            return entityId;
        }
    }

    private static FriendlyByteBuf packetBuffer(int entityId, boolean entityEvent) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        if (entityEvent) {
            buf.writeInt(entityId);
        } else {
            buf.writeVarInt(entityId);
        }
        buf.writeByte(0);
        return buf;
    }

    private static final Unsafe UNSAFE = unsafe();
    private static final Field ENTITY_ID_FIELD = entityIdField();

    private static Unsafe unsafe() {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return (Unsafe) field.get(null);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("无法获取纯 Java 测试所需的对象分配器", exception);
        }
    }

    private static Field entityIdField() {
        try {
            Field field = ClientboundUpdateMobEffectPacket.class.getDeclaredField("entityId");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("药效更新包实体 ID 字段不存在", exception);
        }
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
                null,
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

    private static final class UnknownPacket implements Packet<ClientGamePacketListener> {
        @Override
        public void write(FriendlyByteBuf buf) {
        }

        @Override
        public void handle(ClientGamePacketListener listener) {
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
