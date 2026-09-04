package com.example.timecontroller.util;

public final class EntitySlowSemanticsTest {

    private EntitySlowSemanticsTest() {
    }

    public static void main(String[] args) {
        shouldClassifyNormalEntityPartialRateAsMovementOnly();
        shouldClassifyNormalEntityZeroRateAsFullFreeze();
        shouldClassifyProjectilePartialRateAsProjectileCompensated();
        shouldClassifyPlayerPartialRateAsPlayerPacketIsolated();
        shouldClassifyRateAtLeastOneAsNormal();
    }

    private static void shouldClassifyNormalEntityPartialRateAsMovementOnly() {
        require(SlowTickSemantics.classify(false, false, 0.5D) == SlowTickSemantics.Mode.MOVEMENT_ONLY,
                "普通实体中间速率应为仅缩放最终位移");
    }

    private static void shouldClassifyNormalEntityZeroRateAsFullFreeze() {
        require(SlowTickSemantics.classify(false, false, 0.0D) == SlowTickSemantics.Mode.FULL_FREEZE,
                "普通实体完整时停应为完全冻结");
    }

    private static void shouldClassifyProjectilePartialRateAsProjectileCompensated() {
        require(SlowTickSemantics.classify(false, true, 0.5D) == SlowTickSemantics.Mode.PROJECTILE_COMPENSATED,
                "抛射体中间速率应保留速度缩放与重力补偿");
    }

    private static void shouldClassifyPlayerPartialRateAsPlayerPacketIsolated() {
        require(SlowTickSemantics.classify(true, false, 0.5D) == SlowTickSemantics.Mode.PLAYER_PACKET_ISOLATED,
                "玩家中间速率应走包隔离语义");
    }

    private static void shouldClassifyRateAtLeastOneAsNormal() {
        require(SlowTickSemantics.classify(false, false, 1.0D) == SlowTickSemantics.Mode.NORMAL,
                "速率大于等于 1 应为正常语义");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
