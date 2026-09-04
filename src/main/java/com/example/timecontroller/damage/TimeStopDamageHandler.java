package com.example.timecontroller.damage;

import com.example.timecontroller.TimeControllerMod;
import com.example.timecontroller.data.TimeSlowSavedData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;

/**
 * 时停期间的玩家伤害规则。
 *
 * <ul>
 *     <li>非时停玩家攻击时停玩家: 取消伤害并反弹给攻击者。</li>
 *     <li>时停玩家攻击非时停玩家: 取消伤害并累计，时停结束后一次结算。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TimeControllerMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TimeStopDamageHandler {

    private static final ThreadLocal<Boolean> APPLYING_DELAYED_DAMAGE =
            ThreadLocal.withInitial(() -> false);

    private TimeStopDamageHandler() {
    }

    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        if (APPLYING_DELAYED_DAMAGE.get()) return;
        if (!(event.getEntity() instanceof ServerPlayer target)) return;
        if (!(target.level() instanceof net.minecraft.server.level.ServerLevel serverLevel)) return;

        Player attacker = resolvePlayer(event);
        if (!(attacker instanceof ServerPlayer serverAttacker)) return;
        if (attacker == target) return;

        MinecraftServer server = serverLevel.getServer();
        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        boolean targetIsCaster = data.isCaster(target.getUUID());
        boolean attackerIsCaster = data.isCaster(serverAttacker.getUUID());

        if (targetIsCaster && !attackerIsCaster) {
            event.setCanceled(true);
            reflectDamage(serverAttacker, event.getAmount());
        } else if (attackerIsCaster && !targetIsCaster) {
            event.setCanceled(true);
            data.queueDelayedDamage(serverAttacker.getUUID(), target.getUUID(), event.getAmount());
        }
    }

    private static Player resolvePlayer(LivingAttackEvent event) {
        Entity sourceEntity = event.getSource().getEntity();
        Player player = asPlayerOrProjectileOwner(sourceEntity);
        if (player != null) return player;
        return asPlayerOrProjectileOwner(event.getSource().getDirectEntity());
    }

    private static Player asPlayerOrProjectileOwner(Entity entity) {
        if (entity instanceof Player player) return player;
        if (entity instanceof Projectile projectile && projectile.getOwner() instanceof Player player) {
            return player;
        }
        return null;
    }

    private static void reflectDamage(ServerPlayer attacker, float amount) {
        if (Float.isFinite(amount) && amount > 0.0F) {
            attacker.hurt(attacker.damageSources().playerAttack(attacker), amount);
        }
    }

    /** 在某个时停施法者的状态移除后，结算其累计伤害。 */
    public static void flushForAttacker(MinecraftServer server, UUID attackerUUID) {
        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        Map<UUID, Float> pending = data.drainDelayedDamage(attackerUUID);
        if (pending.isEmpty()) return;

        ServerPlayer attacker = server.getPlayerList().getPlayer(attackerUUID);
        for (Map.Entry<UUID, Float> entry : pending.entrySet()) {
            ServerPlayer target = server.getPlayerList().getPlayer(entry.getKey());
            if (target == null) {
                data.restoreDelayedDamage(attackerUUID, entry.getKey(), entry.getValue());
                continue;
            }
            applyDelayedDamage(target, attacker, entry.getValue());
        }
    }

    /** 目标登录时补发之前因目标离线而暂存的伤害。 */
    public static void flushForTarget(MinecraftServer server, ServerPlayer target) {
        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        Map<UUID, Float> pending = data.drainDelayedDamageForTarget(target.getUUID());
        for (Map.Entry<UUID, Float> entry : pending.entrySet()) {
            if (data.isCaster(entry.getKey())) {
                data.restoreDelayedDamage(entry.getKey(), target.getUUID(), entry.getValue());
                continue;
            }
            ServerPlayer attacker = server.getPlayerList().getPlayer(entry.getKey());
            applyDelayedDamage(target, attacker, entry.getValue());
        }
    }

    private static void applyDelayedDamage(ServerPlayer target, ServerPlayer attacker, float amount) {
        APPLYING_DELAYED_DAMAGE.set(true);
        try {
            target.hurt(attacker == null
                    ? target.damageSources().generic()
                    : target.damageSources().playerAttack(attacker), amount);
        } finally {
            APPLYING_DELAYED_DAMAGE.remove();
        }
    }
}
