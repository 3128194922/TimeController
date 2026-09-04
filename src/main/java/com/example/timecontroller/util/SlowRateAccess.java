package com.example.timecontroller.util;

import com.example.timecontroller.TimeControllerMod;
import com.example.timecontroller.client.ClientSlowRate;
import com.example.timecontroller.data.TimeSlowSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * 位置级时缓速率统一入口 (服务端/客户端分发)
 * <p>
 * 服务端走 {@link TimeSlowSavedData#getRateAt};
 * 客户端走 {@link ClientSlowRate} (类隔离: 仅客户端分支加载 client 类,
 * 物理服务端不会触碰)。
 * <p>
 * 用于方块/计划 tick/BE tick/粒子/音效等位置驱动系统。
 */
public final class SlowRateAccess {

    private SlowRateAccess() {
    }

    public static double rateAt(Level level, BlockPos pos) {
        if (level.isClientSide) {
            return ClientSlowRate.rateAt(pos);
        }
        if (level instanceof ServerLevel serverLevel) {
            return TimeSlowSavedData.get(serverLevel.getServer())
                    .getRateAt(serverLevel, pos, TimeControllerMod.getUnifiedGameTime(serverLevel.getServer()));
        }
        return 1.0;
    }
}
