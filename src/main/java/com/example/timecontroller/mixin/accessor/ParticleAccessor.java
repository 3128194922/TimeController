package com.example.timecontroller.mixin.accessor;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 读写 {@link Particle} 的速度分量与坐标 (protected)。
 */
@Mixin(Particle.class)
public interface ParticleAccessor {

    @Accessor("xd")
    double getXd();

    @Accessor("xd")
    void setXd(double value);

    @Accessor("yd")
    double getYd();

    @Accessor("yd")
    void setYd(double value);

    @Accessor("zd")
    double getZd();

    @Accessor("zd")
    void setZd(double value);

    @Accessor("x")
    double getX();

    @Accessor("y")
    double getY();

    @Accessor("z")
    double getZ();
}
