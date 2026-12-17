package io.github.ricewines.inventory.util;

import io.github.ricewines.inventory.common.AppError;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** 日期解析工具：普通日期与业务日期（biz_date）。 */
public final class DateSupport {
    private DateSupport() {}

    public static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s.trim());
        } catch (DateTimeParseException e) {
            throw AppError.of("E1000", "日期格式应为 yyyy-MM-dd: " + s);
        }
    }

    /** 业务日期：留空取今天；不允许晚于今天（可回填历史业务日用于补录）。 */
    public static LocalDate parseBizDate(String s) {
        if (s == null || s.isBlank()) return LocalDate.now();
        LocalDate d = parseDate(s);
        if (d.isAfter(LocalDate.now())) {
            throw AppError.of("E1000", "业务日期不能晚于今天: " + s);
        }
        return d;
    }
}
