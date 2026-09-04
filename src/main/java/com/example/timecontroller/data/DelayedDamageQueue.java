package com.example.timecontroller.data;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 按施法者和目标累计延迟伤害。
 * 该类只负责纯数据操作，实际伤害结算由服务端主线程执行。
 */
public final class DelayedDamageQueue {

    private final Map<UUID, Map<UUID, Float>> pending = new HashMap<>();

    public synchronized void add(UUID attackerUUID, UUID targetUUID, float amount) {
        if (attackerUUID == null || targetUUID == null || !Float.isFinite(amount) || amount <= 0.0F) {
            return;
        }
        Map<UUID, Float> targetDamage = pending.computeIfAbsent(attackerUUID, ignored -> new HashMap<>());
        float current = targetDamage.getOrDefault(targetUUID, 0.0F);
        targetDamage.put(targetUUID, Math.min(Float.MAX_VALUE, current + amount));
    }

    public synchronized Float get(UUID attackerUUID, UUID targetUUID) {
        Map<UUID, Float> targetDamage = pending.get(attackerUUID);
        return targetDamage == null ? null : targetDamage.get(targetUUID);
    }

    /** 取出某个施法者的全部延迟伤害，并从队列移除。 */
    public synchronized Map<UUID, Float> drain(UUID attackerUUID) {
        Map<UUID, Float> targetDamage = pending.remove(attackerUUID);
        return targetDamage == null ? Map.of() : Map.copyOf(targetDamage);
    }

    /** 取出某个目标收到的全部延迟伤害，并从队列移除。 */
    public synchronized Map<UUID, Float> drainForTarget(UUID targetUUID) {
        Map<UUID, Float> result = new HashMap<>();
        pending.entrySet().removeIf(entry -> {
            Float amount = entry.getValue().remove(targetUUID);
            if (amount != null) {
                result.put(entry.getKey(), amount);
            }
            return entry.getValue().isEmpty();
        });
        return Map.copyOf(result);
    }

    /** 返回用于 SavedData 持久化的深拷贝。 */
    public synchronized Map<UUID, Map<UUID, Float>> snapshot() {
        Map<UUID, Map<UUID, Float>> copy = new HashMap<>();
        for (Map.Entry<UUID, Map<UUID, Float>> entry : pending.entrySet()) {
            copy.put(entry.getKey(), Map.copyOf(entry.getValue()));
        }
        return Map.copyOf(copy);
    }

    public synchronized boolean isEmpty() {
        return pending.isEmpty();
    }
}
