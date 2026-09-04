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
- **维度隔离**:时缓配置绑定施法维度,不会跨维度误伤实体、天气或世界节奏
- **四种作用范围**:全局、跟随球形、固定球形、目标列表
- **时缓玩家攻击**:取消无敌帧,允许连击
- **延迟伤害结算**:时缓施法者攻击非施法者玩家时会延迟结算,在其状态移除后统一结算
- **持久化**:重启服务器后自动恢复时缓状态
- **非玩家实体减速**:普通实体、抛射体、方块实体、红石/流体计划 tick、天气周期按各自语义减速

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

### 实体语义

服务端 `ServerLevelMixin` 拦截 `guardEntityTick`,并保持客户端 `ClientLevelMixin` 使用同一套规则,避免抛射体和普通实体闪回。

- **普通实体 (`0 < rate < 1`)**:完整执行一次原版 Tick,然后只把本 Tick 的最终位移按 `rate` 缩放。AI、动画、计时器、受击逻辑仍按原版节奏推进。
- **完全冻结 (`rate = 0`)**:才会跳过实体 Tick。新生成实体允许跑一次初始化 Tick,冻结中的实体保留动量,解冻后继续原轨迹。
- **抛射体 (`0 < rate < 1`)**:维持现有“速度缩放 + 重力补偿”方案,让飞行速度、命中判定和双端视觉保持一致。
- **已落地箭**:在任意受时缓影响时都会保持冻结,不会继续参与中间速率下的速度缩放或位移补偿。
- **玩家**:不走实体慢 Tick。玩家的“他人看到静止、时缓玩家彼此可见”边界由 `ServerGamePacketListenerImplMixin` 的包过滤负责。

### 世界节奏语义

- **方块实体 Tick**:按位置速率降低完整 Tick 频率,Create 机械、漏斗、熔炉等沿用该路径。
- **红石计划 Tick / 流体 Tick**:按位置速率重排执行频率; `rate = 0` 时冻结, `0 < rate < 1` 时通过累加器平均延后。
- **天气周期**:只受全局时缓影响,并按统一时间基准减速;局部球形时缓不会改动整维度天气。
- **不受影响的系统**:随机 Tick、昼夜时间推进,以及尚未接入的位置无关世界系统,目前仍保持原版节奏。

### 世界节奏实现

计划 Tick、流体 Tick 和天气周期使用累加器稀释执行频率:

```
effectiveRate = 1.0 - percentage / 100.0
每 tick 累加 effectiveRate
  >= 1.0 → 允许 tick 一次,累加值减 1.0
  < 1.0  → 跳过本次 tick
```

这样能让减速分布更均匀(如 50% 严格每 2 tick 执行 1 次),避免概率跳过的不均匀感。

### 玩家间视角隔离

Mixin `ServerGamePacketListenerImplMixin` 拦截 `send()`,过滤时缓玩家的实体广播包:

| 发送方 | 接收方 | 处理 |
|---|---|---|
| 时缓玩家 | 非时缓玩家 | **搁置**(不发送,对方看到其静止) |
| 时缓玩家 | 时缓玩家 | 正常发送(互相可见) |
| 非时缓玩家 | 任何人 | 正常发送 |

- **时缓结束时**:丢弃历史搁置包,向非时缓玩家发送 `ClientboundTeleportEntityPacket`(最终位置),产生"瞬移"效果
- **新玩家进入时缓**:直接同步其他时缓玩家的当前位置,不补发历史包
- **边界**:这里只隔离玩家广播包,不接管普通实体/抛射体的物理减速,两者由各自路径独立处理

### 伤害结算

Mixin `LivingEntityMixin` 在 `hurt()` 注入:当时缓玩家(caster)发起攻击时,将目标的 `invulnerableTime` 归零,允许连续攻击。
时缓施法者攻击非施法者玩家时,伤害会进入延迟队列,在该施法者状态移除后统一结算,避免目标在施法者活跃期间被提前结算。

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
│   ├── ServerLevelMixin.java           # 实体/世界节奏减速
│   ├── ServerGamePacketListenerImplMixin.java  # 玩家间视角隔离
│   ├── ClientboundMoveEntityPacketAccessor.java  # 包字段访问器
│   └── LivingEntityMixin.java          # 时缓玩家攻击取消无敌帧
├── util/
│   ├── EntitySlowHelper.java           # 普通实体/抛射体时缓语义
│   ├── SlowTickSemantics.java          # 统一时缓语义分类
│   └── SlowTickingBlockEntity.java     # 方块实体 tick 减速包装
└── client/
    └── ClientTimeSlowManager.java      # 客户端时缓状态管理
```

## 设计限制

- **玩家边界**:所有玩家均不受实体慢 Tick 影响,玩家间隔离只过滤广播包,不倒带历史输入
- **施法者**:保持正常速度(相对加速效果)
- **世界系统覆盖面**:红石计划 Tick、流体 Tick、方块实体 Tick、天气周期已接入;随机 Tick、昼夜时间与其他未接入系统暂不受影响
- **普通实体语义**:`0 < rate < 1` 时不会降 AI/动画频率,只缩放最终位移,因此可能出现动作节奏快于位移速度的现象
- **多施法者重叠**:取最高百分比的配置生效
- **球形模式**:每 tick 检查实体或坐标是否在区域内,离开区域即恢复正常

## 兼容性

- Minecraft 1.20.1
- Forge 47.x
- 依赖 Mixin 0.8.5

## 许可证

MIT
