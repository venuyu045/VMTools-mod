package com.venus.tools.common.gui;

import com.venus.tools.ToolsClient;
import com.venus.tools.common.config.UiTheme;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 四套方块材质主题（橡木 / 深板岩 / 地狱岩 / 末地石）的资源描述表与样式参数。
 *
 * <p>集中定义每套主题的：
 * <ul>
 *   <li>4 张 256×256 无缝平铺底纹（主面 / 中调 / 深暗 / 内容内页）；</li>
 *   <li>11 个界面槽位精灵及对应 PNG 原始宽高（零重复）；</li>
 *   <li>角铁、内页、按钮、开关、滑条、键帽、星芒配色令牌；</li>
 *   <li>各界面底部装饰物品（使用 {@link Supplier} 延迟解析，避免单测触发 MC 注册表初始化）。</li>
 * </ul>
 */
public final class BlockThemeAssets {

    public static final int TILE_TEX_SIZE = 256;

    /** 5 大界面的 11 个生物精灵槽位（同主题零重复）。 */
    public enum SpriteSlot {
        SETTINGS_TOP_LEFT,
        SETTINGS_TOP_RIGHT,
        SETTINGS_BOTTOM_RIGHT,
        KEYMAP_TOP_RIGHT,
        KEYMAP_BOTTOM_RIGHT,
        WAYPOINT_GROUP_1,
        WAYPOINT_GROUP_2,
        WAYPOINT_BOTTOM,
        WARDROBE_RIGHT,
        TUTORIAL_TOP_LEFT,
        TUTORIAL_TOP_RIGHT
    }

    /** 单个精灵贴图与原始像素宽高。 */
    public record SpriteAsset(Identifier texture, int width, int height) {
        public String resourcePath() {
            return "assets/" + texture.getNamespace() + "/" + texture.getPath();
        }
    }

    /** 4 张无缝平铺底纹。 */
    public record TileSet(Identifier primary, Identifier mid, Identifier dark, Identifier sheet) {
        public List<Identifier> all() {
            return List.of(primary, mid, dark, sheet);
        }
    }

    /** 材质主题专属的细节配色（内页、角铁、滑条、按钮、宝石与键帽）。 */
    public record BlockThemeStyle(
            // 内容内页（羊皮纸 / 暗石板 / 焦褐纸 / 浅紫米纸）
            int sheetTop,
            int sheetBot,
            int sheetBorder,
            int sheetHighlight,
            int sheetShade,
            int sheetDivider,
            int sheetText,
            int sheetMuted,
            int sheetAccent,
            int sheetDanger,
            boolean sheetTextShadow,
            // 输入框与平铺染色
            int fieldTop,
            int fieldBot,
            int fieldBorder,
            int fieldFocusBorder,
            int slotTint,
            int wellTint,
            int tabActiveText,
            // 主框立体棱与分隔
            int frameHighlight,
            int frameMidRim,
            int frameShade,
            int headerAccentBar,
            int headerDividerDark,
            int headerDividerLight,
            int sectionCardBg,
            int sectionCardBorder,
            // 角铁与铆钉
            int cornerRim,
            int cornerMain,
            int cornerShade,
            int cornerBright,
            int cornerRivet,
            // 按钮语义色（普通/强调/危险/开关）
            int btnHi,
            int btnShade,
            int accentTop,
            int accentBot,
            int accentHoverTop,
            int accentHoverBot,
            int accentHi,
            int accentBorder,
            int dangerTop,
            int dangerBot,
            int dangerHoverTop,
            int dangerHoverBot,
            int dangerHi,
            int dangerBorder,
            int toggleOnTop,
            int toggleOnBot,
            int toggleOnHoverTop,
            int toggleOnHoverBot,
            int toggleOnHi,
            int toggleOnBorder,
            int toggleOffTop,
            int toggleOffBot,
            int toggleOffHoverTop,
            int toggleOffHoverBot,
            int toggleOffHi,
            int toggleOffBorder,
            // 宝石与星芒
            int gemOnOuter,
            int gemOnMid,
            int gemOnCore,
            int gemOffOuter,
            int gemOffMid,
            int gemOffCore,
            int sparkleA,
            int sparkleB,
            int sparkleC,
            // 滑条与 3D 展示台
            int sliderTrackTop,
            int sliderTrackBot,
            int sliderFillTop,
            int sliderFillBot,
            int sliderFillHoverTop,
            int sliderFillHoverBot,
            int sliderSpark,
            int pedestalTop,
            int pedestalBot,
            int pedestalHi,
            int pedestalBorder,
            // 列表高亮 & 键帽
            int listHighlightBg,
            int listHoverBg,
            int tabHeaderTitle,
            int tabHeaderSub,
            int tabHeaderActive,
            int tabActiveBorder,
            int tabAfkNameColor,
            int keySelectedBg,
            int keySelectedBorder,
            int keyConflictBg,
            int keyConflictBorder,
            int keyBoundBg,
            int keyBoundHoverBg,
            int keyBoundBorder,
            int keyHoverBg,
            int keyHoverBorder,
            int keyNormalBg,
            int keyNormalBorder,
            int keyText,
            int keySearchGlow,
            // 砖纹/木纹矢量回退接缝参数
            int seamDark,
            int seamLight,
            int midPickThreshold,
            int darkPickThreshold,
            boolean plankMode
    ) {
    }

