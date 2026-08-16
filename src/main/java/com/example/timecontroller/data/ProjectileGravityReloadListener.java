package com.example.timecontroller.data;

import com.example.timecontroller.TimeControllerMod;
import com.example.timecontroller.network.GravityTableSyncS2CPacket;
import com.example.timecontroller.network.ModMessages;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

/**
 * 数据包重力表加载器
 * <p>
 * 扫描所有数据包的 {@code data/timecontroller/projectile_gravity/<实体ns>/<实体id>.json},
 * 解析为 实体ID → 重力 表并写入 {@link ProjectileGravityManager},
 * 随后把新表同步给所有在线玩家。
 * <p>
 * 通过 AddReloadListenerEvent 注册 (服务端数据包加载/重载 /reload 时触发)。
 */
public class ProjectileGravityReloadListener extends SimplePreparableReloadListener<Map<ResourceLocation, Double>> {

    private static final Gson GSON = new Gson();
    private static final String FOLDER = "projectile_gravity";

    @Override
    protected Map<ResourceLocation, Double> prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, Double> table = new HashMap<>();
        // key 形如 timecontroller:projectile_gravity/<实体ns>/<实体path>.json
        for (Map.Entry<ResourceLocation, Resource> entry : manager.listResources(FOLDER,
                loc -> loc.getPath().endsWith(".json")).entrySet()) {
            String path = entry.getKey().getPath();
            String rel = path.substring((FOLDER + "/").length(), path.length() - ".json".length());
            int slash = rel.indexOf('/');
            if (slash <= 0 || slash == rel.length() - 1) {
                continue; // 缺少 <实体命名空间>/<实体id> 结构
            }
            ResourceLocation entityId;
            try {
                entityId = new ResourceLocation(rel.substring(0, slash), rel.substring(slash + 1));
            } catch (Exception e) {
                continue;
            }
            try (Reader reader = entry.getValue().openAsReader()) {
                JsonObject json = GSON.fromJson(reader, JsonObject.class);
                if (json != null && json.has("gravity")) {
                    table.put(entityId, json.get("gravity").getAsDouble());
                }
            } catch (Exception e) {
                TimeControllerMod.LOGGER.warn("Failed to parse projectile gravity file {}: {}",
                        entry.getKey(), e.getMessage());
            }
        }
        return table;
    }

    @Override
    protected void apply(Map<ResourceLocation, Double> table, ResourceManager manager, ProfilerFiller profiler) {
        ProjectileGravityManager.setServerTable(table);
        TimeControllerMod.LOGGER.info("Loaded {} projectile gravity entries from datapacks", table.size());
        // 同步到在线玩家 (世界刚加载时无人在线,由登录事件补发)
        if (ServerLifecycleHooks.getCurrentServer() != null
                && !ServerLifecycleHooks.getCurrentServer().getPlayerList().getPlayers().isEmpty()) {
            ModMessages.sendToAllPlayers(new GravityTableSyncS2CPacket(table));
        }
    }
}
