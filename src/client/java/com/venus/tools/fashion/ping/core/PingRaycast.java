package com.venus.tools.fashion.ping.core;

import com.venus.tools.common.config.PingSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 标点射线拾取器 —— 支持穿透草丛等无碰撞装饰精准拾取实体（含掉落物/玩家/生物/载具），
 * 并根据目标类型自动决定语义分类。
 *
 * <p>为什么不用原版 {@code player.pick()}：在 Minecraft 中 {@code Entity#pick} 只做方块射线检测，
 * 永远不会返回 {@link EntityHitResult}；且若用 {@code OUTLINE} 做方块阻挡，草丛/花朵会挡住背后的实体。
 */
public final class PingRaycast {

    /** 实体包围盒拾取宽松边距（格），方便远距离瞄准移动中的实体或小型掉落物。 */
    private static final float ENTITY_HIT_MARGIN = 0.30f;
    /** 默认最低射线拾取距离（格）：超过常见 12 区块视野（192 格），仍允许对远处建筑/山头标点。 */
    public static final double MIN_PICK_DISTANCE = 256.0d;
    /** 服务端协议允许的 targetName 最大长度。 */
    private static final int MAX_TARGET_NAME_LENGTH = 64;

    private PingRaycast() {
    }

    /**
     * 计算一次准星射线拾取使用的最大距离（格）：不低于 {@link #MIN_PICK_DISTANCE}，
     * 若用户配置了更大的 {@link PingSettings#getMaxIconDistance()} 则同步扩展。
     */
    public static double resolvePickDistance(PingSettings settings) {
        if (settings == null) {
            return MIN_PICK_DISTANCE;
        }
        return Math.max(MIN_PICK_DISTANCE, settings.getMaxIconDistance());
    }

    /** 射线拾取结果。 */
    public record Target(
            double x,
            double y,
            double z,
            PingKind kind,
            UUID entityUuid,
            String entityName,
            String entityTypeId
    ) {
    }

    /**
     * 从当前玩家/相机视角执行一次射线拾取。
     *
     * @param minecraft   客户端实例
     * @param maxDistance 最大拾取距离（格）
     * @return 拾取目标；不在世界或无玩家时返回 {@code null}
     */
    public static Target pick(Minecraft minecraft, double maxDistance) {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        Entity cameraEntity = minecraft.getCameraEntity();
        if (cameraEntity == null) {
            cameraEntity = minecraft.player;
        }
        if (cameraEntity == null) {
            return null;
        }

        double reach = Math.max(8.0d, maxDistance);
        ClientLevel level = minecraft.level;
        Vec3 eye = cameraEntity.getEyePosition(1.0f);
        Vec3 direction = cameraEntity.getViewVector(1.0f);
        Vec3 maxEnd = eye.add(direction.scale(reach));

        // 1. 先做实心碰撞方块检测：穿过高草/花等无碰撞植物，但被实心墙壁挡住（防止隔墙标点）
        BlockHitResult solidHit = level.clip(new ClipContext(
                eye, maxEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cameraEntity));

        double entityLimitDistSq = reach * reach;
        Vec3 entityEnd = maxEnd;
        if (solidHit.getType() != HitResult.Type.MISS) {
            entityEnd = solidHit.getLocation();
            entityLimitDistSq = eye.distanceToSqr(entityEnd);
        }

        // 2. 在未被实心墙遮挡的射线范围内检索实体
        AABB searchBox = cameraEntity.getBoundingBox()
                .expandTowards(direction.scale(Math.sqrt(entityLimitDistSq)))
                .inflate(1.25d);
        Entity source = cameraEntity;
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                level,
                source,
                eye,
                entityEnd,
                searchBox,
                entity -> isPingableEntity(source, entity),
                ENTITY_HIT_MARGIN);

        if (entityHit != null && entityHit.getEntity() != null) {
            Entity target = entityHit.getEntity();
            if (eye.distanceToSqr(entityHit.getLocation()) <= entityLimitDistSq) {
                return buildEntityTarget(target);
            }
        }

        // 3. 未命中实体时，若实心方块命中则返回方块点
        if (solidHit.getType() != HitResult.Type.MISS) {
            return buildBlockTarget(level, solidHit);
        }

        // 4. 再尝试 OUTLINE 拾取（可标中火把、告示牌、花草等无碰撞方块）
        BlockHitResult outlineHit = level.clip(new ClipContext(
                eye, maxEnd, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, cameraEntity));
        if (outlineHit.getType() != HitResult.Type.MISS) {
            return buildBlockTarget(level, outlineHit);
        }

        // 5. 若仍未命中任何方块（如望向开阔深海/岩浆湖表面），补充检测静态流体源表面
        BlockHitResult fluidHit = level.clip(new ClipContext(
                eye, maxEnd, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, cameraEntity));
        if (fluidHit.getType() != HitResult.Type.MISS) {
            return buildBlockTarget(level, fluidHit);
        }

        // 6. 指向天空/纯空气：不命中任何实体、方块或水面，直接取消标点，避免在半空中留下无效空点
        return null;
    }

    private static boolean isPingableEntity(Entity source, Entity candidate) {
        if (candidate == null || !candidate.isAlive() || candidate.isSpectator()) {
            return false;
        }
        if (candidate.equals(source) || source.isPassengerOfSameVehicle(candidate)) {
            return false;
        }
        return candidate.isPickable()
                || candidate instanceof ItemEntity
                || candidate instanceof ExperienceOrb;
    }

    private static Target buildEntityTarget(Entity entity) {
        Vec3 pos = entity.position();
        double anchorY = pos.y + Math.max(0.35d, entity.getBbHeight()) + 0.30d;
        PingKind kind = classifyEntity(entity);
        String name = resolveEntityName(entity);
        Identifier typeKey = EntityType.getKey(entity.getType());
        String typeId = typeKey == null ? "" : typeKey.toString();
        return new Target(pos.x, anchorY, pos.z, kind, entity.getUUID(), name, typeId);
    }

    private static Target buildBlockTarget(ClientLevel level, BlockHitResult hit) {
        Vec3 loc = hit.getLocation();
        PingKind kind = PingKind.DEFAULT;
        var pos = hit.getBlockPos();
        if (level.getBlockEntity(pos) instanceof Container
                || level.getBlockState(pos).is(Blocks.ENDER_CHEST)) {
            kind = PingKind.ITEM;
        }
        return new Target(loc.x, loc.y, loc.z, kind, null, null, "");
    }

    /** 根据实体类别自动选择语义色彩（无需手工选轮盘）。 */
    public static PingKind classifyEntity(Entity entity) {
        if (entity instanceof Player) {
            return PingKind.GO;
        }
        if (entity instanceof ItemEntity || entity instanceof ExperienceOrb || entity instanceof ItemFrame) {
            return PingKind.ITEM;
        }
        if (entity instanceof Enemy || entity.getType().getCategory() == MobCategory.MONSTER) {
            return PingKind.DANGER;
        }
        return PingKind.DEFAULT;
    }

    /** 提取实体在标点标签中展示的名称（自动截断到协议上限 64 字符）。 */
    public static String resolveEntityName(Entity entity) {
        String raw;
        if (entity instanceof ItemEntity itemEntity) {
            ItemStack stack = itemEntity.getItem();
            if (!stack.isEmpty()) {
                String base = stack.getHoverName().getString();
                raw = stack.getCount() > 1 ? base + " x" + stack.getCount() : base;
            } else {
                raw = entity.getName().getString();
            }
        } else {
            raw = entity.getDisplayName() != null
                    ? entity.getDisplayName().getString()
                    : entity.getName().getString();
            if (raw == null || raw.isBlank()) {
                raw = entity.getName().getString();
            }
        }
        return clampName(raw);
    }

    private static String clampName(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() <= MAX_TARGET_NAME_LENGTH) {
            return trimmed;
        }
        return trimmed.substring(0, MAX_TARGET_NAME_LENGTH);
    }
}
