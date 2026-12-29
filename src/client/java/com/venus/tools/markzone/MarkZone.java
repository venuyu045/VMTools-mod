package com.venus.tools.markzone;

/**
 * 标记区数据模型（单机标记区 / 合作房间补充字段共用）。
 *
 * <p>字段命名与 {@code config/toolsmod/markzones_single.json} 的落盘格式直接对应，
 * 由 Gson 直接序列化 / 反序列化。单机标记区的 {@code roomId} 与 {@code ownerUserId}
 * 恒为空串；合作房间的标记区（来自 {@code CoopZone} 的转换）才会填这两个字段。
 *
 * <p>几何语义：
 * <ul>
 *   <li>{@link MarkZoneScopeMode#BOX}：{@code pos1} 与 {@code pos2} 两个角点围成的
 *       轴对齐长方体（坐标按方块坐标理解，含两端）；</li>
 *   <li>{@link MarkZoneScopeMode#RADIUS}：以 {@code pos1}（方块坐标）为球心、
 *       {@code radius} 为半径的球体。</li>
 * </ul>
 * 两个模式都支持 {@link #contains(int, int, int)} 判定，供“勾选”与渲染使用。
 *
 * <p>这个类不引用任何 Minecraft 类，单测可直接构造。
 */
public final class MarkZone {

    /** 默认维度（MC 主世界）。 */
    public static final String DEFAULT_DIMENSION = "minecraft:overworld";

    /** 默认颜色（不透明琥珀橙，0xAARRGGBB，高 8 位必须显式 0xFF）。 */
    public static final int DEFAULT_COLOR = 0xFFFFAA00;

    /** 默认半径（格）。 */
    public static final int DEFAULT_RADIUS = 16;

    // ==================== 基础字段 ====================

    private String id = "";
    private String name = "";
    private String dimension = DEFAULT_DIMENSION;
    private MarkZoneScopeMode scopeMode = MarkZoneScopeMode.BOX;

    // 两个角点（BOX 模式两者都用；RADIUS 模式只用 pos1 当球心）
    private int pos1X = 0;
    private int pos1Y = 64;
    private int pos1Z = 0;
    private int pos2X = 0;
    private int pos2Y = 64;
    private int pos2Z = 0;

    /** RADIUS 模式的半径（格）。 */
    private int radius = DEFAULT_RADIUS;

    /** 颜色，0xAARRGGBB（高 8 位 Alpha 必须为 0xFF 才有不透明外观）。 */
    private int color = DEFAULT_COLOR;

    /** 是否启用（单机 mark 区可单独停用；合作区始终视为启用）。 */
    private boolean enabled = true;

    /** 创建 / 最后修改时间（epoch 毫秒，仅本地用）。 */
    private long createdAt = 0L;
    private long updatedAt = 0L;

    // ==================== 合作房间字段（单机恒为空串） ====================

    private String roomId = "";
    private String ownerUserId = "";

    public MarkZone() {
    }

    public MarkZone(String name) {
        this.name = name == null ? "" : name;
    }

    /** 深拷贝（更新草稿 / 快照序列化时防止共享可变对象）。 */
    public MarkZone copy() {
        MarkZone zone = new MarkZone();
        zone.id = this.id;
        zone.name = this.name;
        zone.dimension = this.dimension;
        zone.scopeMode = this.scopeMode;
        zone.pos1X = this.pos1X;
        zone.pos1Y = this.pos1Y;
        zone.pos1Z = this.pos1Z;
        zone.pos2X = this.pos2X;
        zone.pos2Y = this.pos2Y;
        zone.pos2Z = this.pos2Z;
        zone.radius = this.radius;
        zone.color = this.color;
        zone.enabled = this.enabled;
        zone.createdAt = this.createdAt;
        zone.updatedAt = this.updatedAt;
        zone.roomId = this.roomId;
        zone.ownerUserId = this.ownerUserId;
        return zone;
    }

    // ==================== 几何 ====================

    public int minX() {
        return Math.min(pos1X, pos2X);
    }

    public int maxX() {
        return Math.max(pos1X, pos2X);
    }

    public int minY() {
        return Math.min(pos1Y, pos2Y);
    }

    public int maxY() {
        return Math.max(pos1Y, pos2Y);
    }

    public int minZ() {
        return Math.min(pos1Z, pos2Z);
    }

    public int maxZ() {
        return Math.max(pos1Z, pos2Z);
    }

    /** 范围中心 X（BOX 取中点；RADIUS 就是球心 pos1X）。 */
    public double centerX() {
        return scopeMode == MarkZoneScopeMode.RADIUS ? pos1X + 0.5d : (minX() + maxX() + 1) * 0.5d;
    }

    public double centerY() {
        return scopeMode == MarkZoneScopeMode.RADIUS ? pos1Y + 0.5d : (minY() + maxY() + 1) * 0.5d;
    }

    public double centerZ() {
        return scopeMode == MarkZoneScopeMode.RADIUS ? pos1Z + 0.5d : (minZ() + maxZ() + 1) * 0.5d;
    }

