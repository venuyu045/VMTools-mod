# 模组 A（Mod A）i18n 键值登记

> 对应任务：t2lx2x「Mod衣柜与路径点移植」的 R4/R5 衣柜串号修复与外链（阶段1）。
> 按统筹约定，本任务**没有**直接改 `src/main/resources/assets/vmtools/lang/en_us.json` / `zh_cn.json`；
> 下面登记的全部键值请在合并时补入两个语言文件（同一批键值同时补 zh_cn / en_us）。

## 新增键（17 个）

| 键 | zh_cn | en_us |
|---|---|---|
| `vmfashion.gui.status.linked` | 已绑定 | Linked |
| `vmfashion.gui.status.unlinked` | 未绑定 | Not linked |
| `vmfashion.gui.status.not_loaded` | 未加载 | Not loaded |
| `vmfashion.gui.status.disabled` | 过滤关闭 | Filter off |
| `vmfashion.gui.button.refresh` | 刷新 | Refresh |
| `vmfashion.gui.button.wardrobe` | 我的衣柜 | Wardrobe |
| `vmfashion.gui.button.store` | 时装商店 | Store |
| `vmfashion.gui.button.bind` | 去绑定 | Link |
| `vmfashion.gui.empty.unlinked` | 请先绑定网站账号后在时装中心选择/收藏时装 | Please link your website account first, then choose/favorite cosmetics in the Fashion Center |
| `vmfashion.gui.empty.not_loaded` | 衣柜收藏加载失败，点「刷新」重试 | Wardrobe failed to load — click Refresh to retry |
| `vmfashion.gui.empty.disabled` | 「只显示衣柜收藏」已关闭，仅显示官方演示时装 | "Wardrobe only" is off — showing official demo cosmetics only |
| `vmfashion.gui.link.no_backend` | 未配置后端地址，无法打开时装中心 | No backend URL configured; cannot open the Fashion Center |
| `vmfashion.gui.link.blocked` | 链接地址不合法，已拒绝打开 | Blocked an invalid link URL |
| `vmfashion.gui.link.copy_fallback` | 无法打开浏览器，已把链接复制到剪贴板：%s | Could not open the browser. The link was copied to your clipboard: %s |
| `vmfashion.gui.refresh.unsupported` | 后端不支持衣柜收藏刷新 | This backend does not support wardrobe refresh |
| `vmfashion.gui.refresh.backoff` | 刷新过于频繁，请稍后再试 | Refreshing too often; please try again later |
| `vmfashion.gui.refresh.failed` | 刷新衣柜收藏失败：%s | Failed to refresh wardrobe: %s |

## 调整键（7 个，键名不变，仅改文案）

| 键 | zh_cn（新） | en_us（新） | zh_cn（旧） | en_us（旧） |
|---|---|---|---|---|
| `vmfashion.command.wardrobe.filter_off` |   过滤：§e只显示衣柜收藏已关闭（仅显示官方演示时装） |   Filter: §ewardrobe-only filter is off (official demo cosmetics only) |   过滤：§e显示本地全部时装（配置里关闭了「只显示衣柜收藏」） |   Filter: §eall local cosmetics (wardrobe-only filter disabled in config) |
| `vmfashion.command.wardrobe.filter_unlinked` |   过滤：§e未绑定网站账号（请先绑定网站账号后在时装中心选择/收藏时装） |   Filter: §eno website account linked (please link your website account first, then choose/favorite cosmetics in the Fashion Center) |   过滤：§e显示本地全部时装（未绑定网站账号） |   Filter: §eall local cosmetics (no website account linked) |
| `vmfashion.command.wardrobe.filter_unloaded` |   过滤：§e衣柜收藏未加载（可 /vmfashion wardrobe refresh 重试） |   Filter: §ewardrobe not loaded (run /vmfashion wardrobe refresh to retry) |   过滤：§e显示本地全部时装（衣柜收藏尚未加载） |   Filter: §eall local cosmetics (wardrobe not loaded yet) |
| `vmfashion.gui.source.disabled` | 开关关闭 · 已在配置里关闭「只显示衣柜收藏」 | Filter off · the wardrobe-only filter is disabled in config | 已在配置里关闭「只显示衣柜收藏」 | The wardrobe-only filter is disabled in config |
| `vmfashion.gui.source.not_loaded` | 加载失败可重试 · 衣柜收藏未加载，点「刷新」重试 | Load failed — click Refresh to retry · wardrobe not loaded | 衣柜收藏未加载 · 暂时显示本地全部时装 | Wardrobe not loaded yet · showing all local cosmetics for now |
| `vmfashion.gui.source.unlinked` | 未绑定 · 请先绑定网站账号后在时装中心选择/收藏时装 | Not linked · please link your website account first, then choose/favorite cosmetics in the Fashion Center | 未绑定网站账号 · 显示本地全部时装（网站「时装绑定」页绑定后只显示衣柜收藏） | No website account linked · showing all local cosmetics (bind on the website's Fashion Binding page to see only your wardrobe) |
| `vmfashion.gui.source.wardrobe` | 已绑定 · 衣柜收藏：%s 件（来自网站） | Linked · Wardrobe: %s item(s) (from website) | 衣柜收藏：%s 件（来自网站） | Wardrobe: %s item(s) (from website) |

## 使用位置

- `src/client/java/com/venus/tools/fashion/gui/WardrobeScreen.java`：`vmfashion.gui.status.*`（4）、`vmfashion.gui.button.*`（4）、`vmfashion.gui.empty.*`（3）、`vmfashion.gui.link.*`（3）、`vmfashion.gui.refresh.*`（3）
- 调整文案由 `WardrobeScreen.java`、`fashion/command/DiagExporter.java`、`fashion/sync/SyncService.java` 使用。

> 备注：新增键在 `WardrobeScreen.java` 中先以 `Component.translatable("…")` 引用（无中文兜底），
> 合并时把上表键值同时补入 `lang/zh_cn.json` 与 `lang/en_us.json` 即可正常显示。
