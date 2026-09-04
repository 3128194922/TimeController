package com.example.timecontroller.command;

import com.example.timecontroller.TimeControllerMod;
import com.example.timecontroller.data.TimeSlowData;
import com.example.timecontroller.data.TimeSlowMode;
import com.example.timecontroller.data.TimeSlowSavedData;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * /timecontroller 指令注册
 * <p>
 * 用法:
 * <pre>
 * # 全局时停 (整个维度)
 * /timecontroller global <caster:player> <percentage> <duration>
 *
 * # 跟随球形 (以施法者为中心)
 * /timecontroller sphere_follow <caster:player> <percentage> <duration> [radius]
 *
 * # 固定球形 (以指令执行者位置为中心)
 * /timecontroller sphere_fixed <caster:player> <percentage> <duration> [radius]
 *
 * # 目标列表 - 通过选择器指定目标实体
 * /timecontroller targets <caster:player> <percentage> <duration> entities <targets>
 *
 * # 目标列表 - 通过射线检测指定目标 (看向实体)
 * /timecontroller targets <caster:player> <percentage> <duration> raycast [range]
 *
 * # 移除时缓
 * /timecontroller remove <caster:player>
 *
 * # 列出所有时缓
 * /timecontroller list
 * </pre>
 * <p>
 * caster 参数会自动补全在线玩家ID;targets 参数支持 @e 选择器并显示实体名。
 */
public class TimeControllerCommand {

    private static final double DEFAULT_RADIUS = 32.0;
    private static final double DEFAULT_RAYCAST_RANGE = 64.0;

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("timecontroller")
                .requires(src -> src.hasPermission(2))

                // ── global 模式 ──
                .then(Commands.literal("global")
                        .then(Commands.argument("caster", EntityArgument.player())
                                .then(Commands.argument("percentage", IntegerArgumentType.integer(0, 100))
                                        .then(Commands.argument("duration", LongArgumentType.longArg(-1))
                                                .executes(ctx -> executeAdd(ctx, TimeSlowMode.GLOBAL,
                                                        DEFAULT_RADIUS, null))
                                        )
                                )
                        )
                )

                // ── sphere_follow 模式 ──
                .then(Commands.literal("sphere_follow")
                        .then(Commands.argument("caster", EntityArgument.player())
                                .then(Commands.argument("percentage", IntegerArgumentType.integer(0, 100))
                                        .then(Commands.argument("duration", LongArgumentType.longArg(-1))
                                                .executes(ctx -> executeAdd(ctx, TimeSlowMode.SPHERE_FOLLOW,
                                                        DEFAULT_RADIUS, null))
                                                .then(Commands.argument("radius", DoubleArgumentType.doubleArg(0.1))
                                                        .executes(ctx -> executeAdd(ctx, TimeSlowMode.SPHERE_FOLLOW,
                                                                DoubleArgumentType.getDouble(ctx, "radius"), null))
                                                )
                                        )
                                )
                        )
                )

                // ── sphere_fixed 模式 ──
                .then(Commands.literal("sphere_fixed")
                        .then(Commands.argument("caster", EntityArgument.player())
                                .then(Commands.argument("percentage", IntegerArgumentType.integer(0, 100))
                                        .then(Commands.argument("duration", LongArgumentType.longArg(-1))
                                                .executes(ctx -> executeAdd(ctx, TimeSlowMode.SPHERE_FIXED,
                                                        DEFAULT_RADIUS, null))
                                                .then(Commands.argument("radius", DoubleArgumentType.doubleArg(0.1))
                                                        .executes(ctx -> executeAdd(ctx, TimeSlowMode.SPHERE_FIXED,
                                                                DoubleArgumentType.getDouble(ctx, "radius"), null))
                                                )
                                        )
                                )
                        )
                )