    /** 装饰物品清单（延迟求值以避开无 MC 注册表的测试环境）。 */
    public record DecorItems(
            Supplier<List<Item>> settings,
            Supplier<List<Item>> keymap,
            Supplier<List<Item>> waypoint,
            Supplier<List<Item>> wardrobe
    ) {
    }

    private final UiTheme theme;
    private final String folder;
    private final TileSet tiles;
    private final Map<SpriteSlot, SpriteAsset> sprites;
    private final BlockThemeStyle style;
    private final DecorItems decorItems;

    private BlockThemeAssets(UiTheme theme, String folder, TileSet tiles,
                             Map<SpriteSlot, SpriteAsset> sprites,
                             BlockThemeStyle style, DecorItems decorItems) {
        this.theme = theme;
        this.folder = folder;
        this.tiles = tiles;
        this.sprites = Collections.unmodifiableMap(new EnumMap<>(sprites));
        this.style = style;
        this.decorItems = decorItems;
    }

    public UiTheme theme() {
        return theme;
    }

    public String folder() {
        return folder;
    }

    public TileSet tiles() {
        return tiles;
    }

    public SpriteAsset sprite(SpriteSlot slot) {
        return sprites.get(slot);
    }

    public Map<SpriteSlot, SpriteAsset> sprites() {
        return sprites;
    }

    public BlockThemeStyle style() {
        return style;
    }

    public DecorItems decorItems() {
        return decorItems;
    }

    private static Identifier tex(String folder, String fileName) {
        return Identifier.fromNamespaceAndPath(ToolsClient.MOD_ID, "textures/gui/" + folder + "/" + fileName);
    }

    private static SpriteAsset sp(String folder, String fileName, int w, int h) {
        return new SpriteAsset(tex(folder, fileName), w, h);
    }

