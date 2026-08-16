package com.example.timecontroller.client;

import net.minecraft.core.BlockPos;

/**
 * 客户端位置级时缓速率 (仅客户端加载)
 * <p>
 * 包一层避免物理服务端加载 {@link ClientTimeSlowManager} 的 client 类依赖。
 */
public final class ClientSlowRate {

    private ClientSlowRate() {
    }

    public static double rateAt(BlockPos pos) {
        return ClientTimeSlowManager.getRateAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }
}
