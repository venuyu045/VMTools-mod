package com.venus.tools.markzone;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 合作房间（{@code /api/coop-rooms}）专用的 DTO 与本地缓存状态。
 *
 * <p>所有字段名与后端 {@code coop_room.py} 的 Pydantic 模型（camelCase）逐字对应；
 * 一律用 Gson 直接反射序列化 / 反序列化，不再手写 codec（后端字段很多但形状稳定）。
 *
 * <p>解析原则：容错。字段缺失时保留默认值；服务端以后加字段不受影响。
 * 这个文件不引用任何 Minecraft 类，可以单测直接构造。
 */
public final class CoopRoomModels {

    private CoopRoomModels() {
    }

    // ==================== 房间 ====================

    /** 房间摘要：{@code GET /api/coop-rooms} 列表 / 创建 / 详情都用它。 */
    public static final class CoopRoomSummary {
        private String roomId = "";
        private String name = "";
        private String role = "";
        private String ownerUserId = "";
        private int memberCount = 0;
        private long progressVersion = 0L;
        private String createdAt = "";
        private String updatedAt = "";

        public String getRoomId() {
            return roomId == null ? "" : roomId;
        }

        public String getName() {
            return name == null ? "" : name;
        }

        public String getRole() {
            return role == null ? "" : role;
        }

        public String getOwnerUserId() {
            return ownerUserId == null ? "" : ownerUserId;
        }

        public int getMemberCount() {
            return memberCount;
        }

        public long getProgressVersion() {
            return progressVersion;
        }

        public String getCreatedAt() {
            return createdAt == null ? "" : createdAt;
        }

        public String getUpdatedAt() {
            return updatedAt == null ? "" : updatedAt;
        }

        /** 当前登录账号是不是这个房间的房主。 */
        public boolean isOwner() {
            return "owner".equals(role);
        }
    }

    /** {@code GET /api/coop-rooms} 的响应。 */
    public static final class CoopRoomList {
        private List<CoopRoomSummary> rooms = new ArrayList<>();

        public List<CoopRoomSummary> getRooms() {
            return rooms == null ? new ArrayList<>() : rooms;
        }
    }

    /** {@code POST /api/coop-rooms/join} 的响应。 */
    public static final class CoopRoomJoinResult {
        private String roomId = "";
        private String name = "";
        private String role = "";
        private boolean alreadyMember = false;

        public String getRoomId() {
            return roomId == null ? "" : roomId;
        }

        public String getName() {
            return name == null ? "" : name;
        }

        public String getRole() {
            return role == null ? "" : role;
        }

        public boolean isAlreadyMember() {
            return alreadyMember;
        }
    }

    /** 房间成员。 */
    public static final class CoopRoomMember {
        private String userId = "";
        private String role = "";
        private String joinedAt = "";

        public String getUserId() {
            return userId == null ? "" : userId;
        }

        public String getRole() {
            return role == null ? "" : role;
        }

        public String getJoinedAt() {
            return joinedAt == null ? "" : joinedAt;
        }
    }

    public static final class CoopRoomMembers {
        private List<CoopRoomMember> members = new ArrayList<>();

        public List<CoopRoomMember> getMembers() {
            return members == null ? new ArrayList<>() : members;
        }
    }

    /** {@code {"ok":true}} 的通用响应。 */
    public static final class CoopOk {
        private boolean ok = true;
    }

    // ==================== 合作范围（zones） ====================

    /** 合作范围输出（后端 {@code CoopZoneOut}）。 */
    public static final class CoopZone {
        private String id = "";
        private String roomId = "";
        private String dimension = MarkZone.DEFAULT_DIMENSION;
        private String ownerUserId = "";
        private String name = "";
        private String scopeMode = "RADIUS";
        private String pos1;
        private String pos2;
        private Integer radius;
        private String createdAt = "";
        private String updatedAt = "";

        public String getId() {
            return id == null ? "" : id;
        }

        public String getRoomId() {
            return roomId == null ? "" : roomId;
        }

        public String getDimension() {
            return dimension == null || dimension.isBlank() ? MarkZone.DEFAULT_DIMENSION : dimension;
        }

        public String getOwnerUserId() {
            return ownerUserId == null ? "" : ownerUserId;
        }

        public String getName() {
            return name == null ? "" : name;
        }

        public String getScopeMode() {
            return scopeMode == null ? "RADIUS" : scopeMode;
        }

