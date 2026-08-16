package com.example.timecontroller.util;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;

/**
 * 方块实体 tick 包装器: 按所在位置的时缓速率减速/冻结 BE tick
 * <p>
 * 累加器保存在实例内 (无需全局 Map):
 * rate&gt;=1 直通 (无时缓时零成本), rate&lt;=0 冻结, 其余按累加器跳 tick。
 * Create 动能机械/漏斗/熔炉等经由此路径统一减速。
 */
public class SlowTickingBlockEntity implements TickingBlockEntity {

    private final Level level;
    private final TickingBlockEntity delegate;
    private double accumulator;

    public SlowTickingBlockEntity(Level level, TickingBlockEntity delegate) {
        this.level = level;
        this.delegate = delegate;
    }

    @Override
    public void tick() {
        double rate = SlowRateAccess.rateAt(level, getPos());
        if (rate >= 1.0) {
            delegate.tick();
            return;
        }
        if (rate <= 0.0) {
            // 冻结 (完全时停时 BE 停止工作,如 Create 机械停转)
            return;
        }
        accumulator += rate;
        if (accumulator >= 1.0) {
            accumulator -= 1.0;
            delegate.tick();
        }
    }

    @Override
    public boolean isRemoved() {
        return delegate.isRemoved();
    }

    @Override
    public BlockPos getPos() {
        return delegate.getPos();
    }

    @Override
    public String getType() {
        return delegate.getType();
    }
}
