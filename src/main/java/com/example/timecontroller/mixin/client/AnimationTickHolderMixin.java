package com.example.timecontroller.mixin.client;

import com.example.timecontroller.client.ClientTimeSlowManager;
import com.example.timecontroller.mixin.accessor.MinecraftAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create (catnip) 渲染动画时钟时缓 Mixin
 * <p>
 * Create 的齿轮/传送带等渲染动画由 {@code AnimationTickHolder} 驱动,
 * 不依赖方块实体 tick (BE tick 已由 {@code LevelMixin} 减速,
 * 但渲染角度 = 速度 × 渲染时间,时钟不慢动画就全速)。
 * <p>
 * 接管 {@code getRenderTime}: 返回 慢时钟 + partialTicks × rate。
 * 慢时钟每真实 tick 前进 rate (暂停菜单时不前进):
 * tick 边界 [slowClock + rate] 与下一 tick 起点 [slowClock + rate] 严格相等,
 * 时间连续单调,齿轮按速率平滑慢转;rate=0 完全冻结。
 * 时钟基准取视角玩家所在位置 (施法者在自己的时缓球内看到机械慢转)。
 * <p>
 * 目标类由 Create 内嵌,用字符串 targets 引用 (无编译期依赖);
 * 未安装 Create 时此 mixin 静默跳过。
 */
@Pseudo
@Mixin(targets = "net.createmod.catnip.animation.AnimationTickHolder", remap = false)
public abstract class AnimationTickHolderMixin {

    /** 慢速动画时钟 (浮点,每真实 tick += rate) */
    @Unique
    private static float timeController$slowClock;

    @Unique
    private static float timeController$lastRate = 1.0F;

    @Unique
    private static boolean timeController$initialized;

    @Inject(method = "tick()V", at = @At("HEAD"))
    private static void timeController$advanceSlowClock(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) {
            return; // 暂停菜单中原版动画静止,慢时钟同样静止
        }
        double rate = ClientTimeSlowManager.getLocalPlayerRate();
        timeController$lastRate = (float) rate;
        if (!timeController$initialized) {
            // 首次对齐绝对相位 (齿轮角度是循环量,只需速度正确)
            timeController$slowClock = mc.level == null ? 0 : mc.level.getGameTime() % 1728000;
            timeController$initialized = true;
        }
        timeController$slowClock = (timeController$slowClock + (float) rate) % 1728000.0F;
    }

    /** 原始 partialTicks (绕过本类对 getPartialTicks 的缩放) */
    @Unique
    private static float timeController$rawPartialTicks() {
        Minecraft mc = Minecraft.getInstance();
        return mc.isPaused() ? ((MinecraftAccessor) mc).getPausePartialTick() : mc.getPartialTick();
    }

    @Inject(method = "getRenderTime()F", at = @At("HEAD"), cancellable = true)
    private static void timeController$slowRenderTime(CallbackInfoReturnable<Float> cir) {
        if (!timeController$initialized || timeController$lastRate >= 1.0F) {
            return; // 无时缓时保持原逻辑
        }
        cir.setReturnValue(timeController$slowClock
                + timeController$rawPartialTicks() * timeController$lastRate);
    }

    @Inject(method = "getRenderTime(Lnet/minecraft/world/level/LevelAccessor;)F",
            at = @At("HEAD"), cancellable = true)
    private static void timeController$slowRenderTimeLevel(LevelAccessor level, CallbackInfoReturnable<Float> cir) {
        timeController$slowRenderTime(cir);
    }

    /** 供 getTicks(...)+getPartialTicks() 组合调用的调用方保持一致慢速 */
    @Inject(method = "getPartialTicks()F", at = @At("HEAD"), cancellable = true)
    private static void timeController$slowPartialTicks(CallbackInfoReturnable<Float> cir) {
        if (!timeController$initialized || timeController$lastRate >= 1.0F) {
            return;
        }
        cir.setReturnValue(timeController$rawPartialTicks() * timeController$lastRate);
    }

    @Inject(method = "getPartialTicks(Lnet/minecraft/world/level/LevelAccessor;)F",
            at = @At("HEAD"), cancellable = true)
    private static void timeController$slowPartialTicksLevel(LevelAccessor level, CallbackInfoReturnable<Float> cir) {
        timeController$slowPartialTicks(cir);
    }
}
