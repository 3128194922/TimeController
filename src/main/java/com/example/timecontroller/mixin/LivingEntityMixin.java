package com.example.timecontroller.mixin;

import com.example.timecontroller.data.TimeSlowSavedData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 时缓玩家攻击时取消无敌帧 Mixin
 * <p>
 * 时缓玩家(施法者)攻击实体时,将 invulnerableTime 归零,
 * 允许连续攻击同一目标而不受无敌帧限制。
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @Inject(method = "hurt", at = @At("HEAD"))
    private void onHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        net.minecraft.world.entity.Entity attacker = source.getEntity();
        if (attacker == null) return;

        LivingEntity self = (LivingEntity) (Object) this;
        if (!(self.level() instanceof ServerLevel serverLevel)) return;

        net.minecraft.server.MinecraftServer server = serverLevel.getServer();
        if (server == null) return;

        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        if (data.isCaster(attacker.getUUID())) {
            // 时缓玩家攻击: 取消无敌帧,允许连击
            self.invulnerableTime = 0;
        }
    }
}
