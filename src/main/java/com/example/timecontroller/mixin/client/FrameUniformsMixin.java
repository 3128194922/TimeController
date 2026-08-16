package com.example.timecontroller.mixin.client;

import com.example.timecontroller.client.ClientTimeSlowManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * flywheel 渲染时间 uniform 时缓 Mixin (Create 齿轮动画的真正时钟)
 * <p>
 * Create 齿轮/传送带的旋转在 GPU 侧计算:
 * {@code degrees = offset + flw_renderSeconds * speed},
 * 而 {@code flw_renderSeconds} 由 flywheel 的 {@code FrameUniforms.writeTime}
 * 每帧写入 = (LevelRenderer.ticks + partialTick) / 20 —— 完全独立于 BE tick。
 * <p>
 * 在 writeTime 的第二个 float 局部变量 (renderTicks = ticks + partialTick)
 * 存储点做替换: 维护慢速时钟,每帧累加 (本帧增量 × rate):
 * <ul>
 *   <li>暂停菜单: ticks 与 pt 均静止,增量 = 0,慢时钟自然静止</li>
 *   <li>rate=0: 时钟冻结,齿轮完全停转</li>
 *   <li>rate 恢复 1: 直接透传原值,无累积误差</li>
 *   <li>帧间单调递增,无 tick 边界回跳</li>
 * </ul>
 * 速率取视角玩家所在位置 (与 catnip AnimationTickHolder 的接管一致)。
 */
@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.engine.uniform.FrameUniforms", remap = false)
public abstract class FrameUniformsMixin {

    /** 上一次写入的原始 renderTicks (-1 = 未初始化) */
    @Unique
    private static float timeController$lastRaw = -1.0F;

    /** 慢速 renderTicks 时钟 */
    @Unique
    private static float timeController$slowClock;

    /**
     * 拦截 writeTime 中的 renderTicks 局部变量 (LVT slot 5 = ticks + partialTick):
     * slot 4=partialTick, 5=renderTicks, 6=renderSeconds, 7=millis。
     * flywheel 的发布 jar 无局部变量表,ordinal 匹配不可用,必须用 index 直指槽位。
     */
    @ModifyVariable(method = "writeTime", at = @At(value = "STORE"), index = 5)
    private static float timeController$slowRenderTicks(float raw) {
        if (timeController$lastRaw < 0.0F || raw < timeController$lastRaw || raw - timeController$lastRaw > 100.0F) {
            // 首帧/时间回退(切换世界/重生): 对齐原值重新起步
            timeController$lastRaw = raw;
            timeController$slowClock = raw;
            return raw;
        }
        double rate = ClientTimeSlowManager.getLocalPlayerRate();
        if (rate >= 1.0) {
            // 无时缓: 透传并跟随原值 (不留累积误差)
            timeController$lastRaw = raw;
            timeController$slowClock = raw;
            return raw;
        }
        float delta = raw - timeController$lastRaw;
        timeController$lastRaw = raw;
        timeController$slowClock += delta * (float) rate;
        return timeController$slowClock;
    }
}
