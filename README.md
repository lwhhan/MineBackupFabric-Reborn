# MineBackup — Fabric 1.20.1 移植版（4.0.2）

MineBackup 的 Minecraft 1.20.1 / Fabric 移植。源码基线为上游 **Leafuke/MineBackup-Mod v4.0.2**
的 `Fabric/Fabric-1.21` 目录，逐文件移植到 1.20.1 + Java 17。

> 本仓库是第三方移植，非上游官方发行版。上游作者 Leafuke，移植维护 lwhhan。
> 协议 MIT，与原项目一致。

---

## 1. 这个版本做了什么

上游 4.0.0/4.0.1 是一次架构级重构，不是小版本迭代：

| 变化 | 说明 |
|---|---|
| Interop V3 协议 | 取代旧版 KnotLink 直连，新增握手、世界准入（WorldAdmission）、交接证明（HandoffProof） |
| 分支检出 | 备份不再只有一条时间线，可按分支检出（BranchCatalog / BranchCheckoutHandle） |
| 云操作 | 新增 CloudOperations / CloudCommands，支持云端备份的列出、上传、下载、删除 |
| 配置 GUI | 新增 MineBackupConfigScreen / EditorScreen / AutomationScreen / SettingsPage 四个界面 |
| 配置系统重做 | ConfigDraft + ConfigField，支持字段级校验、改动追踪、范围提示 |
| 命令体系扩充 | 新增 CheckoutCommands、BackupBrowser、CloudCommands、ProjectSettingsNetwork |
| 运行时重构 | HotSaveCoordinator、WorldOperationSession、InteropRequests、OperationChat、BackupViews |

以上全部随本次移植进入 1.20.1 版本，版本号与上游对齐为 **4.0.2**。

---

## 2. 与上游 4.0.2 的差异

移植不是简单改版本号。以下差异是 1.20.1 平台限制导致的，均为有意为之。

### 2.1 映射体系

上游 `Fabric/Fabric-1.21` 使用 **Yarn** 映射（`net.minecraft.text.Text`、
`net.minecraft.server.world.ServerWorld`）。本移植沿用此前 3.4.1 移植版的做法，使用
**Mojang 官方映射**（`net.minecraft.network.chat.Component`、
`net.minecraft.server.level.ServerLevel`），`build.gradle` 中为
`mappings loom.officialMojangMappings()`。

因此全部 155 个 Java 文件做过一次 Yarn → Mojang 的包名与类型名转换。

### 2.2 Java 21 → Java 17

上游编译目标 Java 21，1.20.1 生态停留在 Java 17。已降级的语法：

| 上游写法 | 本移植替换 |
|---|---|
| `List.getFirst()`（SequencedCollection） | `.get(0)` |
| `Thread.ofPlatform()` | `util/Threads.daemonFactory() / daemonThread()` |
| `Math.clamp(...)` | `util/Maths.clamp(...)`（int/long/float/double 四个重载） |
| `switch` 模式匹配 | `if (x instanceof T t)` 链 |

### 2.3 移除的 Mixin

1.20.1 缺少上游依赖的若干类，以下 Mixin 无法照搬，已从 `minebackup.mixins.json`
与 `minebackup.client.mixins.json` 中移除：

| Mixin | 移除原因 |
|---|---|
| `ServerEntityManagerInvoker` | `ServerEntityManager` 是 1.20.5+ 才有的类，1.20.1 物理上不存在 |
| `ServerLevelMixin` | 重定向目标是 `ServerEntityManager.tick()`，同上 |
| `ChunkMapMixin` | 目标类在 1.20.1 是 `ChunkMap`，POI 写入路径与 1.21 不同 |
| `CommandSuggestionsMixin` | 1.20.1 的 `CommandSuggestions` 内部结构与 1.21 差异过大 |
| `CommandSuggestionListMixin` | 同上，且 `Rect2i` 包路径在 1.20.1 不存在 |
| `OptionsScreenMixin` | 1.20.1 的 `OptionsScreen` 无 `ThreePartsLayoutWidget` |

保留的 Mixin：

- `SectionStorageAccessor` — 1.20.1 的 region 写入器在 `SectionStorage.worker`
  字段（`IOWorker`），通过 `synchronize(boolean)` 等待落盘。上游 1.21 叫
  `storageAccess` / `ChunkPosKeyedStorage` + `completeAll(boolean)`，
  1.21.11+ 叫 `simpleRegionStorage` / `SimpleRegionStorage` + `synchronize(boolean)`。
