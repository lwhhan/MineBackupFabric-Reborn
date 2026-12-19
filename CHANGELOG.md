# 更新日志

## 4.0.2 — Minecraft 1.20.1 / Fabric

与上游 Leafuke/MineBackup-Mod v4.0.2 版本号对齐（上游变更：`feat(interop): 适配共享目录并支持绑定还原`）。
移植基线仍为上游 `Fabric/Fabric-1.21` 目录。

### 新增

- **interop 存储位置**：`InteropFiles.Location`（`LEGACY` / `PROFILE`）。Windows 下 `PROFILE` 使用
  `%USERPROFILE%\FolderRewind\interop-v3`，记录里写入 `storage` 字段；旧记录无该字段视为 `LEGACY`
- **绑定还原**：`MineBackupApi.linkedTargetRef()`、`MineBackupApi.prepareRestore(BackupReference, RestoreRequest)`；
  新增 `api.v2.PreparedRestore`（一次性提交对象，准备阶段不产生变更、不加锁，`close()` 放弃未提交的准备）
- `LinkedOperationStatus.Snapshot` 新增 `restoredBackup` 字段（保留旧构造器，向后兼容）

### 变更

- `InteropClient.checkManualOpen` 返回 `OpenFence(operation, location)`；`InteropClient` 支持按 location 扫描端点目录
- `WorldOpenGate` / `ExitPermission` / `HandoffProof` / `WorldAdmission.enter` / `DedicatedRestoreManager` /
  `InteropRestoreSidecar` 全部携带 `Location`
- `CurrentWorldOperationCoordinator`：`restoreCurrent` 与 `rejectedRestore` 支持传入 operation id
- `MineBackupRuntime`：实现 `linkedTargetRef` / `prepareRestore`，`restoreSelected` 支持预设 operation id

## 4.0.1 — Minecraft 1.20.1 / Fabric

与上游 Leafuke/MineBackup-Mod v4.0.1 版本号对齐。移植基线为上游 `Fabric/Fabric-1.21` 目录。

### 新增（随上游 4.0.0/4.0.1 引入）

- **Interop V3 协议**：新的握手流程、世界准入（WorldAdmission）、交接证明（HandoffProof），
  取代旧版 KnotLink 直连方式
- **分支检出**：备份时间线支持分支，可按分支检出（BranchCatalog / BranchCheckoutHandle /
  CheckoutCommands）
- **云操作**：CloudOperations / CloudCommands，支持云端备份列出、上传、下载、删除
- **配置界面**：MineBackupConfigScreen / EditorScreen / AutomationScreen / SettingsPage
- **配置系统重做**：ConfigDraft + ConfigField，字段级校验、改动追踪、范围提示、刷新冲突比对
- **命令扩充**：BackupBrowser、CloudCommands、CheckoutCommands、ProjectSettingsNetwork
- **运行时组件**：HotSaveCoordinator、WorldOperationSession、InteropRequests、OperationChat、
  BackupViews、RestoreSuggestionDisplay
- **客户端世界打开闸门**：WorldOpenGate + LinkStatusScreen，恢复期间拦截世界打开

### 1.20.1 平台适配

- 全部 155 个 Java 文件从 Yarn 映射转换为 Mojang 官方映射
- Java 21 → Java 17：`getFirst()` → `get(0)`；`Thread.ofPlatform()` → `util/Threads`；
  `Math.clamp()` → `util/Maths`；switch 模式匹配 → instanceof 链
- 网络层：1.20.5+ 的 `CustomPayload` / `PacketCodec` / `RegistryByteBuf` 改为
  Fabric Networking v1 的 channel API + 手写 `FriendlyByteBuf` 序列化
- GUI 层：自带 `client/gui/layout/LinearLayout` 垫片；自带 `NoticeScreen` / `StatusScreen`；
  `renderBackground`、`mouseScrolled`、`clearAndInit`、`shouldPause`、`close`、
  `setEditableColor`、`setChangedListener`、`Font.getWidth` 等按 1.20.1 签名重写
- Mixin：保留 `SectionStorageAccessor`（`SectionStorage.worker` / `IOWorker` +
  `synchronize(boolean)`）与 `WorldOpenFlowsMixin`（注入 `WorldOpenFlows.loadLevel(Screen, String)`）；
  移除 6 个 1.20.1 无对应实现的 Mixin
- ModMenu 入口移除：依赖源 `maven.terraformersmc.com` 在国内不可达，改用 `/mbconfig` 客户端命令
  + 可绑定按键作为配置入口（详见下文「编译期修复」）

### 编译期修复（首轮 javac）

首次 `gradlew build` 通过 Loom 插件初始化后，javac 报 6 个错误，全部为"找不到符号"，已修复；
另主动扫描出 2 处同类隐藏问题。

