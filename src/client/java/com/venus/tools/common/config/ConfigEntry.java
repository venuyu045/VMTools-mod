package com.venus.tools.common.config;

import com.venus.tools.common.keybind.ModKeybind;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 声明式统一配置条目描述模型（仿 malilib {@code IConfigBase} 架构）。
 *
 * <p>纯 Java 实现（不直接引用 Minecraft GUI 类），便于脱离游戏环境进行完整的单元测试。
 *
 * @param <T> 配置值类型
 */
public final class ConfigEntry<T> {

    /** 控件类型。 */
    public enum Type {
        BOOLEAN,
        INTEGER_SLIDER,
        FLOAT_SLIDER,
        STRING,
        ENUM_CYCLE,
        STRING_LIST,
        KEYBIND,
        ACTION_LINK
    }

    /** 统一设置页顶部标签分类。 */
    public enum TabCategory {
        GENERAL("general", "通用与外观", "vmtools.config.tab.general"),
        KEYBINDS("keybinds", "按键绑定", "vmtools.config.tab.keybinds"),
        WAYPOINT("waypoint", "路径点与传送", "vmtools.config.tab.waypoint"),
        PING("ping", "标点与高亮", "vmtools.config.tab.ping"),
        FASHION("fashion", "时装与同步", "vmtools.config.tab.fashion"),
        TECHNICAL("technical", "生电辅助", "vmtools.config.tab.technical"),
        ESCAPE("escape", "自动逃逸", "vmtools.config.tab.escape"),
        TAB_EMOTE("tab_emote", "Tab 与表情", "vmtools.config.tab.tab_emote");

        private final String id;
        private final String defaultTitle;
        private final String translationKey;

        TabCategory(String id, String defaultTitle, String translationKey) {
            this.id = id;
            this.defaultTitle = defaultTitle;
            this.translationKey = translationKey;
        }

        public String id() {
            return id;
        }

        public String defaultTitle() {
            return defaultTitle;
        }

        public String translationKey() {
            return translationKey;
        }
    }

    private final String id;
    private final TabCategory category;
    private final Type type;
    private final String label;
    private final String tooltip;
    private final T defaultValue;
    private final Supplier<T> getter;
    private final Consumer<T> setter;
    private final Predicate<T> validator;

    private final double min;
    private final double max;
    private final double step;
    private final int decimals;
    private final String unit;
    private final int maxLength;

    private final Function<T, T> cycler;
    private final Function<T, String> formatter;
    private final Runnable action;

    private ConfigEntry(Builder<T> b) {
        this.id = Objects.requireNonNull(b.id, "id");
        this.category = Objects.requireNonNull(b.category, "category");
        this.type = Objects.requireNonNull(b.type, "type");
        this.label = b.label == null ? b.id : b.label;
        this.tooltip = b.tooltip == null ? "" : b.tooltip;
        this.defaultValue = b.defaultValue;
        this.getter = b.getter;
        this.setter = b.setter;
        this.validator = b.validator == null ? v -> true : b.validator;
        this.min = b.min;
        this.max = b.max;
        this.step = b.step;
        this.decimals = b.decimals;
        this.unit = b.unit == null ? "" : b.unit;
        this.maxLength = b.maxLength;
        this.cycler = b.cycler;
        this.formatter = b.formatter;
        this.action = b.action;
    }

    public String id() {
        return id;
    }

    public TabCategory category() {
        return category;
    }

    public Type type() {
        return type;
    }

    public String label() {
        return label;
    }

    public String tooltip() {
        return tooltip;
    }

    public T defaultValue() {
        return copyValue(defaultValue);
    }

    public double min() {
        return min;
    }

    public double max() {
        return max;
    }

    public double step() {
        return step;
    }

    public int decimals() {
        return decimals;
    }

    public String unit() {
        return unit;
    }

    public int maxLength() {
        return maxLength;
    }

    /** 读取底层配置当前值。 */
    public T read() {
        return getter == null ? defaultValue() : copyValue(getter.get());
    }