        public String getPos1() {
            return pos1;
        }

        public String getPos2() {
            return pos2;
        }

        public Integer getRadius() {
            return radius;
        }

        public String getCreatedAt() {
            return createdAt == null ? "" : createdAt;
        }

        public String getUpdatedAt() {
            return updatedAt == null ? "" : updatedAt;
        }

        public MarkZoneScopeMode scopeModeEnum() {
            return MarkZoneScopeMode.fromString(scopeMode);
        }

        /** 转成渲染 / 通用逻辑用的 {@link MarkZone}（颜色由 ownerUserId 稳定哈希得出）。 */
        public MarkZone toMarkZone() {
            MarkZone zone = new MarkZone();
            zone.setId(getId());
            zone.setName(getName());
            zone.setDimension(getDimension());
            zone.setScopeMode(scopeModeEnum());
            if (pos1 != null) {
                zone.setPos1(pos1);
            }
            if (pos2 != null) {
                zone.setPos2(pos2);
            }
            if (radius != null) {
                zone.setRadius(radius);
            }
            zone.setColor(colorForOwner(getOwnerUserId()));
            zone.setEnabled(true);
            zone.setRoomId(getRoomId());
            zone.setOwnerUserId(getOwnerUserId());
            return zone;
        }
    }

    public static final class CoopZoneList {
        private List<CoopZone> zones = new ArrayList<>();

        public List<CoopZone> getZones() {
            return zones == null ? new ArrayList<>() : zones;
        }
    }

    /**
     * 创建 / 更新合作范围的请求体（所有字段可空，Gson 会省略 null）。
     * 后端 {@code CoopZoneCreateRequest} / {@code CoopZoneUpdateRequest} 通用。
     */
    public static final class CoopZoneWrite {
        private String dimension;
        private String name;
        private String scopeMode;
        private String pos1;
        private String pos2;
        private Integer radius;

        public CoopZoneWrite() {
        }

        public CoopZoneWrite(String dimension, String name, MarkZoneScopeMode scopeMode,
                             String pos1, String pos2, Integer radius) {
            this.dimension = dimension;
            this.name = name;
            this.scopeMode = scopeMode == null ? null : scopeMode.apiValue();
            this.pos1 = pos1;
            this.pos2 = pos2;
            this.radius = radius;
        }

        public static CoopZoneWrite fromMarkZone(MarkZone zone) {
            if (zone == null) {
                return new CoopZoneWrite();
            }
            CoopZoneWrite write = new CoopZoneWrite();
            write.dimension = zone.getDimension();
            write.name = zone.getName();
            write.scopeMode = zone.getScopeMode().apiValue();
            write.pos1 = zone.pos1String();
            write.pos2 = zone.pos2String();
            write.radius = zone.getRadius();
            return write;
        }

        public String getDimension() {
            return dimension;
        }

        public void setDimension(String dimension) {
            this.dimension = dimension;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getScopeMode() {
            return scopeMode;
        }

        public void setScopeMode(String scopeMode) {
            this.scopeMode = scopeMode;
        }

        public String getPos1() {
            return pos1;
        }

        public void setPos1(String pos1) {
            this.pos1 = pos1;
        }

        public String getPos2() {
            return pos2;
        }

        public void setPos2(String pos2) {
            this.pos2 = pos2;
        }

        public Integer getRadius() {
            return radius;
        }

        public void setRadius(Integer radius) {
            this.radius = radius;
        }
    }

    private static final int[] OWNER_COLORS = {
            0xFFF59E0B, 0xFF38BDF8, 0xFFA78BFA, 0xFF34D399,
            0xFFFB7185, 0xFF2DD4BF, 0xFFFACC15, 0xFF94A3B8
    };

    /** 根据 ownerUserId 稳定地挑一个颜色，让不同成员的标记区在 3D 场景里一眼区分。 */
    public static int colorForOwner(String ownerUserId) {
        if (ownerUserId == null || ownerUserId.isEmpty()) {
            return OWNER_COLORS[0];
        }
        int index = Math.floorMod(ownerUserId.hashCode(), OWNER_COLORS.length);
        return OWNER_COLORS[index];
    }

    // ==================== 已完成坐标 ====================

