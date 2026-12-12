package com.venus.tools.fashion.ping.render;

import com.venus.tools.fashion.ping.core.PingData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 实体小图标解析与绘制器。
 *
 * <p>优先级策略（兼顾视距内精准识别与超视距远程队友兜底）：
 * <ol>
 *   <li><b>玩家</b>：本地玩家实体或 {@code ClientPacketListener#getPlayerInfo(uuid)}，渲染真实玩家皮肤头像；</li>
 *   <li><b>掉落物 / 物品展示框</b>：直接提取其 {@link ItemStack} 渲染真实物品图标；</li>
 *   <li><b>生物与特殊实体</b>：优先代表头颅/特征物品 → 原版 MC 26.3 专属造型刷怪蛋 →
 *       {@link Entity#getPickResult()} → 同名注册物品（自动覆盖全部船/矿车/盔甲架/末影水晶/画）；</li>
 *   <li><b>超视距远程兜底</b>：若客户端未加载该实体，依次用 {@code ping.targetType()} 与
 *       {@code EntityType} 名称反向索引表反查 {@link EntityType} 并映射到对应图标。</li>
 * </ol>
 */
public final class EntityIconResolver {

    /** 特殊实体的高辨识度代表物品映射（避免仅有抽象刷怪蛋或无刷怪蛋的实体缺图标）。 */
    private static volatile Map<EntityType<?>, Item> specialIcons;
    /** 名称（本地化显示名 / 注册 path）→ EntityType 的懒加载反向索引，用于超视距兜底。 */
    private static volatile Map<String, EntityType<?>> nameToTypeCache;
    /** 缓存按 EntityType 解析出的代表物品栈（只读复用）。 */
    private static final Map<EntityType<?>, ItemStack> TYPE_STACK_CACHE = new HashMap<>();
    /** 未知远程改名实体兜底用的复用物品栈（必须懒加载：MC 26.3 首次资源重载早于 Item 组件绑定，不能在静态块构造）。 */
    private static volatile ItemStack fallbackNameTag;

    private EntityIconResolver() {
    }

    private static ItemStack fallbackNameTag() {
        ItemStack cached = fallbackNameTag;
        if (cached == null) {
            cached = new ItemStack(Items.NAME_TAG);
            fallbackNameTag = cached;
        }
        return cached;
    }

    /** 图标解析结果（值对象，由渲染帧按需使用）。 */
    public record ResolvedIcon(PlayerSkin playerSkin, ItemStack itemStack) {
        public static final ResolvedIcon NONE = new ResolvedIcon(null, ItemStack.EMPTY);

        public boolean isEmpty() {
            return playerSkin == null && (itemStack == null || itemStack.isEmpty());
        }
    }

    /** 解析一条标点对应的实体小图标；未指向实体或无可用图标时返回 {@link ResolvedIcon#NONE}。 */
    public static ResolvedIcon resolve(Minecraft minecraft, PingData ping, Entity liveEntity) {
        if (minecraft == null || ping == null || !ping.hasEntityTarget()) {
            return ResolvedIcon.NONE;
        }

        UUID targetUuid = ping.targetUuid();

        // 1. 玩家皮肤头像（本地实体优先，其次线上玩家信息表，跨全图距离有效）
        if (liveEntity instanceof AbstractClientPlayer player) {
            return new ResolvedIcon(player.getSkin(), ItemStack.EMPTY);
        }
        if (targetUuid != null) {
            ClientPacketListener connection = minecraft.getConnection();
            if (connection != null) {
                PlayerInfo info = connection.getPlayerInfo(targetUuid);
                if (info != null) {
                    return new ResolvedIcon(info.getSkin(), ItemStack.EMPTY);
                }
            }
        }

        // 2. 视距内实体：直接拿真实物品/展示物品/精确类型
        if (liveEntity != null) {
            if (liveEntity instanceof ItemEntity itemEntity) {
                ItemStack stack = itemEntity.getItem();
                if (!stack.isEmpty()) {
                    return new ResolvedIcon(null, stack);
                }
            }
            if (liveEntity instanceof ItemFrame frame) {
                ItemStack framed = frame.getItem();
                if (!framed.isEmpty()) {
                    return new ResolvedIcon(null, framed);
                }
            }
            ItemStack fromLive = iconForLiveEntity(liveEntity);
            if (!fromLive.isEmpty()) {
                return new ResolvedIcon(null, fromLive);
            }
        }

        // 3. 超视距兜底：优先 targetType，其次用 targetName 反查 EntityType
        EntityType<?> type = resolveEntityTypeFallback(ping.targetType(), ping.targetName());
        if (type != null) {
            if (type == EntityTypes.PLAYER) {
                return ResolvedIcon.NONE;
            }
            ItemStack fromType = iconForEntityType(type);
            if (!fromType.isEmpty()) {
                return new ResolvedIcon(null, fromType);
            }
        }

        // 4. 改名生物/未知远程实体：若明确带有实体 UUID 或名字，用命名牌微标兜底
        if (targetUuid != null) {
            return new ResolvedIcon(null, fallbackNameTag());
        }
        return ResolvedIcon.NONE;
    }

    /**
     * 在屏幕指定中心绘制已解析出的实体小图标（支持任意尺寸居中缩放）。
     */
    public static void draw(GuiGraphicsExtractor graphics, ResolvedIcon icon,
                            float centerX, float centerY, float size, float alpha) {
        if (graphics == null || icon == null || icon.isEmpty() || size <= 2f || alpha <= 0.02f) {
            return;
        }
        if (icon.playerSkin() != null) {
            // 通过 pose 矩阵做亚像素浮点平移与缩放，避免 Math.round 取整导致头像在徽章内相对外框抖动闪烁
            var pose = graphics.pose();
            pose.pushMatrix();
            try {
                pose.translate(centerX - size * 0.5f, centerY - size * 0.5f);
                float scale = size / 8.0f;
                pose.scale(scale, scale);
                int tint = WorldProjector.withAlpha(0xFFFFFFFF, alpha);
                PlayerFaceExtractor.extractRenderState(graphics, icon.playerSkin(), 0, 0, 8, tint);
            } finally {
                pose.popMatrix();
            }
            return;
        }
        ItemStack stack = icon.itemStack();
        if (stack != null && !stack.isEmpty()) {
            // 淡出末尾缩放到 0，使无 alpha 参数的物品模型在最后 0.5 秒平滑收尾
            float fadeScale = alpha < 0.35f ? Math.max(0.15f, alpha / 0.35f) : 1.0f;
            float scale = (size / 16.0f) * fadeScale;
            var pose = graphics.pose();
            pose.pushMatrix();
            try {
                pose.translate(centerX, centerY);
                pose.scale(scale, scale);
                graphics.item(stack, -8, -8);
            } finally {
                pose.popMatrix();
            }
        }
    }

    /** 本地可见实体的物品映射。 */
    private static ItemStack iconForLiveEntity(Entity entity) {
        ItemStack byType = iconForEntityType(entity.getType());
        if (!byType.isEmpty()) {
            return byType;
        }
        try {
            ItemStack picked = entity.getPickResult();
            if (picked != null && !picked.isEmpty()) {
                return picked;
            }
        } catch (Throwable ignored) {
        }
        return ItemStack.EMPTY;
    }

    /** 按 EntityType 解析并缓存代表物品。 */
    public static ItemStack iconForEntityType(EntityType<?> type) {
        if (type == null) {
            return ItemStack.EMPTY;
        }
        ItemStack cached = TYPE_STACK_CACHE.get(type);
        if (cached != null) {
            return cached;
        }
        ItemStack computed = computeIconForType(type);
        TYPE_STACK_CACHE.put(type, computed);
        return computed;
    }

    private static ItemStack computeIconForType(EntityType<?> type) {
        Item special = specialIconMap().get(type);
        if (special != null) {
            return new ItemStack(special);
        }
        // MC 26.3 原版刷怪蛋拥有每种生物的专属特征外观，辨识度极高
        Optional<? extends net.minecraft.core.Holder<Item>> egg = SpawnEggItem.byId(type);
        if (egg.isPresent()) {
            return new ItemStack(egg.get().value());
        }
        // 船、箱子船、竹筏、矿车、画、盔甲架、末影水晶等实体类型 ID 与物品 ID 同名
        Identifier key = EntityType.getKey(type);
        if (key != null) {
            Optional<Item> matchingItem = BuiltInRegistries.ITEM.getOptional(key);
            if (matchingItem.isPresent() && matchingItem.get() != Items.AIR) {
                return new ItemStack(matchingItem.get());
            }
        }
        return ItemStack.EMPTY;
    }

    private static EntityType<?> resolveEntityTypeFallback(String targetType, String targetName) {
        if (targetType != null && !targetType.isBlank()) {
            Identifier id = Identifier.tryParse(targetType.trim());
            if (id != null) {
                Optional<EntityType<?>> exact = BuiltInRegistries.ENTITY_TYPE.getOptional(id);
                if (exact.isPresent()) {
                    return exact.get();
                }
            }
        }
        if (targetName != null && !targetName.isBlank()) {
            String normalized = targetName.trim().toLowerCase(Locale.ROOT);
            return nameToTypeMap().get(normalized);
        }
        return null;
    }

    private static Map<EntityType<?>, Item> specialIconMap() {
        Map<EntityType<?>, Item> existing = specialIcons;
        if (existing != null) {
            return existing;
        }
        Map<EntityType<?>, Item> map = new HashMap<>();
        // 经典怪物头颅（比蛋更像“小头像”）
        map.put(EntityTypes.CREEPER, Items.CREEPER_HEAD);
        map.put(EntityTypes.ZOMBIE, Items.ZOMBIE_HEAD);
        map.put(EntityTypes.SKELETON, Items.SKELETON_SKULL);
        map.put(EntityTypes.WITHER_SKELETON, Items.WITHER_SKELETON_SKULL);
        map.put(EntityTypes.PIGLIN, Items.PIGLIN_HEAD);
        map.put(EntityTypes.ENDER_DRAGON, Items.DRAGON_HEAD);

        // 无刷怪蛋或特殊非生物实体
        map.put(EntityTypes.WITHER, Items.NETHER_STAR);
        map.put(EntityTypes.EXPERIENCE_ORB, Items.EXPERIENCE_BOTTLE);
        map.put(EntityTypes.END_CRYSTAL, Items.END_CRYSTAL);
        map.put(EntityTypes.ARMOR_STAND, Items.ARMOR_STAND);
        map.put(EntityTypes.TNT, Items.TNT);
        map.put(EntityTypes.ARROW, Items.ARROW);
        map.put(EntityTypes.SPECTRAL_ARROW, Items.SPECTRAL_ARROW);
        map.put(EntityTypes.TRIDENT, Items.TRIDENT);
        map.put(EntityTypes.FIREWORK_ROCKET, Items.FIREWORK_ROCKET);
        map.put(EntityTypes.ENDER_PEARL, Items.ENDER_PEARL);
        map.put(EntityTypes.EYE_OF_ENDER, Items.ENDER_EYE);
        map.put(EntityTypes.FALLING_BLOCK, Items.SAND);
        map.put(EntityTypes.ITEM, Items.CHEST);

        specialIcons = map;
        return map;
    }

    private static Map<String, EntityType<?>> nameToTypeMap() {
        Map<String, EntityType<?>> existing = nameToTypeCache;
        if (existing != null) {
            return existing;
        }
        Map<String, EntityType<?>> map = new HashMap<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (type == EntityTypes.PLAYER || type == EntityTypes.ITEM) {
                continue;
            }
            String desc = type.getDescription().getString();
            if (desc != null && !desc.isBlank()) {
                map.putIfAbsent(desc.trim().toLowerCase(Locale.ROOT), type);
            }
            Identifier key = EntityType.getKey(type);
            if (key != null) {
                map.putIfAbsent(key.getPath().replace('_', ' '), type);
                map.putIfAbsent(key.toString().toLowerCase(Locale.ROOT), type);
            }
        }
        nameToTypeCache = map;
        return map;
    }

    /** 清理局部缓存（资源/语言重载时重置名称反查表）。 */
    public static void invalidateCaches() {
        nameToTypeCache = null;
        TYPE_STACK_CACHE.clear();
    }
}