                // ── targets 模式 (两种目标指定方式) ──
                .then(Commands.literal("targets")
                        .then(Commands.argument("caster", EntityArgument.player())
                                .then(Commands.argument("percentage", IntegerArgumentType.integer(0, 100))
                                        .then(Commands.argument("duration", LongArgumentType.longArg(-1))

                                                // 子方式: entities (选择器)
                                                .then(Commands.literal("entities")
                                                        .then(Commands.argument("targets", EntityArgument.entities())
                                                                .executes(ctx -> executeAddWithEntities(ctx, DEFAULT_RADIUS))
                                                        )
                                                )

                                                // 子方式: raycast (射线检测)
                                                .then(Commands.literal("raycast")
                                                        .executes(ctx -> executeAddWithRaycast(ctx, DEFAULT_RAYCAST_RANGE))
                                                        .then(Commands.argument("range", DoubleArgumentType.doubleArg(1.0, 256.0))
                                                                .executes(ctx -> executeAddWithRaycast(ctx,
                                                                        DoubleArgumentType.getDouble(ctx, "range")))
                                                        )
                                                )

                                        )
                                )
                        )
                )

                // ── 移除时缓 ──
                .then(Commands.literal("remove")
                        .then(Commands.argument("caster", EntityArgument.player())
                                .executes(TimeControllerCommand::executeRemove)
                        )
                )

