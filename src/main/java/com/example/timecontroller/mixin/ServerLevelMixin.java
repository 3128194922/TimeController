package com.example.timecontroller.mixin;

import com.example.timecontroller.TimeControllerMod;
import com.example.timecontroller.data.TimeSlowData;
import com.example.timecontroller.data.TimeSlowSavedData;
import com.example.timecontroller.util.EntitySlowHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * 服务端实体/世界节奏减速 Mixin
 * <p>
 * 在保留 Task 1 的维度隔离和统一时间基准前提下,拦截 {@link Level#guardEntityTick}
 * 对受时缓影响的实体执行慢动作模拟 ({@link EntitySlowHelper})。实体语义固定为:
 * <ul>
 *   <li>完全冻结: 仅 rate=0 或冻结黑名单时跳过 tick</li>
 *   <li>普通实体: 继续完整执行原版 tick,仅按 rate 缩放本 tick 最终位移</li>
 *   <li>抛射体 (含所有 mod 弹体): 速度缩放 + 重力补偿,平滑慢速飞行且命中判定与视觉一致</li>
 *   <li>玩家: 中间速率由 Task 2 的包过滤/广播隔离负责,这里不重复实现</li>
 * </ul>
 * 客户端 {@link ClientLevelMixin} 执行完全相同的变换,保证双端轨迹一致,不闪回。
 * <p>
 * 另外拦截计划 tick (红石中继器/比较器/侦测器/发射器) 与流体 tick (流水/岩浆):
 * 未到执行时机的重新入队延后 (rate=0 冻结,0&lt;rate&lt;1 按累加器平均延后),
 * 时缓结束队列恢复,红石电路按原逻辑继续;天气周期仅受 GLOBAL 时缓影响。
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin extends Level {

    /** 计划/流体 tick 累加器: 方块位置 → 累加值 (跳/执行的均匀分布) */
    @Unique
    private final Map<BlockPos, Double> timeController$scheduledAccumulators = new HashMap<>();

    /** 天气周期累加器 (GLOBAL 时缓,每维度一个实例) */
    @Unique
    private double timeController$weatherAccumulator;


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
            long currentTick = TimeControllerMod.getUnifiedGameTime(server);
            Optional<TimeSlowData> slow = data.getEffectiveSlow(p_46655_, self, currentTick);
            if (slow.isPresent()) {
                double rate = slow.get().effectiveTickRate();
                EntitySlowHelper.slowTick(p_46655_, rate,
                        () -> super.guardEntityTick(p_46654_, p_46655_));
                return;
            }
        }
        super.guardEntityTick(p_46654_, p_46655_);
    }

    // ── 计划 tick: 红石/流水 ──

    /**
     * 计划 tick 到期执行入口。受时缓影响时:
     * rate=0 → 取消执行并重新入队 (冻结,时缓结束恢复);
     * 0<rate<1 → 累加器未满时取消并重新入队 (delay=1),平均速率 = rate。
     */
    @Inject(method = "tickBlock", at = @At("HEAD"), cancellable = true)
    private void timeController$slowTickBlock(BlockPos pos, Block block, CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        MinecraftServer server = self.getServer();
        if (server == null) return;
        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        double rate = data.getRateAt(self, pos, TimeControllerMod.getUnifiedGameTime(server));
        if (rate >= 1.0) {
            timeController$scheduledAccumulators.remove(pos);
            return;
        }
        if (rate <= 0.0) {
            ci.cancel();
            self.scheduleTick(pos, block, 1);
            return;
        }
        double acc = timeController$scheduledAccumulators.getOrDefault(pos, 0.0) + rate;
        if (acc < 1.0) {
            timeController$scheduledAccumulators.put(pos, acc);
            ci.cancel();
            self.scheduleTick(pos, block, 1);
        } else {
            timeController$scheduledAccumulators.put(pos, acc - 1.0);
        }
    }

    /** 流体 tick 同上 (流水/岩浆流动减速/冻结) */
    @Inject(method = "tickFluid", at = @At("HEAD"), cancellable = true)
    private void timeController$slowTickFluid(BlockPos pos, Fluid fluid, CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        MinecraftServer server = self.getServer();
        if (server == null) return;
        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        double rate = data.getRateAt(self, pos, TimeControllerMod.getUnifiedGameTime(server));
        if (rate >= 1.0) {
            timeController$scheduledAccumulators.remove(pos);
            return;
        }
        if (rate <= 0.0) {
            ci.cancel();
            self.scheduleTick(pos, fluid, 1);
            return;
        }
        double acc = timeController$scheduledAccumulators.getOrDefault(pos, 0.0) + rate;
        if (acc < 1.0) {
            timeController$scheduledAccumulators.put(pos, acc);
            ci.cancel();
            self.scheduleTick(pos, fluid, 1);
        } else {
            timeController$scheduledAccumulators.put(pos, acc - 1.0);
        }
    }

    // ── 天气 ──

    /**
     * 天气周期减速。天气是维度级全局资源,只有 GLOBAL 模式时缓影响:
     * rate=0 冻结雨雪计时;0<rate<1 按累加器稀释 advanceWeatherCycle 的执行频率。
     */
    @Inject(method = "advanceWeatherCycle", at = @At("HEAD"), cancellable = true)
    private void timeController$slowWeatherCycle(CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        MinecraftServer server = self.getServer();
        if (server == null) return;
        double rate = TimeSlowSavedData.get(server)
                .getGlobalRate(self.dimension().location(), TimeControllerMod.getUnifiedGameTime(server));
        if (rate >= 1.0) {
            return;
        }
        if (rate <= 0.0) {
            ci.cancel();
            return;
        }
        timeController$weatherAccumulator += rate;
        if (timeController$weatherAccumulator < 1.0) {
            ci.cancel();
        } else {
            timeController$weatherAccumulator -= 1.0;
        }
    }
}
