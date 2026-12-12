package com.venus.tools.fashion.mixin.ping;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 访问 {@link RenderType#create} 以构建支持可透视（无深度测试）的方块标点高亮渲染类型。
 */
@Mixin(RenderType.class)
public interface RenderTypeInvoker {

    @Invoker("create")
    static RenderType vmtools$create(String name, RenderSetup setup) {
        throw new AssertionError();
    }
}