                // ── 列表 ──
                .then(Commands.literal("list")
                        .executes(TimeControllerCommand::executeList)
                )
        );
    }

    // ── 执行: 添加 (通用路径, targets=null) ──

    private static int executeAdd(CommandContext<CommandSourceStack> ctx, TimeSlowMode mode,
                                  double radius, Set<UUID> targetUUIDs) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        MinecraftServer server = src.getServer();

        ServerPlayer caster = EntityArgument.getPlayer(ctx, "caster");
        UUID casterUUID = caster.getUUID();
        int percentage = IntegerArgumentType.getInteger(ctx, "percentage");
        long duration = LongArgumentType.getLong(ctx, "duration");

        Vec3 fixedCenter = null;
        if (mode == TimeSlowMode.SPHERE_FIXED) {
            fixedCenter = src.getPosition();
        }

        long startTick = TimeControllerMod.getUnifiedGameTime(server);
        ResourceLocation dimensionId = src.getLevel().dimension().location();
        TimeSlowData data = new TimeSlowData(
                casterUUID, dimensionId, mode, percentage, duration, startTick,
                fixedCenter, radius, targetUUIDs
        );

        TimeSlowSavedData savedData = TimeSlowSavedData.get(server);
        savedData.addSlow(data);
        TimeControllerMod.onTimeSlowAdded(server, data);

        final String casterName = caster.getName().getString();
        src.sendSuccess(() -> Component.literal(
                String.format("时缓已添加: 施法者=%s 模式=%s 百分比=%d%% 持续=%d tick 半径=%.1f",
                        casterName, mode, percentage, duration, radius)), true);
        return 1;
    }

    // ── 执行: targets 模式 - entities 选择器 ──

    private static int executeAddWithEntities(CommandContext<CommandSourceStack> ctx, double radius) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();

        Collection<? extends Entity> entities = EntityArgument.getEntities(ctx, "targets");
        if (entities.isEmpty()) {
            src.sendFailure(Component.literal("未选择到任何实体"));
            return 0;
        }

        Set<UUID> targetUUIDs = new HashSet<>();
        for (Entity e : entities) {
            targetUUIDs.add(e.getUUID());
        }

        int result = executeAdd(ctx, TimeSlowMode.TARGETS, radius, targetUUIDs);

        // 附加提示: 列出选中的目标
        if (result > 0) {
            final int count = targetUUIDs.size();
            src.sendSuccess(() -> Component.literal(
                    String.format("已选中 %d 个目标实体", count)), false);
        }
        return result;
    }

    // ── 执行: targets 模式 - raycast 射线检测 ──

    private static int executeAddWithRaycast(CommandContext<CommandSourceStack> ctx, double range) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        Entity executor = src.getEntity();

        if (executor == null) {
            src.sendFailure(Component.literal("射线检测需要实体执行者 (请以玩家身份执行)"));
            return 0;
        }

        // 执行射线检测: 从执行者眼睛位置沿视线方向检测实体
        Vec3 eyePos = executor.getEyePosition(1.0F);
        Vec3 lookVec = executor.getLookAngle();
        Vec3 endPos = eyePos.add(lookVec.scale(range));

        ServerLevel level = src.getLevel();
        AABB searchBox = new AABB(eyePos, endPos).inflate(1.0);

        List<Entity> candidates = level.getEntities(executor, searchBox, e -> e.isPickable() && e.isAlive());
        EntityHitResult hit = null;
        double closestDist = Double.MAX_VALUE;

        for (Entity e : candidates) {
            AABB box = e.getBoundingBox();
            Vec3 hitVec = box.clip(eyePos, endPos).orElse(null);
            if (hitVec != null) {
                double dist = eyePos.distanceToSqr(hitVec);
                if (dist < closestDist && dist <= range * range) {
                    closestDist = dist;
                    hit = new EntityHitResult(e, hitVec);
                }
            }
        }

        if (hit == null) {
            src.sendFailure(Component.literal(
                    String.format("射线未检测到实体 (范围 %.1f 格)", range)));
            return 0;
        }

        Entity target = hit.getEntity();
        Set<UUID> targetUUIDs = new HashSet<>();
        targetUUIDs.add(target.getUUID());

        int result = executeAdd(ctx, TimeSlowMode.TARGETS, DEFAULT_RADIUS, targetUUIDs);

        if (result > 0) {
            final String targetName = target.getName().getString();
            final double dist = Math.sqrt(closestDist);
            final UUID targetId = target.getUUID();
            src.sendSuccess(() -> Component.literal(
                    String.format("射线命中: %s (距离 %.1f 格, UUID: %s)",
                            targetName, dist, targetId)), false);
        }
        return result;
    }

    // ── 执行: 移除 ──

    private static int executeRemove(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        MinecraftServer server = src.getServer();

        ServerPlayer caster = EntityArgument.getPlayer(ctx, "caster");
        UUID casterUUID = caster.getUUID();

        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        if (!data.isCaster(casterUUID)) {
            final String name = caster.getName().getString();
            src.sendFailure(Component.literal("该玩家没有活跃的时缓: " + name));
            return 0;
        }

        TimeSlowData removedSlow = data.getSlow(casterUUID).orElseThrow();
        data.removeSlow(casterUUID);
        TimeControllerMod.onTimeSlowRemoved(server, casterUUID, removedSlow.dimensionId());

        final String casterName = caster.getName().getString();
        src.sendSuccess(() -> Component.literal("时缓已移除: " + casterName), true);
        return 1;
    }

    // ── 执行: 列表 ──

    private static int executeList(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        MinecraftServer server = src.getServer();

        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        if (data.getAllSlows().isEmpty()) {
            src.sendSuccess(() -> Component.literal("当前没有活跃的时缓"), false);
            return 0;
        }

        int count = 0;
        for (TimeSlowData slow : data.getAllSlows()) {
            count++;
            ServerPlayer caster = server.getPlayerList().getPlayer(slow.casterUUID());
            final int idx = count;
            final String casterName = caster != null ? caster.getName().getString()
                    : slow.casterUUID().toString().substring(0, 8);
            final String dur = slow.durationTicks() == -1 ? "无限" : slow.durationTicks() + " tick";
            final TimeSlowData slowData = slow;
            src.sendSuccess(() -> Component.literal(
                    String.format("[%d] %s | %s %d%% %s",
                            idx, casterName, slowData.mode(), slowData.percentage(), dur)), false);
        }
        return count;
    }
}
