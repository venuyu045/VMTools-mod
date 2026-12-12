package com.venus.tools.common.gui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link NineSliceRenderer} 九宫格几何切分纯逻辑单元测试。
 */
class NineSliceRendererTest {

    @Test
    void computeQuadsShouldGenerateNineSlicesWithoutStretchingCorners() {
        NineSliceRenderer.SliceSpec spec = new NineSliceRenderer.SliceSpec(64, 64, 10, 10, 10, 10);
        List<NineSliceRenderer.SliceQuad> quads = NineSliceRenderer.computeQuads(20, 30, 200, 120, spec);
        assertEquals(9, quads.size());

        // 左上角保持 10x10 不拉伸
        NineSliceRenderer.SliceQuad topLeft = quads.get(0);
        assertEquals(20, topLeft.dstX());
        assertEquals(30, topLeft.dstY());
        assertEquals(10, topLeft.dstW());
        assertEquals(10, topLeft.dstH());
        assertEquals(0, topLeft.srcU());
        assertEquals(0, topLeft.srcV());

        // 中心块覆盖剩余宽高 180x100
        NineSliceRenderer.SliceQuad center = quads.get(4);
        assertEquals(30, center.dstX());
        assertEquals(40, center.dstY());
        assertEquals(180, center.dstW());
        assertEquals(100, center.dstH());
        assertEquals(44, center.srcW());
        assertEquals(44, center.srcH());

        // 右下角贴合目标底边且保持 10x10
        NineSliceRenderer.SliceQuad bottomRight = quads.get(8);
        assertEquals(210, bottomRight.dstX());
        assertEquals(140, bottomRight.dstY());
        assertEquals(10, bottomRight.dstW());
        assertEquals(10, bottomRight.dstH());
    }

    @Test
    void computeQuadsShouldShrinkGracefullyOnTinyTargetsAndSkipZeroCenter() {
        NineSliceRenderer.SliceSpec spec = new NineSliceRenderer.SliceSpec(64, 64, 10, 10, 10, 10);

        // 目标恰好等于四角之和（20x20）：中心宽高为 0 被跳过，只产出 4 个角片
        List<NineSliceRenderer.SliceQuad> exactCorners = NineSliceRenderer.computeQuads(0, 0, 20, 20, spec);
        assertEquals(4, exactCorners.size());

        // 目标小于边框之和（12x12）：按比例收缩到 6+6，不越界且无负尺寸
        List<NineSliceRenderer.SliceQuad> tiny = NineSliceRenderer.computeQuads(5, 5, 12, 12, spec);
        assertEquals(4, tiny.size());
        for (NineSliceRenderer.SliceQuad q : tiny) {
            assertTrue(q.dstW() > 0 && q.dstH() > 0);
            assertTrue(q.dstX() >= 5 && q.dstX() + q.dstW() <= 17);
            assertTrue(q.dstY() >= 5 && q.dstY() + q.dstH() <= 17);
        }

        // 无效尺寸安全返回空列表
        assertTrue(NineSliceRenderer.computeQuads(0, 0, 0, 10, spec).isEmpty());
    }
}