- `WorldOpenFlowsMixin` — 目标从 1.21 的 `IntegratedServerLoader.start()` 改为
  1.20.1 的 `WorldOpenFlows.loadLevel(Screen, String)`（`openWorld(String, Runnable)`
  是 1.20.2 才有的重载）。**这是核心功能**：恢复过程中拦截世界打开，等待 interop
  世界准入；`WorldOpenGate` 用 90 秒超时自愈，避免用户中途关屏导致闸门卡死。
- `MinecraftServerMixin`（移植新增）— 1.20.1 的 `fabric-lifecycle-events-v1` 没有
  `ServerLifecycleEvents.BEFORE_SAVE`，而强制保存前必须释放进行中的热保存步骤，
  因此直接注入 `MinecraftServer.saveEverything(boolean, boolean, boolean)` 的 HEAD，
  通过 `MineBackupRuntime.beforeForcedSave(...)` 回调。上游 1.21 用该事件实现同一语义。

`MineBackup.defersRegionWrites(...)` 保留，作为业务层标志继续生效。

### 2.4 网络层重写

`command/ProjectSettingsNetwork.java` 在上游使用 1.20.5+ 的 payload API
（`CustomPayload` / `PacketCodec` / `RegistryByteBuf`）。1.20.1 没有这些类，
已改用 Fabric Networking v1 的经典 channel API：

```java
ServerPlayNetworking.registerGlobalReceiver(REQUEST_CHANNEL, (server, player, handler, buf, sender) -> ...);
ServerPlayNetworking.send(player, VIEW_CHANNEL, PacketByteBufs.create());
```

序列化改为手写 `FriendlyByteBuf` 的 `writeUUID` / `writeUtf` / `writeEnum` 等。
协议语义、字段顺序、页大小校验与上游一致。

### 2.5 GUI 布局垫片

上游四个界面依赖 1.21 的 `LinearLayout.refreshPositions()` / `forEachChild()` /
`getMainPositioner()` 与 `HeaderAndFooterLayout`。1.20.1 的布局包小得多，
本移植自带 `client/gui/layout/LinearLayout.java` 作为等价实现（实现
`LayoutElement`，提供 vertical/horizontal、spacing、positioner、box 固定容器）。

其他 UI 适配：

- `NoticeScreen` / `MessageScreen`（1.20.2+）→ 自带 `client/gui/NoticeScreen`、`client/gui/StatusScreen`
- `Screen.renderBackground(GuiGraphics, int, int, float)` → 1.20.1 单参 `renderBackground(GuiGraphics)`
- `mouseScrolled(x, y, horizontal, vertical)` → 1.20.1 三参 `mouseScrolled(x, y, delta)`
- `clearAndInit()` → `rebuildWidgets()`，`shouldPause()` → `isPauseScreen()`，`close()` → `onClose()`
- `Button.Builder.narrationSupplier(...)`（1.20.2+）→ 移除
- `EditBox.setEditableColor / setChangedListener` → `setTextColor / setResponder`
- `Font.getWidth / trimToWidth` → `width / substrByWidth`
- ModMenu 集成默认关闭：`maven.terraformersmc.com` 在国内常被连接重置，为让构建零第三方仓库依赖，
  `ModMenuIntegration.java` 保留在源码树中但被 `build.gradle` 的 `sourceSets.main.java.exclude` 排除编译，
  `fabric.mod.json` 也不注册 `modmenu` entrypoint。配置界面改由 `/mbconfig` 命令和按键绑定进入

---

## 3. 运行要求

| 项目 | 版本 |
|---|---|
| Minecraft | 1.20.1 |
| Fabric Loader | ≥ 0.15.11 |
| Fabric API | 0.92.2+1.20.1 |
| Java | 17+ |
| 桌面端 | FolderRewind 1.11.0 + MineRewind 1.11.0，或 MineBackup 1.17.0 |

> **重要**：4.0.x 的 interop V3 协议要求桌面端同步升级。旧版桌面端
> （FolderRewind 1.9.x / MineBackup 1.16.x）会握手失败，无法备份或恢复。

---

## 4. 构建

工具链：**Gradle 8.12.1 + Fabric Loom 1.9.2 + JDK 17**（wrapper 已固定版本）。

```bash
./gradlew build          # Windows: .\gradlew.bat build
```

产物在 `build/libs/minebackupFabric-4.0.2.jar`。

依赖来源只有 `maven.fabricmc.net` 和 `mavenCentral()`，**不需要任何第三方仓库**。

**配置界面入口**（不依赖 ModMenu）：

| 入口 | 用法 |
|---|---|
| 命令 | 游戏内输入 `/mbconfig` |
| 按键 | 选项 → 控制 → 按键绑定 → 杂项 → 「MineBackup 配置」，默认未绑定 |