    /** 将有效值写回底层配置。 */
    public void write(T value) {
        if (setter != null && isValid(value)) {
            setter.accept(copyValue(value));
        }
    }

    /** 校验给定值是否合法。 */
    public boolean isValid(T value) {
        return validator.test(value);
    }

    /** 检查当前草稿值是否与默认值不同（动作链接永远返回 {@code false}）。 */
    public boolean isModifiedFromDefault(T currentValue) {
        if (type == Type.ACTION_LINK) {
            return false;
        }
        if (currentValue instanceof Float f && defaultValue instanceof Float df) {
            return !Float.isFinite(f) || Math.abs(f - df) > 1e-4f;
        }
        if (currentValue instanceof Double d && defaultValue instanceof Double dd) {
            return !Double.isFinite(d) || Math.abs(d - dd) > 1e-5d;
        }
        return !Objects.equals(currentValue, defaultValue);
    }

    /** 计算下一个循环枚举值。 */
    public T nextEnum(T currentValue) {
        if (cycler != null) {
            return cycler.apply(currentValue);
        }
        return currentValue;
    }

    /** 格式化显示文本。 */
    public String formatValue(T value) {
        if (formatter != null) {
            return formatter.apply(value);
        }
        return value == null ? "" : String.valueOf(value);
    }

    /** 执行动作链接回调。 */
    public void triggerAction() {
        if (action != null) {
            action.run();
        }
    }

    /** 搜索匹配判断（按名称、说明、标签分类名匹配）。 */
    public boolean matchesQuery(String lowerQuery) {
        if (lowerQuery == null || lowerQuery.isEmpty()) {
            return true;
        }
        return label.toLowerCase(Locale.ROOT).contains(lowerQuery)
                || tooltip.toLowerCase(Locale.ROOT).contains(lowerQuery)
                || category.defaultTitle().toLowerCase(Locale.ROOT).contains(lowerQuery)
                || id.toLowerCase(Locale.ROOT).contains(lowerQuery);
    }

    @SuppressWarnings("unchecked")
    public static <V> V copyValue(V value) {
        if (value instanceof List<?> list) {
            return (V) new ArrayList<>(list);
        }
        return value;
    }

    // ==================== 便捷工厂 ====================

    public static ConfigEntry<Boolean> boolEntry(String id, TabCategory cat, String label, String tooltip,
                                                 boolean def, Supplier<Boolean> getter, Consumer<Boolean> setter) {
        return new Builder<Boolean>(id, cat, Type.BOOLEAN)
                .label(label).tooltip(tooltip).defaultValue(def).getter(getter).setter(setter).build();
    }

    public static ConfigEntry<Integer> intSlider(String id, TabCategory cat, String label, String tooltip,
                                                 int def, int min, int max, int step, String unit,
                                                 Supplier<Integer> getter, Consumer<Integer> setter) {
        return new Builder<Integer>(id, cat, Type.INTEGER_SLIDER)
                .label(label).tooltip(tooltip).defaultValue(def)
                .range(min, max, step, 0, unit)
                .getter(getter).setter(setter)
                .validator(v -> v != null && v >= min && v <= max)
                .build();
    }

    public static ConfigEntry<Float> floatSlider(String id, TabCategory cat, String label, String tooltip,
                                                 float def, float min, float max, float step, int decimals, String unit,
                                                 Supplier<Float> getter, Consumer<Float> setter) {
        return new Builder<Float>(id, cat, Type.FLOAT_SLIDER)
                .label(label).tooltip(tooltip).defaultValue(def)
                .range(min, max, step, decimals, unit)
                .getter(getter).setter(setter)
                .validator(v -> v != null && Float.isFinite(v) && v >= min && v <= max)
                .build();
    }

