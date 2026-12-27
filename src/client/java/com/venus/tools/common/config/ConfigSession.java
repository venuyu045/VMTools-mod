package com.venus.tools.common.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 统一设置页的编辑会话（管理草稿值、校验状态、搜索/仅已修改过滤与一键恢复默认）。
 *
 * <p>脱离 Minecraft UI 独立可单测。
 */
public final class ConfigSession {

    private final List<ConfigEntry<?>> entries;
    private final Map<String, Object> drafts = new LinkedHashMap<>();
    private final Map<String, Boolean> invalidFlags = new LinkedHashMap<>();

    public ConfigSession(List<ConfigEntry<?>> entries) {
        this.entries = entries == null ? List.of() : List.copyOf(entries);
        reloadFromTargets();
    }

    /** 从当前配置实例重新读取所有条目的草稿值。 */
    public void reloadFromTargets() {
        drafts.clear();
        invalidFlags.clear();
        for (ConfigEntry<?> entry : entries) {
            if (entry.type() == ConfigEntry.Type.ACTION_LINK) {
                continue;
            }
            drafts.put(entry.id(), entry.read());
            invalidFlags.put(entry.id(), false);
        }
    }

    /** 仅从底层配置对象重新读取指定分类的草稿值（用于从子面板返回时避免旧草稿覆盖）。 */
    public void reloadCategory(ConfigEntry.TabCategory category) {
        if (category == null) {
            return;
        }
        for (ConfigEntry<?> entry : entries) {
            if (entry.category() != category || entry.type() == ConfigEntry.Type.ACTION_LINK) {
                continue;
            }
            drafts.put(entry.id(), entry.read());
            invalidFlags.put(entry.id(), false);
        }
    }

    /** 检查指定分类是否存在尚未写回底层配置的草稿修改。 */
    @SuppressWarnings("unchecked")
    public <T> boolean hasUnsavedChangesInCategory(ConfigEntry.TabCategory category) {
        if (category == null) {
            return false;
        }
        for (ConfigEntry<?> raw : entries) {
            if (raw.category() != category || raw.type() == ConfigEntry.Type.ACTION_LINK) {
                continue;
            }
            ConfigEntry<T> entry = (ConfigEntry<T>) raw;
            if (!java.util.Objects.equals(getDraft(entry), entry.read())) {
                return true;
            }
        }
        return false;
    }

    /** 仅校验并写回指定分类的草稿值到对应底层配置对象。 */
    @SuppressWarnings("unchecked")
    public <T> boolean applyCategory(ConfigEntry.TabCategory category) {
        if (category == null) {
            return true;
        }
        for (ConfigEntry<?> raw : entries) {
            if (raw.category() != category || raw.type() == ConfigEntry.Type.ACTION_LINK) {
                continue;
            }
            ConfigEntry<T> entry = (ConfigEntry<T>) raw;
            if (!isValid(entry) || !entry.isValid(getDraft(entry))) {
                invalidFlags.put(entry.id(), true);
                return false;
            }
        }
        for (ConfigEntry<?> raw : entries) {
            if (raw.category() != category || raw.type() == ConfigEntry.Type.ACTION_LINK) {
                continue;
            }
            ConfigEntry<T> entry = (ConfigEntry<T>) raw;
            entry.write(getDraft(entry));
        }
        return true;
    }

    public List<ConfigEntry<?>> entries() {
        return entries;
    }

    @SuppressWarnings("unchecked")
    public <T> T getDraft(ConfigEntry<T> entry) {
        if (entry == null) {
            return null;
        }
        if (!drafts.containsKey(entry.id())) {
            return entry.defaultValue();
        }
        return (T) ConfigEntry.copyValue(drafts.get(entry.id()));
    }

    /** 更新某条目的草稿值，并同步记录校验结果。 */
    public <T> boolean setDraft(ConfigEntry<T> entry, T value) {
        if (entry == null || entry.type() == ConfigEntry.Type.ACTION_LINK) {
            return false;
        }
        boolean valid = entry.isValid(value);
        invalidFlags.put(entry.id(), !valid);
        drafts.put(entry.id(), ConfigEntry.copyValue(value));
        return valid;
    }

    /** 检查某条目在草稿中的值是否合法。 */
    public boolean isValid(ConfigEntry<?> entry) {
        return entry != null && !Boolean.TRUE.equals(invalidFlags.get(entry.id()));
    }

    /** 检查是否存在任意校验不通过的条目。 */
    public boolean hasInvalidEntries() {
        for (Boolean invalid : invalidFlags.values()) {
            if (Boolean.TRUE.equals(invalid)) {
                return true;
            }
        }
        return false;
    }

    /** 当前草稿值是否偏离默认值（控制每行 Reset 按钮高亮/可用状态）。 */
    @SuppressWarnings("unchecked")
    public <T> boolean isModifiedFromDefault(ConfigEntry<T> entry) {
        if (entry == null || entry.type() == ConfigEntry.Type.ACTION_LINK) {
            return false;
        }
        T current = getDraft(entry);
        return entry.isModifiedFromDefault(current);
    }

    /** 统计当前偏离默认值的配置项数量。 */
    public int modifiedCount() {
        int count = 0;
        for (ConfigEntry<?> entry : entries) {
            if (isModifiedFromDefault(entry)) {
                count++;
            }
        }
        return count;
    }

    /** 重置单条配置回默认值（仅改草稿）。 */
    public <T> void resetEntry(ConfigEntry<T> entry) {
        if (entry == null || entry.type() == ConfigEntry.Type.ACTION_LINK) {
            return;
        }
        drafts.put(entry.id(), entry.defaultValue());
        invalidFlags.put(entry.id(), false);
    }

    /** 全部恢复默认（仅改草稿，需点保存生效）。 */
    public void resetAllToDefaults() {
        for (ConfigEntry<?> entry : entries) {
            resetEntry(entry);
        }
    }

    /** 按标签页、搜索关键词与「仅显示已修改」过滤条目；搜索非空时跨全部标签页检索。 */
    public List<ConfigEntry<?>> filter(ConfigEntry.TabCategory activeTab, String query, boolean onlyModified) {
        String lowerQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        boolean crossTab = !lowerQuery.isEmpty();
        List<ConfigEntry<?>> out = new ArrayList<>();
        for (ConfigEntry<?> entry : entries) {
            if (!crossTab && activeTab != null && entry.category() != activeTab) {
                continue;
            }
            if (!entry.matchesQuery(lowerQuery)) {
                continue;
            }
            if (onlyModified && !isModifiedFromDefault(entry)) {
                continue;
            }
            out.add(entry);
        }
        return out;
    }

    /** 将所有校验通过的草稿值写回底层配置对象（两趟提交，避免校验失败导致部分写回脏状态）。 */
    @SuppressWarnings("unchecked")
    public <T> boolean applyAll() {
        if (hasInvalidEntries()) {
            return false;
        }
        // 第一趟：全量校验
        for (ConfigEntry<?> raw : entries) {
            if (raw.type() == ConfigEntry.Type.ACTION_LINK) {
                continue;
            }
            ConfigEntry<T> entry = (ConfigEntry<T>) raw;
            T value = getDraft(entry);
            if (!entry.isValid(value)) {
                invalidFlags.put(entry.id(), true);
                return false;
            }
        }
        // 第二趟：统一写回
        for (ConfigEntry<?> raw : entries) {
            if (raw.type() == ConfigEntry.Type.ACTION_LINK) {
                continue;
            }
            ConfigEntry<T> entry = (ConfigEntry<T>) raw;
            entry.write(getDraft(entry));
        }
        return true;
    }
}