    /**
     * 该方块坐标是否落在标记区内。
     *
     * <p>BOX 用含端点的 AABB 判定；RADIUS 用三维欧氏距离（球体）判定。
     */
    public boolean contains(int x, int y, int z) {
        if (scopeMode == MarkZoneScopeMode.RADIUS) {
            long dx = (long) x - pos1X;
            long dy = (long) y - pos1Y;
            long dz = (long) z - pos1Z;
            long rr = (long) radius * (long) radius;
            return dx * dx + dy * dy + dz * dz <= rr;
        }
        return x >= minX() && x <= maxX()
                && y >= minY() && y <= maxY()
                && z >= minZ() && z <= maxZ();
    }

    /** 给人看的一行范围描述（列表 / 提示语用）。 */
    public String rangeSummary() {
        if (scopeMode == MarkZoneScopeMode.RADIUS) {
            return "中心 " + pos1X + "," + pos1Y + "," + pos1Z + " 半径 " + radius;
        }
        return "(" + minX() + "," + minY() + "," + minZ() + ") ~ ("
                + maxX() + "," + maxY() + "," + maxZ() + ")";
    }

    // ==================== Getters / Setters ====================

    public String getId() {
        return id == null ? "" : id;
    }

    public void setId(String id) {
        this.id = id == null ? "" : id;
    }

    public String getName() {
        return name == null ? "" : name;
    }

    public void setName(String name) {
        this.name = name == null ? "" : name;
    }

    public String getDimension() {
        return dimension == null || dimension.isBlank() ? DEFAULT_DIMENSION : dimension;
    }

    public void setDimension(String dimension) {
        this.dimension = dimension == null ? "" : dimension.trim();
    }

    public MarkZoneScopeMode getScopeMode() {
        return scopeMode == null ? MarkZoneScopeMode.BOX : scopeMode;
    }

    public void setScopeMode(MarkZoneScopeMode scopeMode) {
        this.scopeMode = scopeMode == null ? MarkZoneScopeMode.BOX : scopeMode;
    }

    public int getPos1X() {
        return pos1X;
    }

    public void setPos1X(int pos1X) {
        this.pos1X = pos1X;
    }

    public int getPos1Y() {
        return pos1Y;
    }

    public void setPos1Y(int pos1Y) {
        this.pos1Y = pos1Y;
    }

    public int getPos1Z() {
        return pos1Z;
    }

    public void setPos1Z(int pos1Z) {
        this.pos1Z = pos1Z;
    }

    public int getPos2X() {
        return pos2X;
    }

    public void setPos2X(int pos2X) {
        this.pos2X = pos2X;
    }

    public int getPos2Y() {
        return pos2Y;
    }

    public void setPos2Y(int pos2Y) {
        this.pos2Y = pos2Y;
    }

    public int getPos2Z() {
        return pos2Z;
    }

    public void setPos2Z(int pos2Z) {
        this.pos2Z = pos2Z;
    }

    public int getRadius() {
        return radius;
    }

    public void setRadius(int radius) {
        this.radius = Math.max(0, Math.min(1_000_000, radius));
    }

    public int getColor() {
        return color;
    }

    public void setColor(int color) {
        // 高 8 位缺失（0x00RRGGBB）时补上不透明 Alpha，避免渲染成完全透明
        this.color = (color & 0xFF000000) == 0 ? (0xFF000000 | (color & 0x00FFFFFF)) : color;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getRoomId() {
        return roomId == null ? "" : roomId;
    }

    public void setRoomId(String roomId) {
        this.roomId = roomId == null ? "" : roomId;
    }

    public String getOwnerUserId() {
        return ownerUserId == null ? "" : ownerUserId;
    }

    public void setOwnerUserId(String ownerUserId) {
        this.ownerUserId = ownerUserId == null ? "" : ownerUserId;
    }

    /**
     * 把 {@code pos1} 一次性设置成坐标串（{@code "x,y,z"}）。
     *
     * @return 是否解析成功（非法坐标不改动）
     */
    public boolean setPos1(String raw) {
        int[] parsed = MarkZoneCoords.parse(raw);
        if (parsed == null) {
            return false;
        }
        this.pos1X = parsed[0];
        this.pos1Y = parsed[1];
        this.pos1Z = parsed[2];
        return true;
    }

    /** 把 {@code pos2} 一次性设置成坐标串。 */
    public boolean setPos2(String raw) {
        int[] parsed = MarkZoneCoords.parse(raw);
        if (parsed == null) {
            return false;
        }
        this.pos2X = parsed[0];
        this.pos2Y = parsed[1];
        this.pos2Z = parsed[2];
        return true;
    }

    public String pos1String() {
        return MarkZoneCoords.format(pos1X, pos1Y, pos1Z);
    }

    public String pos2String() {
        return MarkZoneCoords.format(pos2X, pos2Y, pos2Z);
    }
}