| 位置 | 问题 | 修复 |
|---|---|---|
| `EditorScreen.java:29` | 字段声明用了 Yarn 名 `ClientPlayNetworkHandler` | `ClientPacketListener` |
| `MineBackupRuntime.java:214` | 参数用了 Yarn 名 `ServerPlayNetworkHandler` | `ServerGamePacketListenerImpl` |
| `ModMenuIntegration.java` | 缺 ModMenu 依赖，包 `com.terraformersmc.modmenu.api` 不存在 | 该文件从编译中排除（`sourceSets.main.java.exclude`），`fabric.mod.json` 不注册 `modmenu` entrypoint |
| `fabric.mod.json` | 曾注册 `modmenu` entrypoint | 移除；配置界面改由 `/mbconfig` 命令和按键绑定进入 |
| `LanAutoReconnectController.java:151` | `instanceof TranslatableTextContent`（Yarn 名） | `TranslatableContents` |
| `RestoreSuggestionDisplay.java:23` | 同上 | `TranslatableContents` |

工具链最终固定为 **Gradle 8.12.1 + Fabric Loom 1.9.2 + JDK 17**。

**关于 ModMenu**：`maven.terraformersmc.com` 在国内频繁连接重置，导致 `:modImplementation`
配置阶段就失败。ModMenu 只是配置界面的第三个入口，而项目本身已提供 `/mbconfig` 客户端命令
和可绑定的按键，因此改为不依赖它——`ModMenuIntegration.java` 保留在源码树中，用 Gradle
`exclude` 跳过编译，构建不再需要任何第三方仓库。恢复方法见 README 第 4 节。

### 编译期修复（第二轮 javac：1.20.2+ API 回退）

首轮修复后进入完整语义检查，javac 报出 104 条唯一错误（20 个文件）。根因是移植基线取自
上游 `Fabric-1.21`，其中一批 API 我误判为 1.20.1 已有，实际是 **1.20.2 及以后**才引入的。
本轮按 Mojang 官方 1.20.1 映射表逐项核对后全部回退。

| 1.20.2+ 写法 | 1.20.1 正确写法 | 处数 |
|---|---|---|
| `Component.formatted(...)` | `Component.withStyle(...)` | 29 |
| `Style.withUnderline(boolean)` | `Style.withUnderlined(Boolean)` | 5 |
| `Minecraft.getServer()` | `Minecraft.getSingleplayerServer()` | 6 |
| `PlayerList.getPlayerList()` | `PlayerList.getPlayers()` | 5 |
| `MinecraftServer.sendMessage(Component)` | `MinecraftServer.getPlayerList().broadcastSystemMessage(...)` / `LOGGER` | 2 |
| `ServerPlayer.sendMessage(Component)` | `ServerPlayer.sendSystemMessage(Component)` | 4 |
| `LocalPlayer.sendMessage(Component, boolean)` | `LocalPlayer.displayClientMessage(Component, boolean)` | 1 |
| `CommandSourceStack.sendMessage(Component)` | `CommandSourceStack.sendSuccess(Supplier, boolean)` | 1 |
| `CommandSourceStack.getName()` | `CommandSourceStack.getTextName()` | 1 |
| `Level.getRegistryKey()` | `Level.dimension()` | 1 |
| `MinecraftServer.getPermissionLevel(GameProfile)` | `MinecraftServer.getProfilePermissions(GameProfile)` | 1 |
| `MinecraftServer.stop(boolean)` | `MinecraftServer.halt(boolean)` | 1 |
| `Screen.addDrawableChild(...)` | `Screen.addRenderableWidget(...)` | 2 |
| `Screen.addSelectableChild(...)` | `Screen.addWidget(...)` | 1 |
| `new EditBox(font, w, h, title)` | `new EditBox(font, x, y, w, h, title)` | 2 |
| `EditBox.setText/getText` | `EditBox.setValue/getValue` | 3 |
| `Gui.getChatHud()` | `Gui.getChat()` | 1 |
| `InputConstants.Key.getCode()` | `InputConstants.Key.getValue()` | 1 |
| `WorldOpenFlows.openWorld(String, Runnable)` | `WorldOpenFlows.loadLevel(Screen, String)` | 1 |
| `ConnectScreen.startConnecting(..., boolean, Screen)` | 5 参数重载（无尾参） | 1 |
| `Font.substrByWidth(String, int)` | `Font.plainSubstrByWidth(String, int)` | 1 |
| `ServerData.address` | `ServerData.ip` | 3 |
| `Math.ceilDiv(int, int)`（Java 18+） | `(a + b - 1) / b` | 1 |
| `LinkedHashMap.pollFirstEntry()` | `remove(keySet().iterator().next())` | 1 |
| `ServerLifecycleEvents.BEFORE_SAVE` | 1.20.1 生命周期模块无此事件 → 新增 `MinecraftServerMixin` 注入 `saveEverything` | 1 |

另修两处类型问题：

- `client/gui/layout/LinearLayout.java` — `childSettings` 声明为 `List<Consumer<Settings>>`，
  实际存的是 `Settings`，改为 `List<Settings>`
