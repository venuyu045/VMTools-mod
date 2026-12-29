# MOD-B i18n 接入片段（lang/*.json）

> 本分支**未改** `src/main/resources/assets/vmtools/lang/zh_cn.json` / `en_us.json`（避免与并行任务冲突）。
> 新增界面目前用中文硬编码文案（与 v5.13.1 的 `TutorialSteps` 一致）。若合并时接入 i18n，按下面片段逐项贴上即可。

## 1. R11 颜色设置界面（`ColorSettingsScreen`）

`zh_cn.json`：

```json
{
  "vmtools.color_settings.title": "颜色设置（R11）",
  "vmtools.color_settings.header": "颜色设置（#RRGGBB / #AARRGGBB，留空=默认色）",
  "vmtools.color_settings.reset_all": "恢复全部默认色",
  "vmtools.color_settings.done": "完成",
  "vmtools.color_settings.hint_tail": "其余颜色键：config.json 的 colors 块 / ColorSettings.SYNC_KEYS",
  "vmtools.color_settings.default_prefix": "默认 ",
  "vmtools.color_settings.row.ping_default": "标点总色回退",
  "vmtools.color_settings.row.ping_kind_danger": "标点·危险类型色",
  "vmtools.color_settings.row.ping_marker_text": "标点·文字颜色",
  "vmtools.color_settings.row.ping_marker_backdrop": "标点·文字底衬",
  "vmtools.color_settings.row.ping_marker_name": "标点·玩家名",
  "vmtools.color_settings.row.ping_edge_text": "边缘箭头·文字",
  "vmtools.color_settings.row.ping_edge_backdrop": "边缘箭头·文字底衬",
  "vmtools.color_settings.row.ping_status_pending": "状态角标·待认证",
  "vmtools.color_settings.row.world_highlight_line": "方块透视·轮廓线",
  "vmtools.color_settings.row.dropped_item": "掉落物透视色",
  "vmtools.color_settings.row.boat": "船透视色",
  "vmtools.color_settings.row.minecart": "矿车透视色",
  "vmtools.color_settings.row.waypoint_red": "路径点·红色"
}
```

`en_us.json`：

```json
{
  "vmtools.color_settings.title": "Color Settings (R11)",
  "vmtools.color_settings.header": "Colors (#RRGGBB / #AARRGGBB, blank = default)",
  "vmtools.color_settings.reset_all": "Reset all colors",
  "vmtools.color_settings.done": "Done",
  "vmtools.color_settings.hint_tail": "Other keys: colors block in config.json / ColorSettings.SYNC_KEYS",
  "vmtools.color_settings.default_prefix": "Default ",
  "vmtools.color_settings.row.ping_default": "Ping default color",
  "vmtools.color_settings.row.ping_kind_danger": "Ping · danger type",
  "vmtools.color_settings.row.ping_marker_text": "Ping · label text",
  "vmtools.color_settings.row.ping_marker_backdrop": "Ping · label backdrop",
  "vmtools.color_settings.row.ping_marker_name": "Ping · player name",
  "vmtools.color_settings.row.ping_edge_text": "Edge arrow · text",
  "vmtools.color_settings.row.ping_edge_backdrop": "Edge arrow · text backdrop",
  "vmtools.color_settings.row.ping_status_pending": "Status badge · pending",
  "vmtools.color_settings.row.world_highlight_line": "Block highlight · outline",
  "vmtools.color_settings.row.dropped_item": "Dropped item highlight color",
  "vmtools.color_settings.row.boat": "Boat highlight color",
  "vmtools.color_settings.row.minecart": "Minecart highlight color",
  "vmtools.color_settings.row.waypoint_red": "Waypoint · red"
}
```

## 2. R10 设置同步界面（`SettingsSyncScreen`）

`zh_cn.json`：

```json
{
  "vmtools.settings_sync.title": "设置同步（R10）",
  "vmtools.settings_sync.header": "设置同步（多设备）",
  "vmtools.settings_sync.upload": "立即上传",
  "vmtools.settings_sync.pull": "立即拉取",
  "vmtools.settings_sync.restore": "恢复上次备份",
  "vmtools.settings_sync.auto_on": "自动同步：开",
  "vmtools.settings_sync.auto_off": "自动同步：关",
  "vmtools.settings_sync.conflict_accept_cloud": "拉取云端",
  "vmtools.settings_sync.conflict_keep_local": "上传本地",
  "vmtools.settings_sync.conflict_merge": "字段合并",
  "vmtools.settings_sync.version": "已同步版本：v%s",
  "vmtools.settings_sync.last_success": "上次成功：%s",
  "vmtools.settings_sync.never": "从未",
  "vmtools.settings_sync.status_prefix": "状态：%s",
  "vmtools.settings_sync.tip": "提示：先把设置改成你要的，再点「立即上传」；新设备点「立即拉取」。",
  "vmtools.settings_sync.auto_tooltip": "自动同步：本地设置改动后约 3 秒自动上传（防抖合并）。关掉后只能手动上传/拉取。"
}
```

`en_us.json`：

```json
{
  "vmtools.settings_sync.title": "Settings Sync (R10)",
  "vmtools.settings_sync.header": "Settings Sync (multi-device)",
  "vmtools.settings_sync.upload": "Upload now",
  "vmtools.settings_sync.pull": "Pull now",
  "vmtools.settings_sync.restore": "Restore last backup",
  "vmtools.settings_sync.auto_on": "Auto sync: ON",
  "vmtools.settings_sync.auto_off": "Auto sync: OFF",
  "vmtools.settings_sync.conflict_accept_cloud": "Take cloud",
  "vmtools.settings_sync.conflict_keep_local": "Keep local",
  "vmtools.settings_sync.conflict_merge": "Merge fields",
  "vmtools.settings_sync.version": "Synced version: v%s",
  "vmtools.settings_sync.last_success": "Last success: %s",
  "vmtools.settings_sync.never": "never",
  "vmtools.settings_sync.status_prefix": "Status: %s",
  "vmtools.settings_sync.tip": "Set what you want, then Upload; on a new device press Pull.",
  "vmtools.settings_sync.auto_tooltip": "Auto sync: uploads ~3s after local changes (debounced). Turn off for manual only."
}
```

## 3. R2 新手指引

`TutorialSteps` 与 v5.13.1 现有教程一样直接用中文硬编码（`TutorialScreen` 也用中文），**无需新增 lang key**；
若要做英文版需整体抽 `Component.translatable`，不在本次范围。

## 4. 接入方法（合并时）

把上面 JSON 的条目并入对应语言文件即可（键按字典序放：`vmtools.*` 段）。
当前代码里的中文硬编码位置：`ColorSettingsScreen` 的 `Component.literal(...)`、`SettingsSyncScreen` 的
`Component.literal(...)` / 状态文案、`TutorialSteps.buildSteps(...)` 的 `TutorialStep` 文本。
不接 i18n 也能编译运行，无功能影响。
