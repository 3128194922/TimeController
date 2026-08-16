package com.example.timecontroller.network;

import com.example.timecontroller.TimeControllerMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 网络包注册与发送
 */
public class ModMessages {

    private static final String PROTOCOL_VERSION = "1";

    public static final SimpleChannel INSTANCE = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(TimeControllerMod.MODID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int packetId = 0;

    private static int nextId() {
        return packetId++;
    }

    /**
     * 强制触发类初始化 (在 Mod 构造器中调用)
     * <p>
     * 必须在 mod loading 阶段触发 {@code INSTANCE} 的创建,
     * 否则延迟到运行时(如玩家登录事件)才初始化会抛出
     * "Registration of impl channels is locked"。
     */
    public static void init() {
        SimpleChannel ignored = INSTANCE;
    }

    public static void register() {
        INSTANCE.messageBuilder(TimeSlowSyncS2CPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TimeSlowSyncS2CPacket::encode)
                .decoder(TimeSlowSyncS2CPacket::new)
                .consumerMainThread(TimeSlowSyncS2CPacket::handle)
                .add();

        INSTANCE.messageBuilder(TimeSlowUpdateS2CPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TimeSlowUpdateS2CPacket::encode)
                .decoder(TimeSlowUpdateS2CPacket::new)
                .consumerMainThread(TimeSlowUpdateS2CPacket::handle)
                .add();

        INSTANCE.messageBuilder(GravityTableSyncS2CPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(GravityTableSyncS2CPacket::encode)
                .decoder(GravityTableSyncS2CPacket::new)
                .consumerMainThread(GravityTableSyncS2CPacket::handle)
                .add();
    }

    /** 向所有玩家广播更新包 */
    public static <MSG> void sendToAllPlayers(MSG msg) {
        INSTANCE.send(PacketDistributor.ALL.noArg(), msg);
    }

    /** 向单个玩家发送包 */
    public static <MSG> void sendToPlayer(MSG msg, net.minecraft.server.level.ServerPlayer player) {
        INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), msg);
    }
}
