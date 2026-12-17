package io.github.ricewines.inventory.domain;

import java.util.List;
import java.util.Locale;

/** 五级位置编码规则：H.R.Z.C.S，编号删除后不回收。 */
public final class LocationCodes {
    public static final String[] LEVELS = {"H", "R", "Z", "C", "S"};

    private LocationCodes() {}

    /** 返回父级下一级的层级字母；已是末级或未知层级返回 null。 */
    public static String nextLevel(String parentLevel) {
        for (int i = 0; i < LEVELS.length - 1; i++) {
            if (LEVELS[i].equals(parentLevel)) return LEVELS[i + 1];
        }
        return null;
    }

    /**
     * 在父编码下取同级最大序号 +1（两位数字）。
     * 仅统计直接子编码，忽略更深层后代；已删除编码不参与，天然不复用。
     */
    public static String childCode(String parentCode, String childLevel, List<String> existingCodes) {
        String prefix = parentCode + "." + childLevel;
        int max = 0;
        if (existingCodes != null) {
            for (String c : existingCodes) {
                if (c == null || !c.startsWith(prefix)) continue;
                String tail = c.substring(prefix.length());
                if (!tail.contains(".") && tail.matches("\\d+")) {
                    max = Math.max(max, Integer.parseInt(tail));
                }
            }
        }
        return prefix + String.format(Locale.ROOT, "%02d", max + 1);
    }
}
