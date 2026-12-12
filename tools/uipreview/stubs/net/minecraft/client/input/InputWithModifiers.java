package net.minecraft.client.input;

/** UI 预览器用的 {@code InputWithModifiers} 精简替身。 */
public interface InputWithModifiers {
    int input();

    int modifiers();

    default boolean hasShiftDown() {
        return (modifiers() & 1) != 0;
    }

    default boolean hasControlDown() {
        return (modifiers() & 2) != 0;
    }

    default boolean hasAltDown() {
        return (modifiers() & 4) != 0;
    }

    default boolean isEscape() {
        return input() == 256;
    }
}