    /** 一条已完成坐标（后端 {@code CoopCompletedEntry}）。 */
    public static final class CoopCompletedEntry {
        private String zoneId = "";
        private String dimension = MarkZone.DEFAULT_DIMENSION;
        private int x;
        private int y;
        private int z;
        private String completedBy = "";
        private String updatedAt = "";

        public String getZoneId() {
            return zoneId == null ? "" : zoneId;
        }

        public String getDimension() {
            return dimension == null || dimension.isBlank() ? MarkZone.DEFAULT_DIMENSION : dimension;
        }

        public int getX() {
            return x;
        }

        public int getY() {
            return y;
        }

        public int getZ() {
            return z;
        }

        public String getCompletedBy() {
            return completedBy == null ? "" : completedBy;
        }

        public String getUpdatedAt() {
            return updatedAt == null ? "" : updatedAt;
        }

        public String coordKey() {
            return x + "," + y + "," + z;
        }
    }

    /** {@code GET .../completed?since=N} 的响应。 */
    public static final class CoopCompletedList {
        private String roomId = "";
        private long version = 0L;
        private boolean changed = false;
        private int count = 0;
        private List<CoopCompletedEntry> entries = new ArrayList<>();

        public String getRoomId() {
            return roomId == null ? "" : roomId;
        }

        public long getVersion() {
            return version;
        }

        public boolean isChanged() {
            return changed;
        }

        public int getCount() {
            return count;
        }

        public List<CoopCompletedEntry> getEntries() {
            return entries == null ? new ArrayList<>() : entries;
        }
    }

    /** 一条批量操作。op 只能取 {@code mark_completed} / {@code mark_incomplete} / {@code clear}。 */
    public static final class CoopCompletedOp {
        private String op = "";
        private String zoneId;
        private String dimension;
        private List<String> coords = new ArrayList<>();

        public CoopCompletedOp() {
        }

        public static CoopCompletedOp markCompleted(String zoneId, List<String> coords) {
            CoopCompletedOp op = new CoopCompletedOp();
            op.op = "mark_completed";
            op.zoneId = zoneId;
            op.coords = coords == null ? new ArrayList<>() : new ArrayList<>(coords);
            return op;
        }

        public static CoopCompletedOp markIncomplete(String zoneId, List<String> coords) {
            CoopCompletedOp op = new CoopCompletedOp();
            op.op = "mark_incomplete";
            op.zoneId = zoneId;
            op.coords = coords == null ? new ArrayList<>() : new ArrayList<>(coords);
            return op;
        }

        public static CoopCompletedOp clear(String zoneId) {
            CoopCompletedOp op = new CoopCompletedOp();
            op.op = "clear";
            op.zoneId = zoneId;
            return op;
        }

        public String getOp() {
            return op == null ? "" : op;
        }

        public String getZoneId() {
            return zoneId;
        }

        public String getDimension() {
            return dimension;
        }

        public List<String> getCoords() {
            return coords == null ? new ArrayList<>() : coords;
        }
    }

    /** {@code POST .../completed/ops} 的响应。 */
    public static final class CoopCompletedOpsResult {
        private String roomId = "";
        private long version = 0L;
        private boolean changed = false;
        private int applied = 0;
        private int count = 0;

        public String getRoomId() {
            return roomId == null ? "" : roomId;
        }

        public long getVersion() {
            return version;
        }

        public boolean isChanged() {
            return changed;
        }

        public int getApplied() {
            return applied;
        }

        public int getCount() {
            return count;
        }
    }

    // ==================== 本地缓存状态（严格绑定 roomId） ====================

    /**
     * 当前活动合作房间的本地缓存：zones / completed / version。
     *
     * <p><b>roomId 是这一整份状态的 owner key</b>：{@link #beginRoom(String)} 会先
     * {@link #clear()} 再绑定新的 roomId；{@link #replaceZones(List)} 与
     * {@link #applyCompleted(CoopCompletedList)} 只接受 {@code roomId} 完全一致的数据，
     * 别的房间的数据一律拒收 —— 从数据结构层就杜绝串房。
     *
     * <p>也直接作为 {@code markzones_coop_cache.json} 的序列化格式（Gson 反射字段）。
     */
    public static final class CoopRoomState {

        private String roomId = "";
        private long version = 0L;
        private List<CoopZone> zones = new ArrayList<>();
        private List<CoopCompletedEntry> completed = new ArrayList<>();
        private transient Set<String> completedIndex = new HashSet<>();

