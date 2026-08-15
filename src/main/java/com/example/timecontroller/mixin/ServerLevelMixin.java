package com.example.timecontroller.mixin;

import com.example.timecontroller.data.TimeSlowData;
import com.example.timecontroller.data.TimeSlowSavedData;
import com.example.timecontroller.util.EntitySlowHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * 服务端实体慢动作 tick Mixin
 * <p>
 * 拦截 {@link Level#guardEntityTick},对受时缓影响的实体执行慢动作模拟
 * ({@link EntitySlowHelper}),替代旧的跳 tick 方案:
 * <ul>
 *   <li>抛射体 (含所有 mod 弹体): 速度缩放 + 重力补偿,平滑慢速飞行且命中判定与视觉一致</li>
 *   <li>其他实体: 本 tick 位移按速率缩放</li>
 * </ul>
 * 完全时停 (rate=0) 或冻结黑名单实体跳过 tick。
 * 客户端 {@link ClientLevelMixin} 执行完全相同的变换,保证双端轨迹一致,不闪回。
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin extends Level {

    // 构造器 stub (Mixin 要求继承父类构造器)
    protected ServerLevelMixin(
            net.minecraft.world.level.storage.WritableLevelData p_270739_,
            net.minecraft.resources.ResourceKey<Level> p_270683_,
            net.minecraft.core.RegistryAccess p_270200_,
            net.minecraft.core.Holder<net.minecraft.world.level.dimension.DimensionType> p_270240_,
            java.util.function.Supplier<net.minecraft.util.profiling.ProfilerFiller> p_270692_,
            boolean p_270904_, boolean p_270470_, long p_270248_, int p_270466_) {
        super(p_270739_, p_270683_, p_270200_, p_270240_, p_270692_, p_270904_, p_270470_, p_270248_, p_270466_);
    }

    @Override
    public <T extends Entity> void guardEntityTick(Consumer<T> p_46654_, T p_46655_) {
        ServerLevel self = (ServerLevel) (Object) this;
        MinecraftServer server = self.getServer();
        if (server != null) {
            TimeSlowSavedData data = TimeSlowSavedData.get(server);
            Optional<TimeSlowData> slow = data.getEffectiveSlow(p_46655_, self, self.getGameTime());
            if (slow.isPresent()) {
                double rate = slow.get().effectiveTickRate();
                EntitySlowHelper.slowTick(p_46655_, rate,
                        () -> super.guardEntityTick(p_46654_, p_46655_));
                return;
            }
        }
        super.guardEntityTick(p_46654_, p_46655_);
    }
}