- `client/gui/SettingsPage.java` — 1.20.1 的 `Screen` 没有 `client` 字段（1.20.2+ 才有
  `minecraft`），在 `SettingsPage` 补 `protected final Minecraft client = Minecraft.getInstance();`，
  一并覆盖 `EditorScreen` / `AutomationScreen` / `MineBackupConfigScreen` / `LinkStatusScreen`

Mixin 数量由 2 增至 3：新增 `MinecraftServerMixin`。

### 编译期修复（第三轮 javac：零散方法名与签名）

第二轮修完后 javac 只报 5 条，但其中 2 条属于同一盲区：**方法名在别处存在、却不在目标类上**，
静态校验的「全库方法名并集」过滤放过了它们。因此本轮除了修这 5 条，还额外把 Gson 与
`PlayerList` 的方法面完整过了一遍，再找出 2 条同类隐患，合计 7 处。

| 位置 | 1.20.2+ / 旧写法 | 1.20.1 正确写法 | 说明 |
|---|---|---|---|
| `LinkStatusScreen:83` | `client.isIntegratedServerRunning()` | `client.isLocalServer()` | `Minecraft` 只有 `isLocalServer()` / `hasSingleplayerServer()` / `isSingleplayer()`；后者在局域网开放时返回 false，语义不符 |
| `InteropRequests:342/343` | `JsonObject.isEmpty()` | `JsonObject.size() > 0` | Gson 的 `JsonObject` 无 `isEmpty()` |
| `InteropClient:454` | `getAsJsonArray("targets").isEmpty()` | `.size() == 0` | 同上，`JsonArray` 亦无 |
| `InteropSnapshot:122` | `getAsJsonArray("warningCodes").isEmpty()` | `.size() > 0` | 同上 |
| `CurrentWorldOperationCoordinator:720` | `client.level()` | `client.world()` | `client` 是 `InteropClient` 而非 `Minecraft`，`InteropClient` 暴露 `world()` |
| `FeedbackRouter:39` | `getPlayerList().broadcast(Component, boolean)` | `broadcastSystemMessage(Component, boolean)` | 1.20.1 的 `broadcast(...)` 是带坐标的定位音效重载（7 参数），系统聊天广播才是 `broadcastSystemMessage` |

复验：`isIntegratedServerRunning` / `JsonObject.isEmpty` / `.level()` / `PlayerList.broadcast`
全库残留为 0；`getPlayerList()` 后续调用只剩 `getPlayers()` / `getPlayer(uuid)` /
`broadcastSystemMessage(...)` / `isAllowCheatsForAllPlayers()` / `saveAll()`，均经映射表确认存在。

## 静态校验

以 Mojang 官方 1.20.1 `client.txt` 映射表（7436 个类）为基准建立校验工具链，
对全部 155 个文件做了四层校验，均 0 缺失：`net.minecraft.*` import 存在性、
限定名调用（326 处）、局部变量方法调用（369 处）、局部变量字段访问（87 处）；
另校验括号平衡、内部 import 可解析、Mixin 配置与 entrypoint 类文件存在。

校验中修正的真实 API 差异（Yarn → Mojang 1.20.1）：

- 包名：`gui.screen` → `gui.screens`（复数），`gui.screen.world` → `gui.screens.worldselection`
- `Tooltip.of` → `create`；`ServerAddress.isValid/parse` → `isValidAddress/parseString`
- `ConfirmLinkScreen.open` → `confirmLinkNow`
- `CommandSourceStack.sendFeedback/sendError` → `sendSuccess/sendFailure`；
  `getWorld` → `getLevel`；`hasPermissionLevel` → `hasPermission`
- `MutableComponent.styled` → `withStyle`；`Component.getContent` → `getContents`
- `MinecraftServer.isDedicated` → `isDedicatedServer`；`getSaveProperties` → `getWorldData`；
  `getWorlds` → `getAllLevels`；`isOnThread` → `isSameThread`；`getServerPort` → `getPort`
- `Minecraft.getCurrentServerEntry` → `getCurrentServer`；`mc.world` → `mc.level`；
  `mc.currentScreen` → `mc.screen`；`mc.inGameHud` → `mc.gui`
- `ServerData.isLocal` → `isLan`；`KeyMapping.wasPressed` → `consumeClick`
- `DisconnectedScreen.getNarratedTitle` → `getNarrationMessage`
- `ServerLevel.savingDisabled` → `noSave`；`ServerPlayer.networkHandler` → `connection`
- `IntegratedServer.getDefaultGameMode/openToLan` → `getDefaultGameType/publishServer`；
  `PlayerList.areCheatsAllowed` → `isAllowCheatsForAllPlayers`；`isRemote` 在 1.20.1 不存在

### 运行要求

- Minecraft 1.20.1、Fabric Loader ≥ 0.15.11、Fabric API 0.92.2+1.20.1、Java 17+
- 桌面端需 FolderRewind 1.11.0 + MineRewind 1.11.0，或 MineBackup 1.17.0

### 已知限制

源码级移植，尚未在 1.20.1 环境编译通过并实机验证。详见 README「已知限制」。
