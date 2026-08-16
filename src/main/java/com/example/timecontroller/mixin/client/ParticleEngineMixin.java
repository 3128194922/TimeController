package com.example.timecontroller.mixin.client;

import com.example.timecontroller.client.ClientSlowRate;
import com.example.timecontroller.mixin.accessor.ParticleAccessor;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 客户端粒子时缓 Mixin
 * <p>
 * tick 前把粒子速度 ×rate (位移按速率前进),tick 后恢复
 * (重力/加速度被短暂放大的偏差对短寿命粒子可忽略);
 * rate=0 (完全时停) 跳过 tick,粒子冻结在空中。
 * 按粒子所在位置的时缓速率判定 (时缓球外粒子不受影响)。
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {

    @Inject(method = "tickParticle", at = @At("HEAD"), cancellable = true)
    private void timeController$beforeParticleTick(Particle particle, CallbackInfo ci) {
        ParticleAccessor accessor = (ParticleAccessor) particle;
        double rate = ClientSlowRate.rateAt(BlockPos.containing(
                accessor.getX(), accessor.getY(), accessor.getZ()));
        if (rate >= 1.0) {
            return;
        }
        if (rate <= 0.0) {
            // 完全时停: 粒子冻结
            ci.cancel();
            return;
        }
        accessor.setXd(accessor.getXd() * rate);
        accessor.setYd(accessor.getYd() * rate);
        accessor.setZd(accessor.getZd() * rate);
        // 恢复由 RETURN 注入完成
    }

    @Inject(method = "tickParticle", at = @At("RETURN"))
    private void timeController$afterParticleTick(Particle particle, CallbackInfo ci) {
        ParticleAccessor accessor = (ParticleAccessor) particle;
        double rate = ClientSlowRate.rateAt(BlockPos.containing(
                accessor.getX(), accessor.getY(), accessor.getZ()));
        if (rate <= 0.0 || rate >= 1.0) {
            return;
        }
        accessor.setXd(accessor.getXd() / rate);
        accessor.setYd(accessor.getYd() / rate);
        accessor.setZd(accessor.getZd() / rate);
    }
}
