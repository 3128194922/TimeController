package com.example.timecontroller.config;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/**
 * 慢动作兼容配置 (SERVER config,由 Forge 自动同步到客户端,保证双端一致)
 * <p>
 * 生成于 world/serverconfig/timecontroller-server.toml。
 * <ul>
 *   <li>{@code gravityOverrides}: 按实体 ID 覆盖慢动作重力补偿值,
 *       格式 "modid:entity_id=重力" (如 "irons_spellbooks:magic_missile=0.0")。
 *       mod 弹体若下坠速度异常,可在此精确指定;置 0 表示不补偿。</li>
 *   <li>{@code frozenEntities}: 完全冻结的实体 ID 黑名单。
 *       每 tick 重写自身速度的追踪类弹体 (如潜影贝子弹) 无法被速度缩放缓速,
 *       可加入黑名单改为完全冻结 (双端一致,不会闪回)。</li>
 * </ul>
 */
public class SlowMotionConfig {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> GRAVITY_OVERRIDES;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> FROZEN_ENTITIES;

    /** 实体 ID → 重力补偿覆盖 (volatile: 配置加载/同步在网络线程回调) */
    private static volatile Map<ResourceLocation, Double> gravityOverrides = Map.of();
    private static volatile Set<ResourceLocation> frozenEntities = Set.of();

    static {
        BUILDER.push("slowMotion");
        GRAVITY_OVERRIDES = BUILDER
                .comment("按实体 ID 覆盖抛射体慢动作重力补偿,格式 \"modid:entity_id=重力\",如 \"minecraft:egg=0.04\";设为 0 表示该实体不补偿重力")
                .defineListAllowEmpty("gravityOverrides", List.<String>of(),
                        o -> o instanceof String s && s.matches("\\S+:\\S+=\\d+(\\.\\d+)?"));
        FROZEN_ENTITIES = BUILDER
                .comment("完全冻结的实体 ID 黑名单 (对无法慢速模拟的追踪类弹体使用,冻结后双端一致不会闪回)")
                .defineListAllowEmpty("frozenEntities", List.<String>of(),
                        o -> o instanceof String s && ResourceLocation.isValidResourceLocation(s));
        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    private SlowMotionConfig() {
    }

    /**
     * 在 SERVER config 加载/重载 (服务端) 或同步 (客户端) 时解析。
     * 事件里会带上非本 mod 的 config,需过滤。
     * <p>
     * 通过 {@link ForgeConfigSpec.ConfigValue#get()} 读取已加载的值
     * (config data 是 NightConfig 对象,不能当作 java.util.Map 强转)。
     * 任何解析异常都降级为空表,绝不让游戏崩溃。
     */
    public static void parse(ModConfig config) {
        if (config.getSpec() != SPEC) return;
        try {
            Map<ResourceLocation, Double> gravity = new HashMap<>();
            for (String entry : GRAVITY_OVERRIDES.get()) {
                String[] parts = entry.split("=", 2);
                if (parts.length == 2) {
                    gravity.put(new ResourceLocation(parts[0].trim()), Double.parseDouble(parts[1].trim()));
                }
            }
            Set<ResourceLocation> frozen = new HashSet<>();
            for (String entry : FROZEN_ENTITIES.get()) {
                frozen.add(new ResourceLocation(entry.trim()));
            }
            gravityOverrides = Map.copyOf(gravity);
            frozenEntities = Set.copyOf(frozen);
        } catch (Exception e) {
            LOGGER.error("Failed to parse timecontroller slow motion config, falling back to defaults", e);
            gravityOverrides = Map.of();
            frozenEntities = Set.of();
        }
    }

    /** 查询实体的重力补偿覆盖;无覆盖返回 null */
    public static Double getGravityOverride(Entity entity) {
        return gravityOverrides.get(entityId(entity));
    }

    /** 实体是否在冻结黑名单中 */
    public static boolean isFrozen(Entity entity) {
        return frozenEntities.contains(entityId(entity));
    }

    private static ResourceLocation entityId(Entity entity) {
        return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
    }
}