    public static ConfigEntry<String> stringEntry(String id, TabCategory cat, String label, String tooltip,
                                                  String def, int maxLength, Predicate<String> validator,
                                                  Supplier<String> getter, Consumer<String> setter) {
        return new Builder<String>(id, cat, Type.STRING)
                .label(label).tooltip(tooltip).defaultValue(def)
                .maxLength(maxLength)
                .validator(validator)
                .getter(getter).setter(setter)
                .build();
    }

    public static <E> ConfigEntry<E> enumCycle(String id, TabCategory cat, String label, String tooltip,
                                               E def, Supplier<E> getter, Consumer<E> setter,
                                               Function<E, E> cycler, Function<E, String> formatter) {
        return new Builder<E>(id, cat, Type.ENUM_CYCLE)
                .label(label).tooltip(tooltip).defaultValue(def)
                .getter(getter).setter(setter)
                .cycler(cycler).formatter(formatter)
                .build();
    }

    public static ConfigEntry<List<String>> stringList(String id, TabCategory cat, String label, String tooltip,
                                                       List<String> def, Supplier<List<String>> getter,
                                                       Consumer<List<String>> setter) {
        return new Builder<List<String>>(id, cat, Type.STRING_LIST)
                .label(label).tooltip(tooltip).defaultValue(def)
                .getter(getter).setter(setter)
                .validator(Objects::nonNull)
                .build();
    }

    public static ConfigEntry<String> keybindEntry(String id, TabCategory cat, String label, String tooltip,
                                                   String def, Supplier<String> getter, Consumer<String> setter) {
        return new Builder<String>(id, cat, Type.KEYBIND)
                .label(label).tooltip(tooltip).defaultValue(ModKeybind.normalize(def))
                .getter(getter).setter(setter)
                .validator(ModKeybind::isValid)
                .formatter(ModKeybind::formatDisplay)
                .build();
    }

    public static ConfigEntry<Void> actionLink(String id, TabCategory cat, String label, String tooltip,
                                               String buttonText, Runnable action) {
        return new Builder<Void>(id, cat, Type.ACTION_LINK)
                .label(label).tooltip(tooltip)
                .formatter(ignored -> buttonText)
                .action(action)
                .build();
    }

    public static final class Builder<T> {
        private final String id;
        private final TabCategory category;
        private final Type type;
        private String label;
        private String tooltip;
        private T defaultValue;
        private Supplier<T> getter;
        private Consumer<T> setter;
        private Predicate<T> validator;
        private double min;
        private double max = 100;
        private double step = 1;
        private int decimals;
        private String unit = "";
        private int maxLength = 256;
        private Function<T, T> cycler;
        private Function<T, String> formatter;
        private Runnable action;

        private Builder(String id, TabCategory category, Type type) {
            this.id = id;
            this.category = category;
            this.type = type;
        }

        public Builder<T> label(String label) {
            this.label = label;
            return this;
        }

        public Builder<T> tooltip(String tooltip) {
            this.tooltip = tooltip;
            return this;
        }

        public Builder<T> defaultValue(T defaultValue) {
            this.defaultValue = defaultValue;
            return this;
        }

        public Builder<T> getter(Supplier<T> getter) {
            this.getter = getter;
            return this;
        }

        public Builder<T> setter(Consumer<T> setter) {
            this.setter = setter;
            return this;
        }

        public Builder<T> validator(Predicate<T> validator) {
            this.validator = validator;
            return this;
        }

        public Builder<T> range(double min, double max, double step, int decimals, String unit) {
            this.min = min;
            this.max = max;
            this.step = step;
            this.decimals = decimals;
            this.unit = unit;
            return this;
        }

        public Builder<T> maxLength(int maxLength) {
            this.maxLength = Math.max(1, maxLength);
            return this;
        }

        public Builder<T> cycler(Function<T, T> cycler) {
            this.cycler = cycler;
            return this;
        }

        public Builder<T> formatter(Function<T, String> formatter) {
            this.formatter = formatter;
            return this;
        }

        public Builder<T> action(Runnable action) {
            this.action = action;
            return this;
        }

        public ConfigEntry<T> build() {
            return new ConfigEntry<>(this);
        }
    }
}
