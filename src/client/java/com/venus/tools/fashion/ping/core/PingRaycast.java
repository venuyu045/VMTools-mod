package com.venus.tools.fashion.ping.core;

import com.venus.tools.common.config.PingSettings;
import com.venus.tools.fashion.ping.PingService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.SculkSensorBlock;
import net.minecraft.world.level.block.TargetBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.TripWireBlock;
import net.minecraft.world.level.block.TripWireHookBlock;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.UUID;

/**
 * 标点射线拾取器 —— 使用完整 {@code OUTLINE} 射线与实体射线联合取最近有效命中点。
 *
 * <p>Phase 2 修复红石元件穿透问题：
 * <ul>
 *   <li>不再先测 {@code COLLIDER} 导致红石粉、按钮、拉杆、中继器、压力板、绊线等无碰撞箱方块穿透打中后墙；</li>
 *   <li>使用 {@link BlockGetter#traverseBlocks} 按 {@code OUTLINE} 精确检测方块轮廓，
 *       红石/交互方块绝不穿透，同时按配置可跳过高草/花朵等纯装饰花草以便瞄准其后方的生物或方块；</li>
 *   <li>实体射线与方块射线取距离最近者，支持精准返回 {@link BlockPos} 供长按高亮预览与多方块合并使用。</li>
 * </ul>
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
            String entityTypeId,
            BlockPos blockPos
    ) {
        /** 兼容旧调用的 7 参数构造器（{@code blockPos} 为 {@code null}）。 */
        public Target(double x, double y, double z, PingKind kind,
                      UUID entityUuid, String entityName, String entityTypeId) {
            this(x, y, z, kind, entityUuid, entityName, entityTypeId, null);
        }

        public boolean isBlock() {
            return entityUuid == null && blockPos != null;
        }
    }

    /**
     * 从当前玩家/相机视角执行一次射线拾取（自动读取配置中的装饰花草穿透选项）。
     */
    public static Target pick(Minecraft minecraft, double maxDistance) {
        PingSettings settings = PingService.getInstance().settings();
        boolean skipFoliage = settings == null || settings.isSkipDecorativeFoliage();
        return pick(minecraft, maxDistance, skipFoliage);
    }

    /**
     * 从当前玩家/相机视角执行一次射线拾取。
     *
     * @param minecraft             客户端实例
     * @param maxDistance           最大拾取距离（格）
     * @param skipDecorativeFoliage 是否跳过纯装饰可替换花草（红石/交互方块永不跳过）
     * @return 拾取目标；不在世界或无玩家时返回 {@code null}
     */
    public static Target pick(Minecraft minecraft, double maxDistance, boolean skipDecorativeFoliage) {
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

        // 1. 执行完整 OUTLINE 方块射线（红石粉/火把/按钮/拉杆/压力板/门等绝不穿透）
        BlockHitResult blockHit = clipOutlineBlocks(level, cameraEntity, eye, maxEnd, skipDecorativeFoliage);

        double entityLimitDistSq = reach * reach;
        Vec3 entityEnd = maxEnd;
        if (blockHit != null && blockHit.getType() != HitResult.Type.MISS) {
            entityEnd = blockHit.getLocation();
            entityLimitDistSq = eye.distanceToSqr(entityEnd);
        }

        // 2. 在未被方块遮挡的射线范围内检索实体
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

        // 3. 返回命中的有效方块（含红石元件、门、容器及实心方块）
        if (blockHit != null && blockHit.getType() != HitResult.Type.MISS) {
            return buildBlockTarget(level, blockHit);
        }

        // 4. 若跳过装饰花草后背后只剩天空/空气，兜底检查是否直瞄了一株花草本身
        if (skipDecorativeFoliage) {
            BlockHitResult rawOutlineHit = level.clip(new ClipContext(
                    eye, maxEnd, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, cameraEntity));
            if (rawOutlineHit.getType() != HitResult.Type.MISS) {
                return buildBlockTarget(level, rawOutlineHit);
            }
        }

        // 5. 若仍未命中任何方块（如望向开阔深海/岩浆湖表面），补充检测静态流体源表面
        BlockHitResult fluidHit = level.clip(new ClipContext(
                eye, maxEnd, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, cameraEntity));
        if (fluidHit.getType() != HitResult.Type.MISS) {
            return buildBlockTarget(level, fluidHit);
        }

        // 6. 指向天空/纯空气：不命中任何实体、方块或水面
        return null;
    }

    /**
     * 基于 {@link BlockGetter#traverseBlocks} 的 OUTLINE 方块射线：
     * 红石元件与交互方块绝不跳过；仅在 {@code skipDecorativeFoliage=true} 时跳过可替换装饰植物与流体。
     */
    private static BlockHitResult clipOutlineBlocks(ClientLevel level, Entity cameraEntity,
                                                    Vec3 eye, Vec3 maxEnd, boolean skipDecorativeFoliage) {
        CollisionContext collisionContext = CollisionContext.of(cameraEntity);
        return BlockGetter.traverseBlocks(eye, maxEnd, level, (lvl, pos) -> {
            BlockState state = lvl.getBlockState(pos);
            if (state.isAir()) {
                return null;
            }
            if (skipDecorativeFoliage && isSkippableDecorativeFoliage(lvl, pos, state, collisionContext)) {
                return null;
            }
            VoxelShape shape = ClipContext.Block.OUTLINE.get(state, lvl, pos, collisionContext);
            if (shape.isEmpty()) {
                return null;
            }
            BlockHitResult hit = lvl.clipWithInteractionOverride(eye, maxEnd, pos, shape, state);
            if (hit != null && hit.getType() != HitResult.Type.MISS) {
                return hit;
            }
            return null;
        }, lvl -> null);
    }

    /** 判断某方块是否为不可穿透的红石元件或交互方块。 */
    public static boolean isRedstoneOrInteractive(BlockState state) {
        if (state == null) {
            return false;
        }
        Block block = state.getBlock();
        return block instanceof RedstoneWireBlock
                || block instanceof DiodeBlock
                || block instanceof RedstoneTorchBlock
                || block instanceof ButtonBlock
                || block instanceof LeverBlock
                || block instanceof BasePressurePlateBlock
                || block instanceof TripWireBlock
                || block instanceof TripWireHookBlock
                || block instanceof DoorBlock
                || block instanceof TrapDoorBlock
                || block instanceof FenceGateBlock
                || block instanceof ObserverBlock
                || block instanceof TargetBlock
                || block instanceof DaylightDetectorBlock
                || block instanceof SculkSensorBlock
                || block instanceof HopperBlock
                || block instanceof DispenserBlock
                || block instanceof CrafterBlock
                || block instanceof CopperBulbBlock
                || block instanceof RedstoneLampBlock
                || block instanceof PistonBaseBlock
                || block instanceof PistonHeadBlock
                || block instanceof MovingPistonBlock
                || block instanceof NoteBlock
                || block instanceof LecternBlock
                || block instanceof BellBlock
                || block instanceof ChestBlock;
    }

    private static boolean isSkippableDecorativeFoliage(ClientLevel level, BlockPos pos,
                                                        BlockState state, CollisionContext ctx) {
        if (isRedstoneOrInteractive(state)) {
            return false;
        }
        if (!state.getFluidState().isEmpty() && state.getCollisionShape(level, pos, ctx).isEmpty()) {
            return true;
        }
        if (!state.getCollisionShape(level, pos, ctx).isEmpty()) {
            return false;
        }
        return state.is(BlockTags.REPLACEABLE) || state.is(BlockTags.FLOWERS);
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
        return new Target(pos.x, anchorY, pos.z, kind, entity.getUUID(), name, typeId, null);
    }

    private static Target buildBlockTarget(ClientLevel level, BlockHitResult hit) {
        Vec3 loc = hit.getLocation();
        PingKind kind = PingKind.DEFAULT;
        BlockPos pos = hit.getBlockPos().immutable();
        if (level.getBlockEntity(pos) instanceof Container
                || level.getBlockState(pos).is(Blocks.ENDER_CHEST)) {
            kind = PingKind.ITEM;
        }
        return new Target(loc.x, loc.y, loc.z, kind, null, null, "", pos);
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
