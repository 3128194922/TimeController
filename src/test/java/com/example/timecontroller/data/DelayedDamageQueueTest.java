package com.example.timecontroller.data;

import java.util.Map;
import java.util.UUID;

/**
 * 无第三方测试依赖的延迟伤害队列测试。
 * 通过 main 执行，便于在 ForgeGradle 依赖不可用时仍验证纯数据逻辑。
 */
public final class DelayedDamageQueueTest {

    private DelayedDamageQueueTest() {
    }

    public static void main(String[] args) {
        UUID caster = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        UUID otherTarget = UUID.randomUUID();

        DelayedDamageQueue queue = new DelayedDamageQueue();
        queue.add(caster, target, 2.5F);
        queue.add(caster, target, 1.5F);
        queue.add(caster, otherTarget, 4.0F);

        require(close(queue.get(caster, target), 4.0F), "同一目标的伤害没有正确累计");
        require(close(queue.get(caster, otherTarget), 4.0F), "不同目标的伤害被错误合并");

        Map<UUID, Float> drained = queue.drain(caster);
        require(drained.size() == 2, "取出施法者伤害时目标数量不正确");
        require(close(drained.get(target), 4.0F), "取出的累计伤害不正确");
        require(close(drained.get(otherTarget), 4.0F), "取出的第二个目标伤害不正确");
        require(queue.isEmpty(), "取出后队列没有清空");
    }

    private static boolean close(Float actual, float expected) {
        return actual != null && Math.abs(actual - expected) < 0.0001F;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
