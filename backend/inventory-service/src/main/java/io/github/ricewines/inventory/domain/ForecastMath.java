package io.github.ricewines.inventory.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * 消耗预测纯计算（PRD FR-J），与存储、框架无关，便于单元测试。
 *
 * <p>口径：R = 窗口内出库总量 / 窗口天数；D_left = floor(qty / R)；
 * 触发 = 样本数 >= N_min 且 R > 0 且 D_left <= L。</p>
 */
public final class ForecastMath {
    private ForecastMath() {}

    public record Result(
            int sampleCount,
            BigDecimal totalConsumed,
            int windowDays,
            BigDecimal dailyRate,
            Integer daysLeft,
            LocalDate predictedEmptyDate,
            BigDecimal suggestedQty,
            String status,
            String reason) {}

    public static Result calculate(BigDecimal qty, BigDecimal lowStock, BigDecimal targetStock,
                                   int sampleCount, BigDecimal totalConsumed, int windowDays,
                                   int minSamples, int alertDays, LocalDate today) {
        BigDecimal q = qty == null ? BigDecimal.ZERO : qty;
        BigDecimal consumed = totalConsumed == null ? BigDecimal.ZERO : totalConsumed;
        BigDecimal dailyRate = BigDecimal.ZERO;
        Integer daysLeft = null;
        LocalDate predictedEmptyDate = null;
        String status;
        String reason = null;

        if (consumed.signum() == 0) {
            status = "idle";
            reason = "窗口内无出库记录";
        } else if (windowDays > 0) {
            dailyRate = consumed.divide(BigDecimal.valueOf(windowDays), 3, RoundingMode.HALF_UP);
            if (dailyRate.signum() > 0) {
                daysLeft = q.divide(dailyRate, 0, RoundingMode.FLOOR).intValue();
                predictedEmptyDate = today.plusDays(daysLeft);
            }
            if (sampleCount < minSamples) {
                status = "insufficient";
                reason = "出库样本不足（" + sampleCount + "/" + minSamples + "）";
            } else if (daysLeft != null && daysLeft <= alertDays) {
                status = "predicted";
            } else {
                status = "normal";
            }
        } else {
            status = "idle";
            reason = "窗口内无出库记录";
        }

        BigDecimal target = targetStock == null
                ? (lowStock == null ? null : lowStock.multiply(BigDecimal.valueOf(2)))
                : targetStock;
        BigDecimal suggestedQty = target == null ? BigDecimal.ZERO
                : target.subtract(q).max(BigDecimal.ZERO);

        return new Result(sampleCount, consumed.setScale(1, RoundingMode.HALF_UP), windowDays,
                dailyRate, daysLeft, predictedEmptyDate, suggestedQty, status, reason);
    }
}