    // ==================== 1. 橡木风格（主世界地表 · 友好生物） ====================
    public static final BlockThemeAssets OAK_WOOD = new BlockThemeAssets(
            UiTheme.OAK_WOOD,
            "oak",
            new TileSet(
                    tex("oak", "oak_planks.png"),
                    tex("oak", "oak_planks_mid.png"),
                    tex("oak", "oak_planks_dark.png"),
                    tex("oak", "oak_parchment.png")
            ),
            Map.ofEntries(
                    Map.entry(SpriteSlot.SETTINGS_TOP_LEFT, sp("oak", "oak_villager.png", 158, 160)),
                    Map.entry(SpriteSlot.SETTINGS_TOP_RIGHT, sp("oak", "oak_chicken.png", 120, 128)),
                    Map.entry(SpriteSlot.SETTINGS_BOTTOM_RIGHT, sp("oak", "oak_iron_golem.png", 176, 156)),
                    Map.entry(SpriteSlot.KEYMAP_TOP_RIGHT, sp("oak", "oak_cat.png", 156, 117)),
                    Map.entry(SpriteSlot.KEYMAP_BOTTOM_RIGHT, sp("oak", "oak_wolf.png", 144, 148)),
                    Map.entry(SpriteSlot.WAYPOINT_GROUP_1, sp("oak", "oak_bee.png", 132, 140)),
                    Map.entry(SpriteSlot.WAYPOINT_GROUP_2, sp("oak", "oak_fox.png", 160, 103)),
                    Map.entry(SpriteSlot.WAYPOINT_BOTTOM, sp("oak", "oak_axolotl.png", 152, 77)),
                    Map.entry(SpriteSlot.WARDROBE_RIGHT, sp("oak", "oak_allay.png", 144, 97)),
                    Map.entry(SpriteSlot.TUTORIAL_TOP_LEFT, sp("oak", "oak_frog.png", 156, 131)),
                    Map.entry(SpriteSlot.TUTORIAL_TOP_RIGHT, sp("oak", "oak_parrot.png", 104, 144))
            ),
            new BlockThemeStyle(
                    0xFFF4E8CA, 0xFFE8D6AE, 0xFF3E2411, 0xFFFFF8E6, 0xFFCBB488, 0xFFD4BE94,
                    0xFF3B2210, 0xFF785A3A, 0xFF1F7A34, 0xFFB91C1C, false,
                    0xFFF8EED6, 0xFFEBDCBA, 0xFF6B4824, 0xFFD99A26,
                    0xFFCCA88A, 0xFFA88363, 0xFF3B2210,
                    0xFFB37D46, 0xFF6B3E1C, 0xFF331A09,
                    0xFFF3C447, 0xFF221106, 0xFF9C6B3B,
                    0xB836200E, 0xFF7A502B,
                    0xFF623809, 0xFFF3C447, 0xFFC98B20, 0xFFFFF3B0, 0xFF70400E,
                    0xFFB07B45, 0xFF3B220E,
                    0xFF3CA84B, 0xFF24732E, 0xFF48BD58, 0xFF2E8B3B, 0xFF82EC8E, 0xFF17471D,
                    0xFF962D22, 0xFF6E1E16, 0xFFB83529, 0xFF8C241B, 0xFFE06D62, 0xFF47120C,
                    0xFF2FA14A, 0xFF1E7533, 0xFF39B859, 0xFF248A3D, 0xFF74E08C, 0xFF134A20,
                    0xFFA62B2B, 0xFF781C1C, 0xFFC23636, 0xFF912222, 0xFFE36E6E, 0xFF4A0E0E,
                    0xFF14532D, 0xFF4ADE80, 0xFFBBF7D0,
                    0xFF450A0A, 0xFFFB7185, 0xFFFECDD3,
                    0xCCA5D8FF, 0xCCFDE68A, 0xCCD8B4FE,
                    0xFF331D0C, 0xFF241407,
                    0xFFD42C24, 0xFF991B16, 0xFFE63E32, 0xFFB0221C, 0xFFFF8A75,
                    0xFF8C5B30, 0xFF593518, 0xFFC4925A, 0xFF261306,
                    0x262FA14A, 0x2BD99A26,
                    0xFFFCE8B2, 0xFFEAD6AE, 0xFFFCD34D, 0xFFA67638, 0xFF6B4E32,
                    0xFFFFF1C7, 0xFFD93829, 0xFFF5BDB6, 0xFFB91C1C,
                    0xFFF6CFC2, 0xFFFBE1D6, 0xFFD93829,
                    0xFFF4E4BD, 0xFFD99A26, 0xFFE9D6B0, 0xFF7B5329, 0xFF3B2210, 0xFFF3C447,
                    0x3E261309, 0x28A87544, 0x7E, 0x62, true
            ),
            new DecorItems(
                    () -> List.of(Items.ANVIL, Items.CRAFTING_TABLE, Items.REPEATER, Items.REDSTONE_TORCH),
                    () -> List.of(Items.WRITABLE_BOOK, Items.ENCHANTED_BOOK, Items.REDSTONE),
                    () -> List.of(Items.COMPASS, Items.SPYGLASS, Items.FILLED_MAP, Items.SWEET_BERRIES),
                    () -> List.of(Items.SHEARS, Items.POTION, Items.POPPY)
            )
    );

