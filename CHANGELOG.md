# 更新记录

## 2026-12-18

### 修复：EasyPlace V3

- **`BlockPlaceContext` 偏移**：不再用放置后重新计算的 `ctx.getClickedPos()` 解码；使用实际放置坐标做生存/校验，使用 packet 的 `clicked` 坐标做协议 X 基准
- **实际状态比较**：直接读取世界中的 `placedState`，不再用原始 hit 重新计算 `stateOrig`
- **相邻点击识别**：`intercept()` 同时检查 `clicked` 与其 `clicked.relative(side)` 的 X 偏移，支持 `EASY_PLACE_CLICK_ADJACENT` / `litematica-printer`
- **Pending 并发**：单槽 `Pending` 改为按玩家 `ConcurrentLinkedDeque`，上限 32、3 秒 TTL；事件取消、退出、重新进服时清理
- **命中高度**：重写 hit 时只把 X 放到块中心，Y/Z 钳制保留，避免楼梯/台阶强制底层
- **`PlacementHandler` 重载**：新增 `applyPlacementProtocolV3(state, context, protocolPos)`，解码用 `protocolPos`，`canSurvive`/最终状态仍用 `context.pos()`
- **漏斗方向**：相邻点击时以 packet 的 `clicked` 作为 X 基准，避免 `placed` 与 `clicked` X 轴相差 1 造成的 facing 解析错误

### 构建

- 26.3：`Servux-Folia26.3-EasyPlaceFix2.jar`

---

## 2026-12-03

### 修复 / 兼容

- Fabric API 6.x 频道注册：新增 `c:version` / `c:register` 与旧版 `minecraft:register` 兼容发送
- Paper 配置阶段发送频道注册
- 客户端注册 `servux:*` 后服务端主动推送 metadata，避免 Litematica 因未发出元数据请求而无法识别 Servux

---

## 2026-11-24

### 新增

- **Folia 上的 Fill / Delete 区域任务**
  - `LitematicsDataProvider.onTaskRequest` 不再一刀切拒绝 Folia 任务（Save 除外）
  - `TaskFillArea` 增加 `executeFolia`：全局 tick 只推进状态，真正的方块写入按区块投递到所属区域线程
  - 完成后调用 `finishProcessingChunk`，同时清理 `boxesInChunks`、`pendingChunks`
  - `TaskDeleteArea` 继承同一路径
  - 失败重试上限 `MAX_FOLIA_RETRIES = 100`
- **任务开始/结束日志**
  - `TaskScheduler: starting task '<名字>'`
  - `TaskScheduler: task '<名字>' ended after <N> ms`
- **Via 兼容层（`ClientProtocol`）**
  - 通过 ViaVersion API 读取客户端协议号
  - 按客户端版本返回 `version` 与 `servux-fabric-<客户端版本>-0.12.2`
  - 1.21.11+ 保持 `3/3/2/2/2`；1.20.1–1.21.10 预留降级
  - `plugin.yml` 增加 `softdepend: [ViaVersion]`

### 修复

- **Issue #2：Folia 上 `MinecraftServer.getGameRules()` 抛 `UnsupportedOperationException`**
  - `TaskProcessChunkMultiPhase.checkCommandFeedbackGameRuleState()` 在 Folia 上直接跳过
  - `enableCommandFeedback()` 在 Folia 上不执行
  - 26.2 / 26.3 使用 Folia 判断；1.21.11 直接禁用 gamerule 探测
- **任务停止崩溃**
  - `TaskProcessChunkBase.stop()` 在 Folia 上改用 `FoliaCompat.runGlobal`
  - `TaskBase.notifyListener()` 同样处理
  - `InfoHudSync.onTransmitInfo()` / `onStop()` 同样处理
- **Save 请求提示**
  - 移除整段 Folia 拒绝后，`Save` 不再落到 `default` 的 “invalid task”，改为 “暂不支持”
- **`boxesInChunks` 清理**
  - 使用 `finishProcessingChunk(finishedPos)` 替代手动 `pendingChunks.remove`

### 版本

- 1.21.11、26.1.2、26.2、26.3 全部按最新代码重建

---

## 2026-11-22

- 新增 Via 兼容层初版（`ClientProtocol`），按客户端协议号调整元数据
- 服务端安装 ViaVersion + ViaBackwards 进行测试

---

## 2026-11-14

- PR #1 审查：
  - `boxesInChunks` 未清理 → 改用 `finishProcessingChunk`
  - Save 请求提示不明确 → 增加 `case "Save"`
- 修复 `TaskScheduler: error stopping task`（`MinecraftServer.execute` 在 Folia 上不可用）
- 增加任务开始/结束日志

---

## 2026-11-12

- 新增 Folia 26.2 / 26.1.2 / 1.21.11 / 1.21.8 版本构建
- 26.1 系列使用 26.1.2 构建（Folia 仅发布 26.1.2）
- 1.21.10 无 Folia 构建

---

## 2026-11-10

- 修复服务端粘贴触发侦测器 / BUD：使用 `UPDATE_SKIP_ON_PLACE`、`UPDATE_SUPPRESS_DROPS`
- 新增 Easy Place V3 服务端实现：拦截 `ServerboundUseItemOn` 解码 V3 协议，并在 `BlockPlaceEvent` 修正朝向
