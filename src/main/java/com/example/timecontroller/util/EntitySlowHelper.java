package com.example.timecontroller.util;

import com.example.timecontroller.config.SlowMotionConfig;
import com.example.timecontroller.data.ProjectileGravityManager;
import com.example.timecontroller.mixin.accessor.AbstractArrowAccessor;
import com.example.timecontroller.mixin.accessor.ThrowableProjectileAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.phys.Vec3;

/**
 * 实体慢动作 tick 辅助 (客户端/服务端共用,保证两侧轨迹一致,消除闪回)
 * <p>
 * 中间速率与实体类型通过 {@link SlowTickSemantics} 固化为统一语义:
 * <ul>
 *   <li><b>{@link SlowTickSemantics.Mode#PROJECTILE_COMPENSATED 抛射体}</b>:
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
 *   <li><b>{@link SlowTickSemantics.Mode#MOVEMENT_ONLY 普通实体}</b>:
 *       继续完整执行一次原版 tick,再把本 tick 的最终位移按 rate 缩放。
 *       对 AI 步行、重力坠落、外力推动等一切位移来源生效;
 *       动画/AI 决策/计时器仍以全速运行 (位移与动画节奏脱节是此方案的已知取舍)。</li>
 *   <li><b>{@link SlowTickSemantics.Mode#PLAYER_PACKET_ISOLATED 玩家}</b>:
 *       中间速率不在此处做物理降速,由玩家包隔离路径维持“他人看见静止、时缓玩家彼此可见”的边界。</li>
 * </ul>
 * 只有 {@link SlowTickSemantics.Mode#FULL_FREEZE 完整冻结} 才会跳过实体 tick:
 * 新实体 (tickCount=0) 允许 tick 一次完成出生初始化 (参考 MegaTimeStop 的做法,
 * 避免出生插值未完成导致的抖动);已落地的箭在任意受时缓影响时都会保持冻结;
 * 其余实体冻结但保留动量 (解冻后继续原轨迹),仅清除受击中生物的击退速度。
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
        boolean projectile = entity instanceof Projectile;
        SlowTickSemantics.Mode mode = SlowTickSemantics.classify(entity instanceof Player, projectile, rate);
        if (mode == SlowTickSemantics.Mode.NORMAL) {
            tick.run();
            return;
        }
        if (mode == SlowTickSemantics.Mode.PLAYER_PACKET_ISOLATED) {
            // 玩家的中间速率由 Task 2 的包隔离负责,实体 tick 侧保持原版执行
            tick.run();
            return;
        }
        if (mode == SlowTickSemantics.Mode.FULL_FREEZE || SlowMotionConfig.isFrozen(entity)) {
            // 完全时停 / 黑名单: 冻结 (双端同时冻结,位置一致)
            if (isLandedArrow(entity)) {
                return;
            }
            if (entity.tickCount == 0) {
                // 新实体允许 tick 一次完成出生初始化
                tick.run();
                return;
            }
            entity.setOldPosAndRot();
            // 保留动量: 冻结中的箭/掉落物等解冻后要继续原轨迹 (否则会原地坠落)。
            // 只清除受击中生物的击退速度 (时缓施法者攻击不受无敌帧限制,
            // 冻结期间会累积多次击退,不清除会在解冻瞬间被弹飞)
            if (entity instanceof LivingEntity living && living.hurtTime > 0) {
                entity.setDeltaMovement(Vec3.ZERO);
            }
            return;
        }

        // 已落地的箭: 只要进入任意受时缓影响路径,都保持冻结,不做任何速度/位移变换
        if (isLandedArrow(entity)) {
            return;
        }

        Vec3 posBefore = entity.position();
        double gravity = projectile ? resolveGravity(entity) : 0.0;
        boolean compensateGravity = gravity > 0.0 && !entity.isInWater() && !entity.isNoGravity();

        if (mode == SlowTickSemantics.Mode.PROJECTILE_COMPENSATED) {
            entity.setDeltaMovement(entity.getDeltaMovement().scale(rate));
        }

        tick.run();

        if (isLandedArrow(entity)) {
            // 本 tick 内落地: 原版已把命中后的速度衰减为 0,
            // 跳过缩放/重力补偿并清空残留,否则补偿公式会给已落地的箭
            // 一个向上的速度,导致解冻后"漂浮再落地"
            entity.setDeltaMovement(Vec3.ZERO);
            return;
        }

        if (mode == SlowTickSemantics.Mode.PROJECTILE_COMPENSATED) {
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
        } else if (mode == SlowTickSemantics.Mode.MOVEMENT_ONLY) {
            // 普通实体语义: 完整执行原版 tick,仅对本 tick 最终位移做缩放
            Vec3 displacement = entity.position().subtract(posBefore);
            if (displacement.lengthSqr() > MIN_DISPLACEMENT_SQR) {
                Vec3 scaled = posBefore.add(displacement.scale(rate));
                entity.setPos(scaled.x, scaled.y, scaled.z);
            }
        }
    }

    private static boolean isLandedArrow(Entity entity) {
        return entity instanceof AbstractArrow arrow && ((AbstractArrowAccessor) arrow).isInGround();
    }

    /**
     * 解析抛射体重力,优先级:
     * SERVER config 覆盖 &gt; 数据包重力表 (projectile_gravity/) &gt; 原版基类兜底 &gt; 0 (不补偿)。
     */
    private static double resolveGravity(Entity entity) {
        Double override = SlowMotionConfig.getGravityOverride(entity);
        if (override != null) {
            return override;
        }
        Double fromDatapack = ProjectileGravityManager.lookup(entity);
        if (fromDatapack != null) {
            return fromDatapack;
        }
        // ThrowableProjectile#getGravity 为 protected,通过 invoker 虚调用,
        // mod 子类的覆写 (如 AlexsCaves gumball=0.08) 自动生效
        if (entity instanceof ThrowableProjectile throwable) {
            return ((ThrowableProjectileAccessor) throwable).callGetGravity();
        }
        if (entity instanceof AbstractArrow) return 0.05; // 箭/三叉戟/弩箭 (原版硬编码)
        if (entity instanceof LlamaSpit) return 0.06;
        // 火焰弹/潜影贝子弹/烟花/IRONS 法术弹等无重力或自定义移动,不补偿
        return 0.0;
    }
}