    // ==================== 2. 深板岩风格（主世界深层 · 敌对生物） ====================
    public static final BlockThemeAssets DEEPSLATE = new BlockThemeAssets(
            UiTheme.DEEPSLATE,
            "deepslate",
            new TileSet(
                    tex("deepslate", "deepslate_bricks.png"),
                    tex("deepslate", "deepslate_mid.png"),
                    tex("deepslate", "deepslate_dark.png"),
                    tex("deepslate", "deepslate_sheet.png")
            ),
            Map.ofEntries(
                    Map.entry(SpriteSlot.SETTINGS_TOP_LEFT, sp("deepslate", "deepslate_skeleton.png", 156, 160)),
                    Map.entry(SpriteSlot.SETTINGS_TOP_RIGHT, sp("deepslate", "deepslate_silverfish.png", 148, 102)),
                    Map.entry(SpriteSlot.SETTINGS_BOTTOM_RIGHT, sp("deepslate", "deepslate_warden.png", 166, 160)),
                    Map.entry(SpriteSlot.KEYMAP_TOP_RIGHT, sp("deepslate", "deepslate_spider.png", 159, 124)),
                    Map.entry(SpriteSlot.KEYMAP_BOTTOM_RIGHT, sp("deepslate", "deepslate_witch.png", 107, 176)),
                    Map.entry(SpriteSlot.WAYPOINT_GROUP_1, sp("deepslate", "deepslate_creeper.png", 142, 148)),
                    Map.entry(SpriteSlot.WAYPOINT_GROUP_2, sp("deepslate", "deepslate_phantom.png", 172, 92)),
                    Map.entry(SpriteSlot.WAYPOINT_BOTTOM, sp("deepslate", "deepslate_slime.png", 150, 116)),
                    Map.entry(SpriteSlot.WARDROBE_RIGHT, sp("deepslate", "deepslate_vex.png", 148, 111)),
                    Map.entry(SpriteSlot.TUTORIAL_TOP_LEFT, sp("deepslate", "deepslate_zombie.png", 160, 137)),
                    Map.entry(SpriteSlot.TUTORIAL_TOP_RIGHT, sp("deepslate", "deepslate_stray.png", 111, 176))
            ),
            new BlockThemeStyle(
                    // 深色古城石板内页配高对比浅灰白字 + 幽匿青强调
                    0xFF232830, 0xFF1B2028, 0xFF475569, 0xFF334155, 0xFF0F1319, 0xFF334155,
                    0xFFE6ECF2, 0xFF94A3B8, 0xFF38BDF8, 0xFFFB7185, true,
                    0xFF191E26, 0xFF13171E, 0xFF475569, 0xFF38BDF8,
                    0xFFC8D3E0, 0xFFB0BDD0, 0xFFE6F4FF,
                    0xFF6B7B93, 0xFF434E60, 0xFF161B23,
                    0xFF38BDF8, 0xFF0F1318, 0xFF56667D,
                    0xC81C2129, 0xFF475569,
                    // 精铁/幽匿青角铁
                    0xFF0E1722, 0xFF7DD3FC, 0xFF0284C7, 0xFFE0F2FE, 0xFF0F172A,
                    0xFF667790, 0xFF191E27,
                    0xFF0284C7, 0xFF0369A1, 0xFF0EA5E9, 0xFF0284C7, 0xFF7DD3FC, 0xFF082F49,
                    0xFF991B1B, 0xFF7F1D1D, 0xFFDC2626, 0xFF991B1B, 0xFFFCA5A5, 0xFF450A0A,
                    0xFF0D9488, 0xFF0F766E, 0xFF14B8A6, 0xFF0D9488, 0xFF5EEAD4, 0xFF042F2E,
                    0xFF991B1B, 0xFF7F1D1D, 0xFFDC2626, 0xFF991B1B, 0xFFFCA5A5, 0xFF450A0A,
                    0xFF042F2E, 0xFF2DD4BF, 0xFFCCFBF1,
                    0xFF450A0A, 0xFFFB7185, 0xFFFECDD3,
                    0xCC38BDF8, 0xCC2DD4BF, 0xCCA5B4FC,
                    0xFF141820, 0xFF0D1016,
                    0xFF0EA5E9, 0xFF0369A1, 0xFF38BDF8, 0xFF0284C7, 0xFFE0F2FE,
                    0xFF3D4759, 0xFF232934, 0xFF64748B, 0xFF0F141B,
                    0x3038BDF8, 0x2464748B,
                    0xFFE6F4FF, 0xFF94A3B8, 0xFF38BDF8, 0xFF38BDF8, 0xFF7F8EA3,
                    0xFF1E3A5F, 0xFF38BDF8, 0xFF4C1D24, 0xFFFB7185,
                    0xFF2A3444, 0xFF37455A, 0xFF38BDF8,
                    0xFF323C4D, 0xFF7DD3FC, 0xFF1E242E, 0xFF414E62, 0xFFE2E8F0, 0xFF38BDF8,
                    0x500C0F14, 0x2471829B, 0x45, 0x2D, false
            ),
            new DecorItems(
                    () -> List.of(Items.SCULK_SENSOR, Items.DEEPSLATE_DIAMOND_ORE, Items.IRON_SWORD, Items.SOUL_LANTERN),
                    () -> List.of(Items.ECHO_SHARD, Items.RECOVERY_COMPASS, Items.BONE),
                    () -> List.of(Items.SOUL_LANTERN, Items.COMPASS, Items.COBBLED_DEEPSLATE, Items.SPIDER_EYE),
                    () -> List.of(Items.AMETHYST_SHARD, Items.SCULK, Items.FEATHER)
            )
    );

    public static BlockThemeAssets forTheme(UiTheme theme) {
        if (theme == null) {
            return OAK_WOOD;
        }
        return switch (theme) {
            case OAK_WOOD -> OAK_WOOD;
            case DEEPSLATE -> DEEPSLATE;
        };
    }

    public static BlockThemeAssets current() {
        return forTheme(VanillaStyle.currentTheme());
    }

    public static List<BlockThemeAssets> all() {
        return List.of(OAK_WOOD, DEEPSLATE);
    }
}