**如需恢复 ModMenu 集成**（网络能访问 `maven.terraformersmc.com` 时）：

1. `build.gradle` 的 `repositories` 加 `maven { url = uri("https://maven.terraformersmc.com/releases/") }`
2. `dependencies` 加 `modImplementation "com.terraformersmc:modmenu:${project.modmenu_version}"`
3. 删除 `sourceSets { main { java { exclude ... } } }` 整段
4. `fabric.mod.json` 的 `entrypoints` 加回 `"modmenu": ["com.leafuke.minebackup.client.gui.ModMenuIntegration"]`

> **版本说明**：不要用 Gradle 8.13+ 或 Gradle 9。Gradle 8.13 起修改了
> `org.gradle.api.problems.Problems#forNamespace` 的签名，Loom 1.6/1.7 会在插件
> 初始化阶段直接抛 `NoSuchMethodError`（表现为 "Could not create an instance of
> type LoomProblemReporter"）。
> 同时 Loom 1.9.2 声明要求 Gradle ≥ 8.11，因此 wrapper 固定为 Gradle 8.12.1。
> 上下界夹住：**Gradle 必须 ≥ 8.11 且 < 8.13**。
>
> 若首次构建前切换过 Gradle 版本，先清缓存：`./gradlew --stop`，删除 `.gradle/`
> 与 `build/` 目录，再重新构建。

---

## 5. 已知限制

**本移植完成的是源码级移植，尚未在 1.20.1 环境中编译通过并实机验证。**

已完成的静态工作：

- 155 个 Java 文件的映射转换与语法降级
- 全部 1.20.1 缺失类逐个替换或移除
- 网络层、GUI 层、Mixin 层的平台适配
- `fabric.mod.json`、两个 `mixins.json`、`gradle.properties`、`build.gradle`、`settings.gradle` 全部重写
- `en_us.json` / `zh_cn.json` 各 403 个键，JSON 校验通过

已完成的静态校验（基于 Mojang 官方 1.20.1 `client.txt` 映射表，7436 个类）：

- 全部 `net.minecraft.*` import 存在性校验：0 缺失
- 限定名调用（`ClassName.member`）326 处：0 缺失
- 局部变量方法调用 369 处：0 缺失
- 局部变量字段访问 87 处：0 缺失
- 155 个文件的括号/引号平衡：全部通过
- 项目内部 import 155 个类：全部可解析
- Mixin 配置、entrypoint 类文件：全部存在

校验过程中修掉的真实 API 差异（Yarn → Mojang 1.20.1）：
`gui.screen` → `gui.screens`（复数）、`gui.screen.world` → `gui.screens.worldselection`、
`Tooltip.of` → `Tooltip.create`、`ServerAddress.isValid/parse` → `isValidAddress/parseString`、
`ConfirmLinkScreen.open` → `confirmLinkNow`、`CommandSourceStack.sendFeedback/sendError` →
`sendSuccess/sendFailure`、`getWorld` → `getLevel`、`hasPermissionLevel` → `hasPermission`、
`MutableComponent.styled` → `withStyle`、`Component.getContent` → `getContents`、
`isDedicated` → `isDedicatedServer`、`getSaveProperties` → `getWorldData`、
`getWorlds` → `getAllLevels`、`isOnThread` → `isSameThread`、`getServerPort` → `getPort`、
`getCurrentServerEntry` → `getCurrentServer`、`ServerData.isLocal` → `isLan`、
`KeyMapping.wasPressed` → `consumeClick`、`getNarratedTitle` → `getNarrationMessage`、
`mc.world` → `mc.level`、`mc.currentScreen` → `mc.screen`、`mc.inGameHud` → `mc.gui`、
`ServerLevel.savingDisabled` → `noSave`、`ServerPlayer.networkHandler` → `connection`、
`IntegratedServer.getDefaultGameMode/openToLan` → `getDefaultGameType/publishServer`、
`PlayerList.areCheatsAllowed` → `isAllowCheatsForAllPlayers`。

仍需实机确认的部分：

1. GUI 布局垫片在 1.20.1 的实际渲染效果（滚动、对齐、Tab 切换）
2. 移除的 6 个 Mixin 带来的行为差异（备份期间实体卸载、POI 写入时序）
3. 桌面端 interop V3 握手在 1.20.1 上的端到端连通性
4. `WorldOpenFlows` 注入点在实际启动流程中的命中时机

---

## 6. 致谢

- 上游作者 **Leafuke**，MineBackup 与 Just Enough Accidents 的原创实现
- 本移植仅做平台适配，核心设计、协议、业务逻辑均来自上游
