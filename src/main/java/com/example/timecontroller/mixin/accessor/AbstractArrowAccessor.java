package com.example.timecontroller.mixin.accessor;

import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 读取 {@link AbstractArrow} 的 inGround 字段 (protected):
 * 已落地的箭在时缓中直接冻结,且 tick 内落地时跳过重力补偿,
 * 避免补偿公式把落地的箭向上推 ("漂浮再落地"问题)。
 */
@Mixin(AbstractArrow.class)
public interface AbstractArrowAccessor {

    @Accessor("inGround")
    boolean isInGround();
}
