# Servux — Folia / Paper 移植版

把 Fabric 服务端模组 **Servux 0.12.2** 移植成 **Folia / Paper** 插件。

- 上游：[`sakura-ryoko/servux`](https://github.com/sakura-ryoko/servux)（LGPLv3）
- 支持 MC：**1.21.11 / 26.1.2 / 26.2 / 26.3**
- 插件入口：`fi.dy.masa.servux.plugin.ServuxPlugin`

如果你在服务器粘贴投影的时候遇到服务器仍然使用指令粘贴，一定要查看投影设置菜单里面有没有打开entityDataSync！！！
111主包大学实习比较忙，有什么问题晚上8点后才能回复，建议加QQ回复较快：3032626316
AAA关注塔菲谢谢喵~终末地危机合约镀层批发喵~
B站账号：TowardsNight向晚之诗
抖音账号：TowardsNight向晚之诗
---
> 这是**非官方**移植版，与 masa、Sakura-Ryoko 无隶属关系。
> 分发/修改前请阅读 [`NOTICE.md`](NOTICE.md)。

---

## 功能

| 功能 | 频道 | 状态 |
|---|---|---|
| 结构边界框（Litematica） | `servux:structures` | ✅ |
| HUD 元数据（MiniHUD：出生点/种子/天气/TPS） | `servux:hud_metadata` | ✅ |
| 实体 / 方块实体 NBT | `servux:entity_data` | ✅ |
| Litematica 实体数据 | `servux:litematics` | ✅ |
| Tweakeroo 数据 | `servux:tweaks` | ⚠️ 部分（`stackable_shulkers` 未启用） |
| 服务端投影粘贴 | `servux:litematics` | ✅ 按区块调度 |
| **Fill / Delete 区域任务** | `servux:litematics` | ✅ 本次新增（Folia 按区块） |
| Easy Place V3 | — | ✅ 服务端校正朝向 |
| 粘贴不触发方块更新 | — | ✅ `UPDATE_SKIP_ON_PLACE` |
| 服务端保存投影（Save） | — | ⛔ 暂不支持（会明确提示） |
| `/servux` 命令 / 配置 | `servux:main` | ✅ |

---

## 下载

| Minecraft | 文件 | 说明 |
|---|---|---|
| 26.3 | `Servux-Folia26.3-latest.jar` | 含全部最新修改 |
| 26.2 | `Servux-Folia26.2-fixed.jar` | 同上 |
| 26.1.2 | `Servux-Folia26.1-latest.jar` | 同上 |
| 1.21.11 | `Servux-Folia1.21.11-latest.jar` | 同上 |

> 1.21.8 及以下版本暂未用最新代码重建，请先使用对应旧包，或等待后续更新。

---

## 安装

1. 按服务端 MC 版本选择 jar，放入 `plugins/`，重启。
2. 客户端开启同步（三个模组默认关闭，且只有开启后才会握手）：
   - **Litematica** → Generic → `entityDataSync`
   - **MiniHUD** → Generic → `hudDataSync` + `entityDataSync`
   - **Tweakeroo** → Generic → `entityDataSync`
3. Easy Place 需要客户端 `easyPlaceProtocolVersion` 为 `V3` 或 `AUTO`。

---

## Via 兼容

插件内置 Via 兼容层：通过 ViaVersion 的 API 读取每个玩家的**客户端版本**，并据此下发对应的协议号和 `servux-fabric-<客户端版本>` 元数据。

- 需要服务端安装 **ViaVersion + ViaBackwards**
- 当前覆盖 **1.21.11 及以上**的协议族（`3/3/2/2/2`）
- 1.20.6–1.21.10 的 `2/2/1/1/1` 协议族**尚未完成** payload 级回移，暂不保证
- 未安装 Via 时行为与普通服务端一致

---

## 构建

需要 JDK 21+（推荐 JDK 26）。

```powershell
# 1) 把对应 Folia 服务端的 libraries/ 与 versions/<mc>/folia-<mc>.jar 放进 libs/
# 2) 构建
powershell -ExecutionPolicy Bypass -File tools/build-plugin.ps1 -Libs <libs目录>
# 产物：dist/servux-paper-<mc>-0.12.2.jar
```

`libs/*.jar` 已被 `.gitignore` 忽略，不要提交服务端依赖。

---

## 最近更新（2026-12-18）

### 修复：EasyPlace V3

- **朝向/半砖错误**：解码改用 packet 的 `clicked` 坐标作为协议 X 基准，实际放置位置用于 `canSurvive` 与 `setBlock`
- **相邻点击/漏斗方向**：同时识别 `clicked` 与 `clicked.relative(side)`，修复 `EASY_PLACE_CLICK_ADJACENT` 和 `litematica-printer` 下的漏斗、楼梯等方向错误
- **实际世界状态**：直接读取 `player.level().getBlockState(placed)`，不再用放置后重新计算的 `stateOrig` 比较
- **快速连续放置**：单槽 Pending 改为按玩家有界队列（32 条 / 3 秒 TTL），并在取消、退出、重进时清理
- **命中高度**：重写 hit 时保留 Y/Z，只把 X 居中以通过原版校验

> 26.3 对应包：`Servux-Folia26.3-EasyPlaceFix2.jar`。

---

## 本次更新（2026-11-24）

### 新增

- **Folia 上的 Fill / Delete**：`TaskFillArea` / `TaskDeleteArea` 增加按区块调度，每个区块在所属区域线程执行；完成后用 `finishProcessingChunk` 清理 `boxesInChunks`
- **任务日志**：`TaskScheduler: starting task '<名字>'` / `ended after <N> ms`
- **Via 兼容层**：按客户端版本下发协议号与元数据

### 修复

- **Issue #2**：Folia 上不再调用 `MinecraftServer.getGameRules()`，避免每 tick 抛 `UnsupportedOperationException` 刷爆日志
- **任务停止崩溃**：`TaskProcessChunkBase.stop` / `TaskBase.notifyListener` / `InfoHudSync` 改用全局区域调度，修复 `MinecraftServer.execute` 在 Folia 上的 `UnsupportedOperationException`
- **Save 提示**：不再落到“invalid task”，改为明确的“暂不支持”

### 版本

- 1.21.11 / 26.1.2 / 26.2 / 26.3 均已按最新代码重建

---

## 已知限制

1. **Save**（服务端保存投影）仍不支持。
2. **1.20.6–1.21.10 的 Via 兼容**未完成（协议 2 族 payload 需回移）。
3. 天气广播为 HUD tick 轮询，最多一个 `update_interval` 的延迟。
4. Mixin 类功能未移植：堆叠潜影盒、Allay 修复、铁轨/楼梯/箱子镜像修正。
5. 仅在离线/在线 Folia 26.3 测试过加载与协议；1.21.11/26.1/26.2 为编译通过，建议先测试服验证。

---

## 更新记录

见 [`CHANGELOG.md`](CHANGELOG.md)。

---

## 许可

上游 Servux 使用 **LGPLv3**，本移植版沿用同一许可，详见 [`LICENSE.txt`](LICENSE.txt)。
分发、修改或二次发布前请阅读 [`NOTICE.md`](NOTICE.md)。
