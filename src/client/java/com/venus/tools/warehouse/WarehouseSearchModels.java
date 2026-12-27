package com.venus.tools.warehouse;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.venus.tools.common.util.FuzzyMatcher;

import java.util.ArrayList;
import java.util.List;

/**
 * 仓库物品搜索的数据模型、JSON 解析与客户端模糊排序（纯 Java，无 Minecraft 依赖，便于单测）。
 *
 * <p>契约对应 {@code vmtools-next} 的 {@code GET /api/warehouses/items/search?q=...&limit=...}。
 */
public final class WarehouseSearchModels {

    public record ContainerLoc(int x, int y, int z, int count, String updatedAt, String source) {
        public ContainerLoc(int x, int y, int z, int count) {
            this(x, y, z, count, "", "scan");
        }

        public String coordText() {
            return x + ", " + y + ", " + z;
        }

        /** 返回简短的数据时效文案（例如 {@code 刚刚} / {@code 3m前} / {@code 2h前}），无时间戳则返回空串。 */
        public String freshnessLabel() {
            if (updatedAt == null || updatedAt.isBlank()) {
                return "";
            }
            try {
                java.time.Instant ts = parseInstantSafe(updatedAt.trim());
                if (ts == null) {
                    return "";
                }
                long secs = Math.max(0L, java.time.Duration.between(ts, java.time.Instant.now()).getSeconds());
                if (secs < 60) {
                    return "刚刚";
                }
                if (secs < 3600) {
                    return (secs / 60) + "m前";
                }
                if (secs < 86400) {
                    return (secs / 3600) + "h前";
                }
                return (secs / 86400) + "d前";
            } catch (Throwable ignored) {
                return "";
            }
        }

        private static java.time.Instant parseInstantSafe(String iso) {
            try {
                return java.time.Instant.parse(iso);
            } catch (Throwable ignored) {
            }
            try {
                return java.time.OffsetDateTime.parse(iso).toInstant();
            } catch (Throwable ignored) {
            }
            try {
                return java.time.LocalDateTime.parse(iso).toInstant(java.time.ZoneOffset.UTC);
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    public record WarehouseEntry(String warehouseId, String warehouseName, int count, List<ContainerLoc> containers) {
    }

    public record ItemResult(
            String itemId,
            String displayName,
            String itemNameZh,
            int totalCount,
            List<WarehouseEntry> warehouses
    ) {
        /** 界面首选名称：优先中文名，否则英文展示名，最后 item_id。 */
        public String preferredName() {
            if (itemNameZh != null && !itemNameZh.isBlank()) {
                return itemNameZh;
            }
            if (displayName != null && !displayName.isBlank()) {
                return displayName;
            }
            return itemId == null ? "" : itemId;
        }

        public String secondaryLabel() {
            String pref = preferredName();
            if (itemId != null && !itemId.isBlank() && !itemId.equalsIgnoreCase(pref)) {
                return itemId;
            }
            if (displayName != null && !displayName.isBlank() && !displayName.equalsIgnoreCase(pref)) {
                return displayName;
            }
            return "";
        }
    }

    public record SearchResponse(List<ItemResult> items, int total, boolean usedAnchorFallback) {
    }

    private WarehouseSearchModels() {
    }

    /** 防御式解析后端返回的 {@code ItemSearchPage} JSON（坏条目单条跳过，不炸整批）。 */
    public static List<ItemResult> parseItems(JsonObject root) {
        if (root == null || !root.has("items") || !root.get("items").isJsonArray()) {
            return List.of();
        }
        JsonArray arr = root.getAsJsonArray("items");
        List<ItemResult> out = new ArrayList<>(arr.size());
        for (JsonElement elem : arr) {
            if (!elem.isJsonObject()) {
                continue;
            }
            JsonObject obj = elem.getAsJsonObject();
            String itemId = getString(obj, "item_id");
            String displayName = getString(obj, "display_name");
            String itemNameZh = getString(obj, "item_name_zh");
            int totalCount = getInt(obj, "total_count", 0);
            if (itemId.isEmpty() && displayName.isEmpty() && itemNameZh.isEmpty()) {
                continue;
            }
            List<WarehouseEntry> warehouses = new ArrayList<>();
            if (obj.has("warehouses") && obj.get("warehouses").isJsonArray()) {
                for (JsonElement wElem : obj.getAsJsonArray("warehouses")) {
                    if (!wElem.isJsonObject()) {
                        continue;
                    }
                    JsonObject wObj = wElem.getAsJsonObject();
                    String whId = getString(wObj, "warehouse_id");
                    String whName = getString(wObj, "warehouse_name");
                    if (whName.isEmpty()) {
                        whName = whId.isEmpty() ? "未命名仓库" : whId.substring(0, Math.min(8, whId.length()));
                    }
                    int whCount = getInt(wObj, "count", 0);
                    List<ContainerLoc> containers = new ArrayList<>();
                    if (wObj.has("containers") && wObj.get("containers").isJsonArray()) {
                        for (JsonElement cElem : wObj.getAsJsonArray("containers")) {
                            if (!cElem.isJsonObject()) {
                                continue;
                            }
                            JsonObject cObj = cElem.getAsJsonObject();
                            if (!cObj.has("x") || !cObj.has("y") || !cObj.has("z")) {
                                continue;
                            }
                            containers.add(new ContainerLoc(
                                    getInt(cObj, "x", 0),
                                    getInt(cObj, "y", 0),
                                    getInt(cObj, "z", 0),
                                    getInt(cObj, "count", 0),
                                    getString(cObj, "updated_at"),
                                    getString(cObj, "source")));
                        }
                    }
                    warehouses.add(new WarehouseEntry(whId, whName, whCount, containers));
                }
            }
            out.add(new ItemResult(itemId, displayName, itemNameZh, totalCount, warehouses));
        }
        return out;
    }

    /** 使用 {@link FuzzyMatcher} 对候选物品做模糊过滤与相关度+储量排序。 */
    public static List<ItemResult> filterAndRank(List<ItemResult> candidates, String query) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        String q = FuzzyMatcher.normalize(query);
        if (q.isEmpty()) {
            return new ArrayList<>(candidates);
        }
        record Scored(ItemResult item, int score) {
        }
        List<Scored> scored = new ArrayList<>();
        for (ItemResult item : candidates) {
            String path = stripNamespace(item.itemId());
            String normPath = path.replace('_', ' ');
            int s = FuzzyMatcher.matchAny(q, item.itemNameZh(), item.displayName(), normPath, path, item.itemId());
            if (s >= 0) {
                scored.add(new Scored(item, s));
            }
        }
        scored.sort((a, b) -> {
            int cmp = Integer.compare(b.score(), a.score());
            if (cmp != 0) {
                return cmp;
            }
            return Integer.compare(b.item().totalCount(), a.item().totalCount());
        });
        List<ItemResult> out = new ArrayList<>(scored.size());
        for (Scored s : scored) {
            out.add(s.item());
        }
        return out;
    }

    private static String stripNamespace(String itemId) {
        if (itemId == null) {
            return "";
        }
        int idx = itemId.indexOf(':');
        return idx >= 0 ? itemId.substring(idx + 1) : itemId;
    }

    private static String getString(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return "";
        }
        try {
            return obj.get(key).getAsString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static int getInt(JsonObject obj, String key, int fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return fallback;
        }
        try {
            return obj.get(key).getAsInt();
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}
