package com.example.timecontroller.data;

import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class TimeSlowDataDimensionTest {

    private static final ResourceLocation OVERWORLD = new ResourceLocation("minecraft", "overworld");
    private static final ResourceLocation NETHER = new ResourceLocation("minecraft", "the_nether");

    private TimeSlowDataDimensionTest() {
    }

    public static void main(String[] args) {
        shouldMatchOnlySameDimension();
        shouldKeepDimensionThroughNetworkEncodeDecode();
        shouldKeepDimensionThroughSavedDataNbt();
        shouldDefaultLegacyNbtToOverworld();
        shouldNotShareGlobalRateAcrossDimensions();
        shouldIgnoreSphereFollowCasterFromOtherDimension();
        shouldRequireActiveCasterDimensionAndExpiry();
    }

    private static void shouldMatchOnlySameDimension() {
        UUID caster = UUID.randomUUID();
        TimeSlowData data = new TimeSlowData(
                caster, NETHER,
                TimeSlowMode.GLOBAL, 100, -1, 10L, null, 32.0, null);

        require(data.isInDimension(NETHER),
                "同维度应匹配");
        require(!data.isInDimension(OVERWORLD),
                "跨维度不应匹配");
    }

    private static void shouldKeepDimensionThroughNetworkEncodeDecode() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        TimeSlowData original = new TimeSlowData(
                UUID.randomUUID(), NETHER,
                TimeSlowMode.GLOBAL, 75, 100L, 10L, null, 32.0, null);

        original.encode(buf);
        TimeSlowData decoded = TimeSlowData.decode(buf);

        require(original.dimensionId().equals(decoded.dimensionId()), "网络维度未保留");
    }

    private static void shouldKeepDimensionThroughSavedDataNbt() {
        TimeSlowSavedData savedData = new TimeSlowSavedData();
        UUID netherCaster = UUID.randomUUID();
        UUID overworldCaster = UUID.randomUUID();
        savedData.addSlow(new TimeSlowData(
                netherCaster, NETHER,
                TimeSlowMode.GLOBAL, 100, -1L, 10L, null, 32.0, null));
        savedData.addSlow(new TimeSlowData(
                overworldCaster, OVERWORLD,
                TimeSlowMode.GLOBAL, 25, -1L, 20L, null, 32.0, null));

        CompoundTag root = savedData.save(new CompoundTag());
        ListTag slows = root.getList("slows", Tag.TAG_COMPOUND);
        require(slows.size() == 2, "保存后的时缓条目数量不正确");
        for (int i = 0; i < slows.size(); i++) {
            require(slows.getCompound(i).contains("dimension", Tag.TAG_STRING), "NBT 未写入 dimension 字段");
        }

        TimeSlowSavedData loaded = TimeSlowSavedData.load(root);
        Map<UUID, TimeSlowData> byCaster = new HashMap<>();
        for (TimeSlowData slow : loaded.getAllSlows()) {
            byCaster.put(slow.casterUUID(), slow);
        }
        require(NETHER.equals(byCaster.get(netherCaster).dimensionId()), "NBT 维度未保留");
        require(OVERWORLD.equals(byCaster.get(overworldCaster).dimensionId()), "第二条 NBT 维度未保留");
    }

    private static void shouldDefaultLegacyNbtToOverworld() {
        UUID caster = UUID.randomUUID();
        CompoundTag root = new CompoundTag();
        ListTag slows = new ListTag();
        CompoundTag entry = new CompoundTag();
        entry.putUUID("caster", caster);
        entry.putString("mode", TimeSlowMode.GLOBAL.name());
        entry.putInt("percentage", 40);
        entry.putLong("duration", -1L);
        entry.putLong("startTick", 5L);
        entry.putDouble("radius", 32.0);
        slows.add(entry);
        root.put("slows", slows);
        root.put("delayedDamage", new ListTag());

        TimeSlowSavedData loaded = TimeSlowSavedData.load(root);
        TimeSlowData slow = loaded.getAllSlows().iterator().next();
        require(OVERWORLD.equals(slow.dimensionId()), "旧 NBT 缺少维度时没有默认到主世界");
    }

    private static void shouldNotShareGlobalRateAcrossDimensions() {
        TimeSlowSavedData savedData = new TimeSlowSavedData();
        savedData.addSlow(new TimeSlowData(
                UUID.randomUUID(), NETHER,
                TimeSlowMode.GLOBAL, 100, -1L, 10L, null, 32.0, null));
        savedData.addSlow(new TimeSlowData(
                UUID.randomUUID(), OVERWORLD,
                TimeSlowMode.GLOBAL, 25, -1L, 10L, null, 32.0, null));

        require(close(savedData.getGlobalRate(NETHER, 10L), 0.0), "下界全局时缓速率错误");
        require(close(savedData.getGlobalRate(OVERWORLD, 10L), 0.75), "主世界全局时缓速率错误");
        require(close(savedData.getGlobalRate(new ResourceLocation("minecraft", "the_end"), 10L), 1.0),
                "无记录维度应返回正常速率");
    }

    private static void shouldIgnoreSphereFollowCasterFromOtherDimension() {
        TimeSlowData slow = new TimeSlowData(
                UUID.randomUUID(), OVERWORLD,
                TimeSlowMode.SPHERE_FOLLOW, 60, -1L, 10L, null, 8.0, null);

        require(close(TimeSlowSavedData.rateAtPosition(
                        slow, OVERWORLD, 10L, 0.0, 64.0, 0.0,
                        new Vec3(0.0, 64.0, 0.0), NETHER), 1.0),
                "施法者跨维度后不应继续命中原维度坐标");
    }

    private static void shouldRequireActiveCasterDimensionAndExpiry() {
        UUID caster = UUID.randomUUID();
        TimeSlowSavedData savedData = new TimeSlowSavedData();
        savedData.addSlow(new TimeSlowData(
                caster, NETHER, TimeSlowMode.GLOBAL, 100, 5L, 10L, null, 32.0, null));

        require(savedData.isCaster(caster), "共享 UUID 查询仍应表示条目存在");
        require(savedData.isActiveCaster(caster, NETHER, 14L), "未过期且同维度施法者应有效");
        require(!savedData.isActiveCaster(caster, OVERWORLD, 14L), "跨维度施法者不应有效");
        require(!savedData.isActiveCaster(caster, NETHER, 15L), "过期施法者不应有效");
        require(savedData.isCaster(caster), "维度/过期查询不应改变共享 UUID 语义");
    }

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) < 0.0001;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
