package com.example.timecontroller.util;

/**
 * 统一描述时缓实体在不同速率/类型下采用的语义分支。
 */
public final class SlowTickSemantics {

    private SlowTickSemantics() {
    }

    public static Mode classify(boolean player, boolean projectile, double rate) {
        if (rate >= 1.0D) {
            return Mode.NORMAL;
        }
        if (rate <= 0.0D) {
            return Mode.FULL_FREEZE;
        }
        if (player) {
            return Mode.PLAYER_PACKET_ISOLATED;
        }
        if (projectile) {
            return Mode.PROJECTILE_COMPENSATED;
        }
        return Mode.MOVEMENT_ONLY;
    }

    public enum Mode {
        FULL_FREEZE,
        MOVEMENT_ONLY,
        PROJECTILE_COMPENSATED,
        PLAYER_PACKET_ISOLATED,
        NORMAL
    }
}
