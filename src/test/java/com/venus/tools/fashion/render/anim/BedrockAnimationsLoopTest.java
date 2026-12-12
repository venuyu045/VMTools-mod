package com.venus.tools.fashion.render.anim;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证 {@link BedrockAnimations} 对循环动画首尾不闭合的自适应无缝闭环修复。
 */
class BedrockAnimationsLoopTest {

    @Test
    void openLoopShouldAppendSmoothBridgeToEliminateTeleport() {
        String json = """
                {
                  "format_version": "1.8.0",
                  "animations": {
                    "idle": {
                      "loop": true,
                      "animation_length": 2.0,
                      "bones": {
                        "left_wing": {
                          "rotation": {
                            "0.00": [0.0, 10.25, 0.0],
                            "1.00": [0.0, 34.0, 8.0],
                            "2.00": [0.0, 29.83, 9.81]
                          }
                        }
                      }
                    }
                  }
                }
                """;
        Map<String, BedrockAnimation> parsed = BedrockAnimations.parse(
                JsonParser.parseString(json).getAsJsonObject(), null);
        BedrockAnimation anim = parsed.get("idle");
        assertNotNull(anim);
        assertTrue(anim.length() > 2.0, "首尾未闭合循环应追加过渡尾段以平滑归位");

        AnimationTrack track = anim.bones().get("left_wing").rotation();
        float[] start = new float[3];
        float[] beforeEnd = new float[3];
        float[] end = new float[3];
        track.sample(0.0, start);
        track.sample(anim.length() - 1e-4, beforeEnd);
        track.sample(anim.length(), end);

        assertEquals(start[1], end[1], 1e-4, "周期末应精确回归起点姿态");
        assertTrue(Math.abs(beforeEnd[1] - start[1]) < Math.toRadians(0.5),
                "越过循环终点前夕与起点角度差必须平滑趋近于 0");
    }

    @Test
    void closedOrFullRotationLoopsShouldRemainUntouched() {
        String json = """
                {
                  "format_version": "1.8.0",
                  "animations": {
                    "spin": {
                      "loop": true,
                      "animation_length": 2.0,
                      "bones": {
                        "blade": {
                          "rotation": {
                            "0.00": [0.0, 0.0, 0.0],
                            "2.00": [0.0, 0.0, -720.0]
                          }
                        }
                      }
                    }
                  }
                }
                """;
        Map<String, BedrockAnimation> parsed = BedrockAnimations.parse(
                JsonParser.parseString(json).getAsJsonObject(), null);
        BedrockAnimation anim = parsed.get("spin");
        assertNotNull(anim);
        assertEquals(2.0, anim.length(), 1e-6, "整圈自转动画在 mod 360 下已闭合，不应拉长周期");
    }
}
