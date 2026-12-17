package io.github.ricewines.inventory.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** 临期、保修分级纯计算（阈值单位为天）。 */
public final class ExpiryPolicy {
    private ExpiryPolicy() {}

    public static String expiryStatus(LocalDate expiry, int urgentDays, int warnDays, LocalDate today) {
        if (expiry == null) return "untracked";
        if (expiry.isBefore(today)) return "expired";
        if (!expiry.isAfter(today.plusDays(urgentDays))) return "urgent";
        if (!expiry.isAfter(today.plusDays(warnDays))) return "warn";
        return "normal";
    }

    public static String warrantyStatus(LocalDate warrantyDate, int alertDays, LocalDate today) {
        if (warrantyDate == null) return "untracked";
        return !warrantyDate.isAfter(today.plusDays(alertDays)) ? "due" : "normal";
    }

    public static Long daysLeft(LocalDate expiry, LocalDate today) {
        if (expiry == null) return null;
        return ChronoUnit.DAYS.between(today, expiry);
    }
}
