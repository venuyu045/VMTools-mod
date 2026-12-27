package com.venus.tools.common.config;

/**
 * 路径点相关配置区块（原 VMTools 的 {@code config/vmtools.json}）。
 *
 * <p>序列化在主配置 {@code config/toolsmod/config.json} 的 {@code "waypoint"} 对象下。
 *
 * <p><b>已刻意剔除的 5 个死字段</b>（原 VMTools 的 {@code ToolsConfig} 里有，但全仓库零引用）：
 * <ul>
 *   <li>{@code confirmBeforeTeleport} —— 3.x 遗留，从未被读取；</li>
 *   <li>{@code uiScale} / {@code animationDuration} —— 3.x 遗留，且已上移到 {@link CommonSettings}；</li>
 *   <li>{@code showWaypointColors} / {@code showUseCount} —— 被界面里的其它开关覆盖。</li>
 * </ul>
 * 搬过来会让新配置文件里出现 5 个"改了没反应"的开关，误导玩家。
 */
public final class WaypointSettings {

    /** 自动确认传送（传送后自动执行确认命令）。 */
    private boolean autoConfirmTeleport = false;

    /** 确认传送命令（如 {@code res tpconfirm}）。 */
    private String confirmCommand = "res tpconfirm";

    /** 确认传送延迟（毫秒）。 */
    private int confirmDelay = 200;

    /** 绕过移动检测（传送时冻结移动包）。 */
    private boolean freezeEnabled = true;

    /** 绕过移动检测的最大冻结安全时长（毫秒，2000~10000，收到传送回包会提前解除）。 */
    private int freezeDurationMs = 4000;

    /** Tab 列表快捷传送命令模板（支持 {@code {player}} 占位符）。 */
    private String quickTeleportCommand = "/tpa {player}";

    /** 快捷打开末影箱的命令（不含斜杠也可以，发送时自动规范化）。 */
    private String enderchestCommand = "enderchest";

    /** 把越界值拉回合法区间。 */
    void sanitize() {
        confirmCommand = confirmCommand == null ? "" : confirmCommand.trim();
        confirmDelay = Math.max(100, Math.min(2000, confirmDelay));
        freezeDurationMs = Math.max(2000, Math.min(10000, freezeDurationMs));
        quickTeleportCommand = quickTeleportCommand == null || quickTeleportCommand.isBlank()
                ? "/tpa {player}" : quickTeleportCommand.trim();
        enderchestCommand = enderchestCommand == null || enderchestCommand.isBlank()
                ? "enderchest" : enderchestCommand.trim();
    }

    public boolean isAutoConfirmTeleport() {
        return autoConfirmTeleport;
    }

    public void setAutoConfirmTeleport(boolean autoConfirmTeleport) {
        this.autoConfirmTeleport = autoConfirmTeleport;
    }

    public String getConfirmCommand() {
        return confirmCommand == null ? "" : confirmCommand.trim();
    }

    public void setConfirmCommand(String confirmCommand) {
        this.confirmCommand = confirmCommand == null ? "" : confirmCommand.trim();
    }

    public int getConfirmDelay() {
        return confirmDelay;
    }

    public void setConfirmDelay(int confirmDelay) {
        this.confirmDelay = Math.max(100, Math.min(2000, confirmDelay));
    }

    public boolean isFreezeEnabled() {
        return freezeEnabled;
    }

    public void setFreezeEnabled(boolean freezeEnabled) {
        this.freezeEnabled = freezeEnabled;
    }

    public int getFreezeDurationMs() {
        return Math.max(2000, Math.min(10000, freezeDurationMs));
    }

    public void setFreezeDurationMs(int freezeDurationMs) {
        this.freezeDurationMs = Math.max(2000, Math.min(10000, freezeDurationMs));
    }

    public String getQuickTeleportCommand() {
        return quickTeleportCommand == null || quickTeleportCommand.isBlank()
                ? "/tpa {player}" : quickTeleportCommand.trim();
    }

    public void setQuickTeleportCommand(String quickTeleportCommand) {
        this.quickTeleportCommand = quickTeleportCommand == null || quickTeleportCommand.isBlank()
                ? "/tpa {player}" : quickTeleportCommand.trim();
    }

    public String getEnderchestCommand() {
        return enderchestCommand == null || enderchestCommand.isBlank()
                ? "enderchest" : enderchestCommand.trim();
    }

    public void setEnderchestCommand(String enderchestCommand) {
        this.enderchestCommand = enderchestCommand == null || enderchestCommand.isBlank()
                ? "enderchest" : enderchestCommand.trim();
    }
}
