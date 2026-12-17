package io.github.ricewines.inventory.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** 折旧估值纯计算（PRD 口径：线性折旧，下限为残值）。 */
public final class ValuationCalculator {
    private ValuationCalculator() {}

    /**
     * 当前估值 = price × (1 - r × 已用年限 / Y)，下限 price × r；Y 为空或 0 时不计折旧。
     *
     * @param useYears 已解析的折旧年限（为空时由调用方按分类默认年限补齐）
     */
    public static BigDecimal currentValue(BigDecimal price, LocalDate purchaseDate, Integer useYears,
                                          BigDecimal residualRate, LocalDate asOf) {
        if (price == null || purchaseDate == null) return null;
        BigDecimal rate = residualRate == null ? new BigDecimal("0.05") : residualRate;
        LocalDate day = asOf == null ? LocalDate.now() : asOf;
        int years = (int) ChronoUnit.YEARS.between(purchaseDate, day);
        if (useYears == null || useYears <= 0) {
            return price.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal used = rate.multiply(BigDecimal.valueOf(Math.max(0, years)))
                .divide(BigDecimal.valueOf(useYears), 6, RoundingMode.HALF_UP);
        BigDecimal value = price.multiply(BigDecimal.ONE.subtract(used));
        BigDecimal floor = price.multiply(rate);
        return value.max(floor).setScale(2, RoundingMode.HALF_UP);
    }
}
