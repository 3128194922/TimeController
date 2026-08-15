package com.example.timecontroller.util;

import com.example.timecontroller.config.SlowMotionConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.phys.Vec3;

/**
 * 实体慢动作 tick 辅助 (客户端/服务端共用,保证两侧轨迹一致,消除闪回)
 * <p>
 * 按实体类型分两条路径,双端执行完全相同的变换:
 * <ul>
 *   <li><b>抛射体 ({@link Projectile} 子类,含所有 mod 弹体)</b>:
 *       tick 前把 deltaMovement 缩放为 rate (位移与命中判定同步变慢),
 *       tick 后反缩放并补偿被 1/rate 放大的重力。<br>
 *       原版弹体物理普遍是 "速度 *= drag; y -= gravity" 的形式,
 *       drag 是乘性的,除回 rate 后自动恢复;只有加性重力需要补偿:
 *       <pre>
 *         tick 前: v' = v * rate                 → 位移每 tick 只前进 rate 倍
 *         tick 内: w  = v'*drag - g              (原版物理,作用在缩放后的速度上)
 *         tick 后: v  = w/rate + g*(1/rate - rate) → 恢复全速速度,重力按 rate 缩放
 *                  pos.y += g*(1 - rate)           → 修正 tick 内重力造成的过量下坠
 *       </pre>
 *       每 tick 重新设置速度的追踪类弹体 (如潜影贝子弹) 不受速度缩放影响,
 *       但双端行为一致,不会闪回;可用配置 frozenEntities 将其完全冻结。</li>
 *   <li><b>其他实体 (生物/掉落物/TNT 等)</b>: tick 后把本 tick 的位移按 rate 缩放。
 *       对 AI 步行、重力坠落、外力推动等一切位移来源生效;
 *       动画/AI 决策/计时器仍以全速运行 (位移与动画节奏脱节是此方案的已知取舍)。</li>
 * </ul>
 * rate=0 (完全时停) 或命中冻结黑名单时,直接跳过 tick,双端同时冻结。
 */
public final class EntitySlowHelper {

    /** 位移小于此值不做缩放,避免浮点噪声 */
    private static final double MIN_DISPLACEMENT_SQR = 1.0E-9;

    private EntitySlowHelper() {
    }

    /**
     * 以 rate 倍速执行一次实体的 tick。
     *
     * @param entity 受时缓影响的实体
     * @param rate   有效 tick 速率 (0, 1); &lt;=0 冻结, &gt;=1 正常
     * @param tick   真正执行原版 tick 的回调
     */
    public static void slowTick(Entity entity, double rate, Runnable tick) {
        if (rate >= 1.0) {
            tick.run();
            return;
        }
        if (rate <= 0.0 || SlowMotionConfig.isFrozen(entity)) {
            // 完全时停 / 黑名单实体: 冻结 (双端同时冻结,位置一致)
            return;
        }

        boolean projectile = entity instanceof Projectile;
        Vec3 posBefore = entity.position();
        double gravity = projectile ? resolveGravity(entity) : 0.0;
        boolean compensateGravity = gravity > 0.0 && !entity.isInWater() && !entity.isNoGravity();

        if (projectile) {
            entity.setDeltaMovement(entity.getDeltaMovement().scale(rate));
        }

        tick.run();

        if (projectile) {
            // 反缩放速度; drag 乘性自动恢复,只有加性重力被放大 1/rate,需补回
            Vec3 corrected = entity.getDeltaMovement().scale(1.0 / rate);
            if (compensateGravity) {
                corrected = new Vec3(corrected.x, corrected.y + gravity * (1.0 / rate - rate), corrected.z);
            }
            entity.setDeltaMovement(corrected);
            // tick 内位移使用了全量重力, 抬回多坠的部分 g*(1-rate)
            if (compensateGravity) {
                entity.setPos(entity.getX(), entity.getY() + gravity * (1.0 - rate), entity.getZ());
            }
        } else {
            // 通用位移缩放: 本 tick 位移 (来自 AI/物理/外力) 按 rate 减速
            Vec3 displacement = entity.position().subtract(posBefore);
            if (displacement.lengthSqr() > MIN_DISPLACEMENT_SQR) {
                Vec3 scaled = posBefore.add(displacement.scale(rate));
                entity.setPos(scaled.x, scaled.y, scaled.z);
            }
        }
    }

    /**
     * 解析抛射体重力: 配置覆盖 &gt; 原版 instanceof 重力表 &gt; 0 (未知不补偿)。
     */
    private static double resolveGravity(Entity entity) {
        Double override = SlowMotionConfig.getGravityOverride(entity);
        if (override != null) {
            return override;
        }
        if (entity instanceof AbstractArrow) return 0.05;      // 箭/三叉戟/弩箭
        if (entity instanceof ThrownPotion) return 0.05;       // 喷溅药水
        if (entity instanceof ThrowableProjectile) return 0.03; // 雪球/鸡蛋/末影珍珠等
        if (entity instanceof LlamaSpit) return 0.06;
        // 火焰弹/潜影贝子弹/烟花等无重力或自定义移动,不补偿
        return 0.0;
    }
}
