package com.example.timecontroller.mixin;

import com.example.timecontroller.util.SlowTickingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 方块实体 tick 时缓 Mixin (双端共用)
 * <p>
 * 包装加入 tick 列表的 {@link TickingBlockEntity} 为 {@link SlowTickingBlockEntity},
 * 按方块位置的时缓速率减速/冻结 BE tick:
 * 服务端影响功能 (Create 机械/漏斗/熔炉等),客户端影响 BE 驱动的动画。
 * <p>
 * 无时缓时 (rate=1) 包装器直通,开销可忽略;remove 依赖 isRemoved 委托,不受包装影响。
 */
@Mixin(Level.class)
public abstract class LevelMixin {

    @ModifyVariable(method = "addBlockEntityTicker", at = @At("HEAD"), argsOnly = true)
    private TickingBlockEntity wrapBlockEntityTicker(TickingBlockEntity ticker) {
        if (ticker instanceof SlowTickingBlockEntity) {
            return ticker;
        }
        Level self = (Level) (Object) this;
        return new SlowTickingBlockEntity(self, ticker);
    }
}
