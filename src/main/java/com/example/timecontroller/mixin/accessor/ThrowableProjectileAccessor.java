package com.example.timecontroller.mixin.accessor;

import net.minecraft.world.entity.projectile.ThrowableProjectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 调用 {@link ThrowableProjectile#getGravity()} (protected)。
 * <p>
 * 虚分派会命中 mod 子类的覆写 (如 AlexsCaves GumballEntity 的 0.08),
 * 因此 ThrowableProjectile 系弹体的重力无需逐个适配。
 */
@Mixin(ThrowableProjectile.class)
public interface ThrowableProjectileAccessor {

    @Invoker("getGravity")
    float callGetGravity();
}
