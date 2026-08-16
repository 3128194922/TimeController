package com.example.timecontroller.data;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数据包驱动的抛射体重力表
 * <p>
 * JSON 位置: {@code data/<包名>/timecontroller/... 不适用},
 * 实际为 {@code data/timecontroller/projectile_gravity/<实体命名空间>/<实体路径>.json},
 * 内容 {@code {"gravity": 0.08}};文件名即实体 ID (如 {@code cataclysm/spark.json} → {@code cataclysm:spark})。
 * <p>
 * 服务端在数据包加载/重载时解析 (见 {@code ProjectileGravityReloadListener}),
 * 并通过 {@code GravityTableSyncS2CPacket} 同步到客户端,保证双端补偿一致。
 * 优先级: SERVER config 覆盖 &gt; 本表 &gt; 原版基类兜底 (见 EntitySlowHelper)。
 */
public final class ProjectileGravityManager {

    /** 服务端权威表 (数据包解析线程写入,volatile 保证主线程可见) */
    private static volatile Map<ResourceLocation, Double> serverTable = Map.of();

    /** 客户端同步表 (网络包写入) */
    private static volatile Map<ResourceLocation, Double> clientTable = Map.of();

    private ProjectileGravityManager() {
    }

    public static void setServerTable(Map<ResourceLocation, Double> table) {
        serverTable = Map.copyOf(table);
    }

    public static Map<ResourceLocation, Double> getServerTable() {
        return serverTable;
    }

    public static void setClientTable(Map<ResourceLocation, Double> table) {
        clientTable = new ConcurrentHashMap<>(table);
    }

    /** 查询实体的数据包重力;无条目返回 null */
    public static Double lookup(Entity entity) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return entity.level().isClientSide ? clientTable.get(id) : serverTable.get(id);
    }
}
