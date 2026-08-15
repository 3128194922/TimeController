package com.example.timecontroller.mixin;

import com.example.timecontroller.client.ClientTimeSlowManager;
import com.example.timecontroller.util.EntitySlowHelper;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelData;
import org.spongepowered.asm.mixin.Mixin;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 客户端时缓同步 Mixin (修复抛射体等实体闪回)
 * <p>
 * 原版客户端会本地全速模拟实体 (抛射体/掉落物等) 的运动,
 * 而服务端时缓后实体位置更新变慢,服务端位置包不断覆盖客户端预测 → 来回"闪回"。
 * <p>
 * 此处对受时缓影响的实体执行与服务端 {@link ServerLevelMixin} 完全相同的
 * 慢动作变换 ({@link EntitySlowHelper}),两侧轨迹一致,闪回消失。
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin extends Level {

    // 构造器 stub (Mixin 要求继承父类构造器)
    protected ClientLevelMixin(
            ClientPacketListener packetListener,
            LevelData levelData,
            ResourceKey<Level> dimension,
            Holder<DimensionType> dimensionType,
            int chunkRadius,
            Supplier<ProfilerFiller> profiler,
            LevelRenderer levelRenderer,
            boolean isDebug,
            long seed) {
        super((net.minecraft.world.level.storage.WritableLevelData) levelData, dimension,
                RegistryAccess.EMPTY, dimensionType, profiler, true, isDebug, seed, 0);
    }

    @Override
    public <T extends Entity> void guardEntityTick(Consumer<T> tickConsumer, T entity) {
        ClientLevel self = (ClientLevel) (Object) this;
        if (!ClientTimeSlowManager.isEmpty()) {
            double rate = ClientTimeSlowManager.getTickRate(entity, self);
            if (rate < 1.0) {
                EntitySlowHelper.slowTick(entity, rate,
                        () -> super.guardEntityTick(tickConsumer, entity));
                return;
            }
        }
        super.guardEntityTick(tickConsumer, entity);
    }
}
