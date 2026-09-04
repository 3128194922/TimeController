package com.example.timecontroller;

import com.example.timecontroller.command.TimeControllerCommand;
import com.example.timecontroller.config.SlowMotionConfig;
import com.example.timecontroller.data.ProjectileGravityManager;
import com.example.timecontroller.data.ProjectileGravityReloadListener;
import com.example.timecontroller.data.TimeSlowData;
import com.example.timecontroller.data.TimeSlowSavedData;
import com.example.timecontroller.damage.TimeStopDamageHandler;
import com.example.timecontroller.network.GravityTableSyncS2CPacket;
import com.example.timecontroller.network.ModMessages;
import com.example.timecontroller.network.TimeSlowSyncS2CPacket;
import com.example.timecontroller.network.TimeSlowUpdateS2CPacket;
import com.example.timecontroller.mixin.accessor.SynchedEntityDataAccessor;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Mod(TimeControllerMod.MODID)
public class TimeControllerMod {

    public static final String MODID = "timecontroller";
    public static final Logger LOGGER = LogUtils.getLogger();

    public TimeControllerMod() {
        // 在 mod loading 阶段强制创建 SimpleChannel (注册窗口此时开启)
        ModMessages.init();
        // SERVER config: 由 Forge 自动同步到客户端,保证慢动画参数双端一致
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, SlowMotionConfig.SPEC);
        // Forge event bus (游戏事件: tick, player login, commands)
        MinecraftForge.EVENT_BUS.register(this);
    }

    public static long getUnifiedGameTime(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    // ── Mod bus 事件 (必须用 @Mod.EventBusSubscriber(bus = MOD)) ──
    // FMLCommonSetupEvent 属于 mod event bus,无法通过 MinecraftForge.EVENT_BUS 监听

    @Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class ModBusEvents {
        @SubscribeEvent
        public static void onCommonSetup(FMLCommonSetupEvent event) {
            event.enqueueWork(ModMessages::register);
            LOGGER.info("TimeController network registration queued");
        }

        // 服务端加载/重载,以及客户端收到同步的 SERVER config 时都会触发
        @SubscribeEvent
        public static void onConfigLoading(ModConfigEvent.Loading event) {
            SlowMotionConfig.parse(event.getConfig());
        }

        @SubscribeEvent
        public static void onConfigReloading(ModConfigEvent.Reloading event) {
            SlowMotionConfig.parse(event.getConfig());
        }
    }

    // ── Forge bus 事件 ──

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        TimeControllerCommand.register(event.getDispatcher());
    }

    // 数据包加载/重载 (/reload) 时重建重力表并同步在线玩家
    @SubscribeEvent
    public void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new ProjectileGravityReloadListener());
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        TimeSlowSavedData data = TimeSlowSavedData.get(server);

        // 清理过期配置
        long currentTick = getUnifiedGameTime(server);
        List<TimeSlowData> expiredSlows = data.getAllSlows().stream()
                .filter(slow -> slow.isExpired(currentTick))
                .toList();
        data.cleanupExpired(currentTick);
        for (TimeSlowData expiredSlow : expiredSlows) {
            onTimeSlowRemoved(server, expiredSlow.casterUUID(), expiredSlow.dimensionId());
        }
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.getServer();
        if (server == null) return;

        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        List<TimeSlowData> slows = new ArrayList<>(data.getAllSlows());
        ModMessages.sendToPlayer(new TimeSlowSyncS2CPacket(slows), player);
        // 同步数据包重力表,保证客户端慢动作补偿与服务端一致
        ModMessages.sendToPlayer(
                new GravityTableSyncS2CPacket(ProjectileGravityManager.getServerTable()), player);
        TimeStopDamageHandler.flushForTarget(server, player);
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.getServer();
        if (server == null) return;

        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        if (data.isCaster(player.getUUID())) {
            ResourceLocation dimensionId = data.getSlow(player.getUUID())
                    .map(TimeSlowData::dimensionId)
                    .orElse(player.serverLevel().dimension().location());
            data.removeSlow(player.getUUID());
            onTimeSlowRemoved(server, player.getUUID(), dimensionId);
        }
    }

    // ── 时缓状态变更通知 ──

    /**
     * 时缓被添加时调用:
     * 1. 向所有玩家广播更新包
     * 2. 给新进入者发送所有其他时缓玩家的当前状态 (直接传送包,不补发历史)
     */
    public static void onTimeSlowAdded(MinecraftServer server, TimeSlowData slowData) {
        ModMessages.sendToAllPlayers(new TimeSlowUpdateS2CPacket(slowData, false));

        ServerPlayer newCaster = server.getPlayerList().getPlayer(slowData.casterUUID());
        if (newCaster != null) {
            TimeSlowSavedData data = TimeSlowSavedData.get(server);
            long currentTick = getUnifiedGameTime(server);
            for (TimeSlowData otherSlow : data.getAllSlows()) {
                if (otherSlow.casterUUID().equals(slowData.casterUUID())
                        || otherSlow.isExpired(currentTick)
                        || !otherSlow.dimensionId().equals(newCaster.serverLevel().dimension().location())) {
                    continue;
                }
                ServerPlayer other = server.getPlayerList().getPlayer(otherSlow.casterUUID());
                if (other != null && other.serverLevel().dimension().location().equals(newCaster.serverLevel().dimension().location())) {
                    sendCompletePlayerState(newCaster, other);
                }
            }
        }
    }

    /**
     * 时缓被移除时调用:
     * 1. 向所有玩家广播移除包
     * 2. 给所有非时缓玩家发送退出的时缓玩家的最终位置 (类似 Blink 瞬移)
     */
    public static void onTimeSlowRemoved(MinecraftServer server, UUID casterUUID) {
        ServerPlayer exitingCaster = server.getPlayerList().getPlayer(casterUUID);
        ResourceLocation dimensionId = exitingCaster == null
                ? null
                : exitingCaster.serverLevel().dimension().location();
        onTimeSlowRemoved(server, casterUUID, dimensionId);
    }

    public static void onTimeSlowRemoved(MinecraftServer server, UUID casterUUID, ResourceLocation dimensionId) {
        TimeStopDamageHandler.flushForAttacker(server, casterUUID);
        ModMessages.sendToAllPlayers(new TimeSlowUpdateS2CPacket(casterUUID, true));

        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        ServerPlayer exitingCaster = server.getPlayerList().getPlayer(casterUUID);
        if (exitingCaster != null) {
            ResourceLocation visibilityDimension = dimensionId != null
                    ? dimensionId
                    : exitingCaster.serverLevel().dimension().location();
            if (!exitingCaster.serverLevel().dimension().location().equals(visibilityDimension)) {
                return;
            }
            long currentTick = getUnifiedGameTime(server);
            for (ServerPlayer receiver : server.getPlayerList().getPlayers()) {
                if (receiver != exitingCaster
                        && receiver.serverLevel().dimension().location().equals(visibilityDimension)
                        && !data.isActiveCaster(receiver.getUUID(), visibilityDimension, currentTick)) {
                    sendCompletePlayerState(receiver, exitingCaster);
                }
            }
        }
    }

    private static void sendCompletePlayerState(ServerPlayer receiver, ServerPlayer entity) {
        receiver.connection.send(new ClientboundTeleportEntityPacket(entity));
        receiver.connection.send(new ClientboundSetEntityDataPacket(
                entity.getId(), getCompleteEntityData(entity)));

        List<Pair<EquipmentSlot, ItemStack>> equipment = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            equipment.add(Pair.of(slot, entity.getItemBySlot(slot)));
        }
        receiver.connection.send(new ClientboundSetEquipmentPacket(entity.getId(), equipment));
        receiver.connection.send(new ClientboundUpdateAttributesPacket(
                entity.getId(), entity.getAttributes().getSyncableAttributes()));

        // 先清除接收者可能缓存的旧效果，再按服务端当前效果重放，覆盖“已移除效果”场景。
        for (MobEffect effect : BuiltInRegistries.MOB_EFFECT) {
            receiver.connection.send(new ClientboundRemoveMobEffectPacket(entity.getId(), effect));
        }
        for (MobEffectInstance effect : entity.getActiveEffects()) {
            receiver.connection.send(new ClientboundUpdateMobEffectPacket(entity.getId(), effect));
        }

        if (entity.getVehicle() != null) {
            receiver.connection.send(new ClientboundSetPassengersPacket(entity.getVehicle()));
        }
        receiver.connection.send(new ClientboundSetPassengersPacket(entity));
    }

    private static List<SynchedEntityData.DataValue<?>> getCompleteEntityData(ServerPlayer entity) {
        SynchedEntityDataAccessor accessor = (SynchedEntityDataAccessor) (Object) entity.getEntityData();
        List<SynchedEntityData.DataValue<?>> values = new ArrayList<>();
        for (SynchedEntityData.DataItem<?> item : accessor.timecontroller$getItemsById().values()) {
            values.add(item.value());
        }
        return values;
    }
}
