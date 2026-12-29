# R10 设置多设备同步 —— SettingsSyncPolicy 白名单 / 黑名单（v5.13.1 适配版）

> 代码：`src/client/java/com/venus/tools/common/sync/SettingsSyncPolicy.java`
> 测试：`src/test/java/com/venus/tools/common/sync/SettingsSyncPolicyTest.java`

## 规则

- **默认拒绝（fail-closed）**：只有 `SYNC_WHITELIST` 里逐字相等的 JSON path 才进 payload。
- `SYNC_BLACKLIST` 另行点名设备相关 / 敏感词；`isAllowedKey(path)` = 白名单命中 && !黑名单命中。
- `collectWhitelisted(ToolsConfig)` 只按白名单叶子采集（不会整份 config.json 上传）。

## SYNC_WHITELIST（79 = 36 颜色键 + 43 其它）

### 颜色键（`ColorSettings.SYNC_KEYS`，逐项）

```
colors.ping.default
colors.ping.kind.default
colors.ping.kind.danger
colors.ping.kind.item
colors.ping.kind.go
colors.ping.kind.help
colors.ping.marker.text
colors.ping.marker.backdrop
colors.ping.marker.name
colors.ping.marker.badgeBg
colors.ping.marker.core
colors.ping.marker.muted
colors.ping.marker.previewBackdrop
colors.ping.marker.previewHint
colors.ping.edge.text
colors.ping.edge.backdrop
colors.ping.status.backdrop
colors.ping.status.pending
colors.ping.status.warning
colors.ping.status.muted
colors.worldHighlight.line
colors.worldHighlight.fill
colors.redstone.active
colors.redstone.inactive
colors.waypoint.red
colors.waypoint.orange
colors.waypoint.yellow
colors.waypoint.green
colors.waypoint.cyan
colors.waypoint.blue
colors.waypoint.purple
colors.waypoint.white
colors.waypoint.gray
technical.droppedItemColorHex
technical.boatColorHex
technical.minecartColorHex
```

### 其它常用显示 / 开关（v5.13.1 补齐）

```
common.toastEnabled
common.animationDuration
common.uiTheme
common.customSkinEnabled
common.enhancedTabEnabled
common.tabGroupBots
common.tabShowAfkStatus
common.tabPrefixMode
common.emotesEnabled
common.emoteDurationMs
common.emoteMaxDistance
common.emoteWheelRadius
waypoint.autoConfirmTeleport
waypoint.freezeEnabled
fashion.enabled
fashion.renderOtherPlayers
fashion.wardrobeFilterEnabled
ping.enabled
ping.showOwnPings
ping.showOthersPings
ping.showDistance
ping.showPlayerNames
ping.playSound
ping.soundVolume
ping.maxIconDistance
ping.pingTtlSeconds
ping.showEdgeIndicator
ping.showStatus
ping.degradeToLocal
ping.showEntityIcons
ping.trackEntities
ping.highlightTargets
ping.entityBoxFallback
ping.skipDecorativeFoliage
technical.droppedItemHighlightEnabled
technical.highlightDroppedItems
technical.highlightBoats
technical.highlightMinecarts
technical.highlightRenderMode
technical.noEntityPush
technical.noFluidPush
technical.droppedItemFillAlpha
technical.droppedItemBoxSize
```

## SYNC_BLACKLIST（62 条，绝不发送）

### 配置文件实际路径

```
common.uiScale
waypoint.confirmCommand
waypoint.confirmDelay
fashion.apiBaseUrl
fashion.authServer
fashion.renderDistance
fashion.scale
fashion.refreshIntervalSeconds
fashion.maxPackCacheMb
fashion.syncEnabled
fashion.downloadServerPacks
ping.apiBaseUrl
ping.pollTimeoutSeconds
ping.debugLogging
common.tutorialCompleted
common.tutorialVersion
common.tabPresencePollSeconds
ping.markerScalePercent
technical.droppedItemMaxDistance
technical.droppedItemMaxCount
technical.customCommands
waypoint.quickTeleportCommand
waypoint.enderchestCommand
```

### 通用敏感词（任意层级，大小写/下划线/连字符不敏感）

```
keybinds  token  session  accessToken  refreshToken  password  secret  apiKey  apiBaseUrl  api_base_url  api_base  api_url  authServer  deviceCode  device_code  userCode  user_code  cachePath  cache_path  cacheDir  window  windowWidth  windowHeight  windowSize  vram  renderDistance  render_distance  scale  uiScale  refreshIntervalSeconds  maxPackCacheMb  fps  maxFps  tickRate  tickInterval  performance  keybind  keyBinding  keyBind
```

## 其它相关纯函数（SettingsSyncService）

- `buildEndpoint(apiBaseUrl)`：`https://host/api/fashion` → `https://host/api/mod/settings`（不写死域名）。
- `onBindCompleted(local, cloud)`：云端 version>0 + 本地默认 → `PULL_CLOUD`；云端空 + 本地改过 → `UPLOAD_LOCAL`；两边都改 → `MERGE`；一致 → `NO_ACTION`。
- `parseConflict(...)` / `handleConflict(local, latest, choice)`：409 → `KEEP_LOCAL` / `ACCEPT_CLOUD` / `MERGE_FIELDS`。
- `SettingsSyncDebouncer.DEFAULT_DELAY_MS = 3000`（3s 防抖，多次变更合并为一次）。
- 本地状态：`config/toolsmod/settings_sync.json`（`lastSyncedSettings` = 「恢复上次备份」快照；autoSync 开关）。
- 新手指引进度（`common.tutorialCompleted` / `common.tutorialVersion`）不在同步白名单（本地持久化）。
- v5.13.1 补入白名单的常用显示/开关：`common.uiTheme`（= 用户说的 common.theme）、增强 Tab/表情设置、`ping.showEntityIcons` 等、`technical.highlight*` 开关与 `highlightRenderMode`、`technical.droppedItemFillAlpha` / `droppedItemBoxSize`。
- v5.13.1 黑名单新增：`technical.droppedItemMaxDistance` / `droppedItemMaxCount` / `customCommands`、`common.tutorialCompleted` / `tutorialVersion` / `tabPresencePollSeconds`、`ping.markerScalePercent`、`waypoint.quickTeleportCommand` / `enderchestCommand`、`keybinds`。