        public synchronized String roomId() {
            return roomId == null ? "" : roomId;
        }

        public synchronized long version() {
            return version;
        }

        public synchronized List<CoopZone> zones() {
            return zones == null ? new ArrayList<>() : new ArrayList<>(zones);
        }

        public synchronized List<CoopCompletedEntry> completed() {
            return completed == null ? new ArrayList<>() : new ArrayList<>(completed);
        }

        public synchronized boolean isEmpty() {
            return (zones == null || zones.isEmpty()) && (completed == null || completed.isEmpty());
        }

        /** 清空一切（zones / completed / version / roomId）。切房、退房时第一件事就调它。 */
        public synchronized void clear() {
            roomId = "";
            version = 0L;
            zones = new ArrayList<>();
            completed = new ArrayList<>();
            completedIndex = new HashSet<>();
        }

        /** 开始一个新房间的缓存：先彻底 clear 再写入新 roomId（绝不保留上一房间任何数据）。 */
        public synchronized void beginRoom(String newRoomId) {
            clear();
            roomId = newRoomId == null ? "" : newRoomId;
        }

        /** 从另一份缓存整体覆盖（读盘恢复缓存时用；同样先 clear，防串房）。 */
        public synchronized void restoreFrom(CoopRoomState other) {
            if (other == null) {
                clear();
                return;
            }
            clear();
            roomId = other.roomId();
            version = other.version();
            zones = new ArrayList<>(other.zones());
            completed = new ArrayList<>(other.completed());
            rebuildIndex();
        }

        /** 用服务端返回的 zone 列表替换本房间的缓存（roomId 不一致的条目直接丢弃）。 */
        public synchronized void replaceZones(List<CoopZone> incoming) {
            List<CoopZone> fresh = new ArrayList<>();
            if (incoming != null) {
                for (CoopZone zone : incoming) {
                    if (zone != null && roomId != null && roomId.equals(zone.getRoomId())) {
                        fresh.add(zone);
                    }
                }
            }
            zones = fresh;
        }

        /**
         * 应用服务端 {@code GET .../completed} 的快照。
         *
         * <p>只接受同一 roomId 的快照（防串房）。{@code changed=false} 时只同步 version，
         * 不动已有 entries（增量拉取语义）。
         */
        public synchronized void applyCompleted(CoopCompletedList snapshot) {
            if (snapshot == null || roomId == null || !roomId.equals(snapshot.getRoomId())) {
                return;
            }
            version = snapshot.getVersion();
            if (snapshot.isChanged()) {
                completed = new ArrayList<>(snapshot.getEntries());
                rebuildIndex();
            }
        }

        public synchronized int setVersion(long newVersion) {
            long old = version;
            version = newVersion;
            return old == newVersion ? 0 : 1;
        }

        public synchronized CoopZone zoneById(String zoneId) {
            if (zoneId == null) {
                return null;
            }
            for (CoopZone zone : zones) {
                if (zoneId.equals(zone.getId())) {
                    return zone;
                }
            }
            return null;
        }

        public synchronized boolean isCompleted(String zoneId, int x, int y, int z) {
            if (completedIndex == null) {
                rebuildIndex();
            }
            return completedIndex.contains(key(zoneId, x, y, z));
        }

        public synchronized int completedCount(String zoneId) {
            if (zoneId == null) {
                return 0;
            }
            int n = 0;
            for (CoopCompletedEntry entry : completed) {
                if (zoneId.equals(entry.getZoneId())) {
                    n++;
                }
            }
            return n;
        }

        public synchronized List<CoopCompletedEntry> completedInZone(String zoneId) {
            List<CoopCompletedEntry> out = new ArrayList<>();
            if (zoneId == null) {
                return out;
            }
            for (CoopCompletedEntry entry : completed) {
                if (zoneId.equals(entry.getZoneId())) {
                    out.add(entry);
                }
            }
            return out;
        }

        private void rebuildIndex() {
            Set<String> index = new HashSet<>();
            if (completed != null) {
                for (CoopCompletedEntry entry : completed) {
                    if (entry != null) {
                        index.add(key(entry.getZoneId(), entry.getX(), entry.getY(), entry.getZ()));
                    }
                }
            }
            completedIndex = index;
        }

        private static String key(String zoneId, int x, int y, int z) {
            return (zoneId == null ? "" : zoneId) + "|" + x + "," + y + "," + z;
        }
    }
}
