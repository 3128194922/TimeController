# TimeController

多人时间缓慢 / 时停 Mod (Forge 1.20.1)。本mod由AI编写。

## 参考MOD
https://github.com/Mega32K/MegaTimeStop?tab=License-1-ov-file

## 特性

- **服务端权威的时间控制**:不依赖客户端静态字段,支持专用服多人环境
- **连续百分比减速**:0-100% 任意调节,100% 即完全时停
- **玩家间视角隔离**(核心创新):借鉴 Blink 机制,由服务端搁置时缓玩家的操作包,实现"时间维度隔离"
  - 时缓玩家之间互相可见(忽略百分比差异)
  - 非时缓玩家看到的时缓玩家是静止的
  - 时缓结束时非时缓玩家会看到"瞬移"(类似 Blink 释放)
  - 新进入者直接状态同步,不补发历史包
- **四种作用范围**:全局、跟随球形、固定球形、目标列表
- **时缓玩家攻击**:取消无敌帧,允许连击
- **持久化**:重启服务器后自动恢复时缓状态
- **非玩家实体减速**:不影响红石、作物、日夜等机制

## 安装

将构建生成的 jar 文件放入 `mods` 文件夹,需要 Forge 1.20.1 (47.x)。

```bash
./gradlew build
# 产物: build/libs/timecontroller-1.0.0.jar
```

## 指令

权限等级:2(管理员)

### 添加时缓

| 模式 | 命令 |
|---|---|
| 全局 | `/timecontroller global <caster:player> <percentage> <duration>` |
| 跟随球形 | `/timecontroller sphere_follow <caster:player> <percentage> <duration> [radius]` |
| 固定球形 | `/timecontroller sphere_fixed <caster:player> <percentage> <duration> [radius]` |
| 目标列表(选择器) | `/timecontroller targets <caster:player> <percentage> <duration> entities <targets>` |
| 目标列表(射线) | `/timecontroller targets <caster:player> <percentage> <duration> raycast [range]` |

### 其他

| 命令 | 说明 |
|---|---|
| `/timecontroller remove <caster:player>` | 移除指定玩家的时缓 |
| `/timecontroller list` | 列出所有活跃时缓 |

### 参数说明

| 参数 | 说明 |
|---|---|
| `caster:player` | 施法者玩家(自动补全在线玩家ID),豁免时缓影响 |
| `percentage` | 0-100,100 = 完全时停 |
| `duration` | 持续时间(tick),`-1` = 无限 |
| `radius` | 球形半径,默认 32 |
| `targets` | 实体选择器(如 `@e[type=!player,distance=..16]`) |
| `range` | 射线检测范围,默认 64 格,最大 256 |

### 示例

```
# 全局时停 200 tick (10秒)
/timecontroller global Steve 100 200

# Steve 获得 50% 减速领域,半径 32,无限时长
/timecontroller sphere_follow Steve 50 -1 32

# 在执行者位置创建固定 80% 减速区域,半径 16
/timecontroller sphere_fixed Steve 80 100 16

# 选择器指定目标(16格内非玩家实体)
/timecontroller targets Steve 100 200 entities @e[type=!player,distance=..16]

# 射线检测目标(看向实体,默认 64 格)
/timecontroller targets Steve 100 200 raycast

# 射线检测目标(自定义 32 格范围)
/timecontroller targets Steve 100 200 raycast 32

# 移除 Steve 的时缓
/timecontroller remove Steve

# 列出所有时缓
/timecontroller list
```

## 工作原理

### 实体减速(累加器机制)

服务端 Mixin `ServerLevelMixin` 拦截 `guardEntityTick`,用累加器实现平滑减速:

```
effectiveRate = 1.0 - percentage / 100.0
每 tick 累加 effectiveRate
  >= 1.0 → 允许 tick 一次,累加值减 1.0
  < 1.0  → 跳过本次 tick
```

保证减速分布均匀(如 50% 严格每 2 tick tick 1 次),避免概率跳过的不均匀感。

### 玩家间视角隔离

Mixin `ServerGamePacketListenerImplMixin` 拦截 `send()`,过滤时缓玩家的实体广播包:

| 发送方 | 接收方 | 处理 |
|---|---|---|
| 时缓玩家 | 非时缓玩家 | **搁置**(不发送,对方看到其静止) |
| 时缓玩家 | 时缓玩家 | 正常发送(互相可见) |
| 非时缓玩家 | 任何人 | 正常发送 |

- **时缓结束时**:丢弃历史搁置包,向非时缓玩家发送 `ClientboundTeleportEntityPacket`(最终位置),产生"瞬移"效果
- **新玩家进入时缓**:直接同步其他时缓玩家的当前位置,不补发历史包

### 伤害结算

Mixin `LivingEntityMixin` 在 `hurt()` 注入:当时缓玩家(caster)发起攻击时,将目标的 `invulnerableTime` 归零,允许连续攻击。

## 数据持久化

使用 `SavedData` 模式,存储于 overworld 的 `data/timecontroller_timeslow.dat`。服务器重启后自动恢复所有活跃时缓配置。

> 注意:搁置的网络包无法持久化,重启后时缓玩家位置直接以服务端当前状态为准。

## 文件结构

```
src/main/java/com/example/timecontroller/
├── TimeControllerMod.java              # 主Mod类,事件处理,状态同步
├── data/
│   ├── TimeSlowMode.java               # 作用范围枚举
│   ├── TimeSlowData.java               # 时缓配置 record (含序列化)
│   └── TimeSlowSavedData.java          # 持久化 + tick累加器
├── network/
│   ├── ModMessages.java                # SimpleChannel 注册
│   ├── TimeSlowSyncS2CPacket.java      # 完整同步 (玩家加入时)
│   └── TimeSlowUpdateS2CPacket.java    # 单条更新 (增/删时广播)
├── command/
│   └── TimeControllerCommand.java      # /timecontroller 指令
├── mixin/
│   ├── ServerLevelMixin.java           # 实体 tick 跳过
│   ├── ServerGamePacketListenerImplMixin.java  # 玩家间视角隔离
│   ├── ClientboundMoveEntityPacketAccessor.java  # 包字段访问器
│   └── LivingEntityMixin.java          # 时缓玩家攻击取消无敌帧
└── client/
    └── ClientTimeSlowManager.java      # 客户端时缓状态管理
```

## 设计限制

- **非玩家实体**:所有玩家均不受实体 tick 跳过影响(玩家间隔离走包搁置逻辑)
- **施法者**:保持正常速度(相对加速效果)
- **红石/作物/日夜**:不受影响(只跳过实体 tick)
- **多施法者重叠**:取最高百分比的配置生效
- **球形模式**:每 tick 检查实体是否在区域内,离开区域即恢复正常

## 兼容性

- Minecraft 1.20.1
- Forge 47.x
- 依赖 Mixin 0.8.5

## 许可证

MIT
