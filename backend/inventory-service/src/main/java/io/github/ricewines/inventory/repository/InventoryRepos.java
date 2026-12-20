package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.util.DateSupport;

import java.time.LocalDate;

/**
 * Repository 层共享工具：日期字符串解析等。
 * 集中放置避免各 Repository 重复 import DateSupport。
 *
 * @author 池老师
 */
public final class InventoryRepos {
    private InventoryRepos() {}

    /** yyyy-MM-dd 字符串 → LocalDate，非法或空返回 null。 */
    public static LocalDate date(String s) {
        return DateSupport.parseDate(s);
    }
}
