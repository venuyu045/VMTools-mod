package com.venus.tools.common.util;

import java.util.Locale;

/**
 * 通用模糊匹配与评分工具（纯 Java，无 Minecraft 依赖，供方块搜索与仓库物品搜索共用）。
 *
 * <p>匹配优先级（返回分值越高越靠前，{@code -1} 表示不匹配）：
 * <ol>
 *   <li>精确匹配（1000）</li>
 *   <li>前缀匹配（800+）</li>
 *   <li>连续子串匹配（600+）</li>
 *   <li>空格/下划线多词 AND 匹配（420+，每个词支持子串或有序子序列）</li>
 *   <li>有序子序列匹配（240+，如「钻块」→「钻石块」、「dore」→「diamond_ore」）</li>
 *   <li>轻量编辑距离容错（100+，长度 3~10 的单字符拼写误差）</li>
 * </ol>
 */
public final class FuzzyMatcher {

    public static final int NO_MATCH = -1;

    private FuzzyMatcher() {
    }

    /** 规范化文本：去首尾空白、转小写、压缩连续空白。 */
    public static String normalize(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String trimmed = text.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(trimmed.length());
        boolean lastSpace = false;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isWhitespace(c)) {
                if (!lastSpace) {
                    sb.append(' ');
                    lastSpace = true;
                }
            } else {
                sb.append(c);
                lastSpace = false;
            }
        }
        return sb.toString();
    }

    /** 在多个候选字段中取最高匹配分；空查询返回 {@code 0}。 */
    public static int matchAny(String query, String... candidates) {
        String q = normalize(query);
        if (q.isEmpty()) {
            return 0;
        }
        if (candidates == null || candidates.length == 0) {
            return NO_MATCH;
        }
        int best = NO_MATCH;
        for (int i = 0; i < candidates.length; i++) {
            String candidate = candidates[i];
            if (candidate == null || candidate.isEmpty()) {
                continue;
            }
            int s = scoreSingle(q, normalize(candidate));
            if (s >= 0) {
                // 靠前的字段（如中文显示名）给予微弱优先权
                s += Math.max(0, 6 - i * 2);
                if (s > best) {
                    best = s;
                }
            }
        }
        if (best >= 0) {
            return best;
        }
        // 多词跨字段 AND 匹配：例如 "深层 ore" 同时命中中文名与 ID
        String[] tokens = splitTokens(q);
        if (tokens.length > 1) {
            int total = 0;
            for (String token : tokens) {
                int tokenBest = NO_MATCH;
                for (String candidate : candidates) {
                    if (candidate == null || candidate.isEmpty()) {
                        continue;
                    }
                    int s = scoreSingle(token, normalize(candidate));
                    if (s > tokenBest) {
                        tokenBest = s;
                    }
                }
                if (tokenBest < 0) {
                    return NO_MATCH;
                }
                total += tokenBest;
            }
            return 350 + Math.min(200, total / tokens.length / 4);
        }
        return NO_MATCH;
    }

    /** 对单个已规范化的查询与候选串打分。 */
    public static int score(String query, String candidate) {
        String q = normalize(query);
        if (q.isEmpty()) {
            return 0;
        }
        if (candidate == null || candidate.isEmpty()) {
            return NO_MATCH;
        }
        return scoreSingle(q, normalize(candidate));
    }

    private static int scoreSingle(String q, String target) {
        if (target.isEmpty()) {
            return NO_MATCH;
        }
        if (target.equals(q)) {
            return 1000;
        }
        // 同步比较移除下划线/空格后的紧凑形式，便于 "diamondore" 命中 "diamond_ore"
        String compactQ = stripSeparators(q);
        String compactTarget = stripSeparators(target);

        if (target.startsWith(q)) {
            return 800 + bonusForShorterTarget(q.length(), target.length(), 80);
        }
        if (!compactQ.isEmpty() && compactTarget.equals(compactQ)) {
            return 940;
        }
        if (!compactQ.isEmpty() && compactTarget.startsWith(compactQ)) {
            return 760 + bonusForShorterTarget(compactQ.length(), compactTarget.length(), 70);
        }

        int idx = target.indexOf(q);
        if (idx >= 0) {
            return 600 + Math.max(0, 40 - idx * 2) + bonusForShorterTarget(q.length(), target.length(), 60);
        }
        if (!compactQ.isEmpty()) {
            int cIdx = compactTarget.indexOf(compactQ);
            if (cIdx >= 0) {
                return 560 + Math.max(0, 36 - cIdx * 2) + bonusForShorterTarget(compactQ.length(), compactTarget.length(), 50);
            }
        }

        // 多词 AND 匹配（例如 "深层 钻石" 或 "deep diamond"）
        String[] tokens = splitTokens(q);
        if (tokens.length > 1) {
            int tokenSum = 0;
            for (String token : tokens) {
                int s = scoreTokenAgainstTarget(token, target, compactTarget);
                if (s < 0) {
                    return NO_MATCH;
                }
                tokenSum += s;
            }
            return 420 + Math.min(130, tokenSum / tokens.length / 6);
        }

        // 有序子序列匹配（例如 "钻块" -> "钻石块"，"dore" -> "diamond_ore"）
        int subseq = subsequenceScore(compactQ.isEmpty() ? q : compactQ,
                compactTarget.isEmpty() ? target : compactTarget);
        if (subseq >= 0) {
            return 240 + subseq;
        }

        // 轻量容错：仅对长度 3~10 的 ASCII/中文短词允许 1 个字符编辑误差
        String eq = compactQ.isEmpty() ? q : compactQ;
        if (eq.length() >= 3 && eq.length() <= 10) {
            if (hasWindowEditDistanceAtMostOne(eq, compactTarget)) {
                return 120 + bonusForShorterTarget(eq.length(), compactTarget.length(), 30);
            }
        }
        return NO_MATCH;
    }

    private static int scoreTokenAgainstTarget(String token, String target, String compactTarget) {
        if (target.contains(token)) {
            return 600;
        }
        String ct = stripSeparators(token);
        if (!ct.isEmpty() && compactTarget.contains(ct)) {
            return 540;
        }
        int subseq = subsequenceScore(ct.isEmpty() ? token : ct, compactTarget);
        return subseq >= 0 ? 220 + subseq : NO_MATCH;
    }

    /**
     * 有序子序列匹配：要求 {@code needle} 中每个字符按顺序出现在 {@code haystack} 中。
     * 跨度越紧凑、起始越靠前分值越高。
     */
    static int subsequenceScore(String needle, String haystack) {
        int nLen = needle.length();
        int hLen = haystack.length();
        if (nLen == 0 || nLen > hLen) {
            return NO_MATCH;
        }
        // 单字符子串未在前一步命中时不应走子序列
        if (nLen == 1) {
            return NO_MATCH;
        }
        int ni = 0;
        int firstPos = -1;
        int lastPos = -1;
        int consecutive = 0;
        int prevMatch = -2;
        for (int hi = 0; hi < hLen && ni < nLen; hi++) {
            if (haystack.charAt(hi) == needle.charAt(ni)) {
                if (firstPos < 0) {
                    firstPos = hi;
                }
                if (hi == prevMatch + 1) {
                    consecutive++;
                }
                prevMatch = hi;
                lastPos = hi;
                ni++;
            }
        }
        if (ni < nLen) {
            return NO_MATCH;
        }
        int span = lastPos - firstPos + 1;
        int compactness = Math.max(0, 60 - (span - nLen) * 5);
        int startBonus = Math.max(0, 30 - firstPos * 2);
        int consecBonus = consecutive * 10;
        return Math.min(160, compactness + startBonus + consecBonus);
    }

    /** 判断 {@code needle} 与 {@code haystack} 的任意等长/±1 长度子串编辑距离是否 {@code <= 1}。 */
    private static boolean hasWindowEditDistanceAtMostOne(String needle, String haystack) {
        int nLen = needle.length();
        int hLen = haystack.length();
        if (hLen < nLen - 1) {
            return false;
        }
        if (Math.abs(hLen - nLen) <= 1 && isEditDistanceAtMostOne(needle, haystack)) {
            return true;
        }
        // 在较长目标上滑动窗口（仅限前 48 字符，控制最坏耗时）
        int limit = Math.min(hLen, 48);
        for (int start = 0; start <= limit - nLen; start++) {
            int end = start + nLen;
            if (isEditDistanceAtMostOne(needle, haystack, start, end)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isEditDistanceAtMostOne(String a, String b) {
        return isEditDistanceAtMostOne(a, b, 0, b.length());
    }

    private static boolean isEditDistanceAtMostOne(String a, String b, int bStart, int bEnd) {
        int lenA = a.length();
        int lenB = bEnd - bStart;
        if (Math.abs(lenA - lenB) > 1) {
            return false;
        }
        int i = 0;
        int j = 0;
        int diffs = 0;
        while (i < lenA && j < lenB) {
            if (a.charAt(i) == b.charAt(bStart + j)) {
                i++;
                j++;
            } else {
                diffs++;
                if (diffs > 1) {
                    return false;
                }
                if (lenA > lenB) {
                    i++;
                } else if (lenB > lenA) {
                    j++;
                } else {
                    i++;
                    j++;
                }
            }
        }
        if (i < lenA || j < lenB) {
            diffs++;
        }
        return diffs <= 1;
    }

    /**
     * 为只支持连续 {@code LIKE} 的远端仓库搜索 API 提取「锚点检索词」。
     *
     * <p>规则：
     * <ul>
     *   <li>多词查询（如 {@code "深层 钻"}、{@code "redstone repeater"}）取最长的词；</li>
     *   <li>无空格的跨字中文查询（如 {@code "钻块"}）取首字（如 {@code "钻"}），再由客户端用本类精确过滤排序；</li>
     *   <li>连续英文/数字查询（如 {@code "diam_ore"}）取最长连续分段，无分隔符时取前半前缀（至少 2 字符）。</li>
     * </ul>
     */
    public static String extractSearchAnchor(String rawQuery) {
        String q = normalize(rawQuery);
        if (q.isEmpty()) {
            return "";
        }
        String[] tokens = splitTokens(q);
        if (tokens.length > 1) {
            String best = "";
            for (String token : tokens) {
                if (token.length() >= best.length()) {
                    best = token;
                }
            }
            return best;
        }
        boolean hasNonAscii = false;
        for (int i = 0; i < q.length(); i++) {
            if (q.charAt(i) > 127) {
                hasNonAscii = true;
                break;
            }
        }
        if (hasNonAscii) {
            return q.length() >= 2 ? q.substring(0, q.offsetByCodePoints(0, 1)) : q;
        }
        if (q.length() >= 4) {
            return q.substring(0, Math.max(2, q.length() / 2));
        }
        return q.length() >= 2 ? q.substring(0, q.offsetByCodePoints(0, 1)) : q;
    }

    private static final java.util.regex.Pattern TOKEN_SPLIT = java.util.regex.Pattern.compile("[\\s_\\-:]+");

    private static String[] splitTokens(String normalized) {
        return TOKEN_SPLIT.split(normalized);
    }

    private static String stripSeparators(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != ' ' && c != '_' && c != '-' && c != ':') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static int bonusForShorterTarget(int qLen, int tLen, int maxBonus) {
        int extra = Math.max(0, tLen - qLen);
        return Math.max(0, maxBonus - extra * 2);
    }
}
