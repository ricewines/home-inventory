package io.github.ricewines.inventory.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** 消耗预测口径单元测试：R = 总量/窗口天数，D_left = floor(qty/R)，样本 >= N_min 且 D_left <= L 才触发。 */
class ForecastMathTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);

    private ForecastMath.Result calc(BigDecimal qty, BigDecimal low, BigDecimal target,
                                     int samples, BigDecimal consumed, int windowDays) {
        return ForecastMath.calculate(qty, low, target, samples, consumed, windowDays, 3, 7, TODAY);
    }

    @Test
    @DisplayName("样本充足且剩余天数在提前量内：命中 predicted，并给出耗尽日与建议量")
    void predictedWhenSamplesEnoughAndDaysLeftWithinLead() {
        var r = calc(new BigDecimal("1.0"), new BigDecimal("3.0"), new BigDecimal("12.0"),
                4, new BigDecimal("11.0"), 30);

        assertThat(r.status()).isEqualTo("predicted");
        assertThat(r.dailyRate()).isEqualByComparingTo("0.367");
        // floor(1 / 0.367) = floor(2.724) = 2
        assertThat(r.daysLeft()).isEqualTo(2);
        assertThat(r.predictedEmptyDate()).isEqualTo(TODAY.plusDays(2));
        assertThat(r.suggestedQty()).isEqualByComparingTo("11.0");
        assertThat(r.sampleCount()).isEqualTo(4);
        assertThat(r.totalConsumed()).isEqualByComparingTo("11.0");
        assertThat(r.windowDays()).isEqualTo(30);
        assertThat(r.reason()).isNull();
    }

    @Test
    @DisplayName("样本不足：即使剩余天数很少也只给出 insufficient，不触发采购")
    void insufficientWhenSamplesBelowMinimum() {
        var r = calc(new BigDecimal("1.0"), new BigDecimal("3.0"), new BigDecimal("12.0"),
                2, new BigDecimal("11.0"), 30);

        assertThat(r.status()).isEqualTo("insufficient");
        assertThat(r.reason()).contains("2/3");
        // 画像仍计算速率与剩余天数，便于前端展示
        assertThat(r.dailyRate()).isEqualByComparingTo("0.367");
        assertThat(r.daysLeft()).isEqualTo(2);
    }

    @Test
    @DisplayName("剩余天数超过提前量：normal")
    void normalWhenDaysLeftBeyondLead() {
        var r = calc(new BigDecimal("10.0"), new BigDecimal("2.0"), new BigDecimal("12.0"),
                3, new BigDecimal("11.0"), 30);

        assertThat(r.status()).isEqualTo("normal");
        assertThat(r.daysLeft()).isEqualTo(27);
    }

    @Test
    @DisplayName("边界：D_left == L 触发；D_left == L+1 不触发")
    void boundaryOnAlertDays() {
        // R = 15/30 = 0.5
        var hit = calc(new BigDecimal("3.0"), null, null, 3, new BigDecimal("15.0"), 30);
        var miss = calc(new BigDecimal("4.0"), null, null, 3, new BigDecimal("15.0"), 30);

        assertThat(hit.daysLeft()).isEqualTo(6);
        assertThat(hit.status()).isEqualTo("predicted");
        assertThat(miss.daysLeft()).isEqualTo(8);
        assertThat(miss.status()).isEqualTo("normal");
    }

    @Test
    @DisplayName("剩余天数向下取整而非四舍五入")
    void daysLeftIsFloored() {
        // R = 2/3 = 0.667; 1 / 0.667 = 1.499 -> floor = 1
        var r = calc(new BigDecimal("1.0"), null, null, 3, new BigDecimal("2.0"), 3);

        assertThat(r.dailyRate()).isEqualByComparingTo("0.667");
        assertThat(r.daysLeft()).isEqualTo(1);
        assertThat(r.status()).isEqualTo("predicted");
    }

    @Test
    @DisplayName("窗口内无出库：idle，不产生速率与耗尽日")
    void idleWhenNoConsumption() {
        var r = calc(new BigDecimal("5.0"), new BigDecimal("2.0"), null, 0, BigDecimal.ZERO, 30);

        assertThat(r.status()).isEqualTo("idle");
        assertThat(r.reason()).contains("无出库");
        assertThat(r.dailyRate()).isEqualByComparingTo("0");
        assertThat(r.daysLeft()).isNull();
        assertThat(r.predictedEmptyDate()).isNull();
    }

    @Test
    @DisplayName("窗口天数为 0 时视为无有效窗口，返回 idle")
    void idleWhenWindowDaysZero() {
        var r = calc(new BigDecimal("5.0"), null, null, 3, new BigDecimal("2.0"), 0);

        assertThat(r.status()).isEqualTo("idle");
        assertThat(r.dailyRate()).isEqualByComparingTo("0");
        assertThat(r.daysLeft()).isNull();
    }

    @Test
    @DisplayName("建议量：target 缺失时回退 low_stock × 2，low_stock 也缺失时为 0")
    void suggestedQtyFallbacks() {
        var fromLow = calc(new BigDecimal("2.0"), new BigDecimal("3.0"), null, 0, BigDecimal.ZERO, 0);
        var noTarget = calc(new BigDecimal("2.0"), null, null, 0, BigDecimal.ZERO, 0);
        var enough = calc(new BigDecimal("20.0"), new BigDecimal("3.0"), new BigDecimal("12.0"), 0, BigDecimal.ZERO, 0);

        assertThat(fromLow.suggestedQty()).isEqualByComparingTo("4.0");
        assertThat(noTarget.suggestedQty()).isEqualByComparingTo("0");
        assertThat(enough.suggestedQty()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("消耗总量保留 1 位小数（四舍五入）")
    void totalConsumedScale() {
        var r = calc(new BigDecimal("5.0"), null, null, 3, new BigDecimal("11.04"), 30);

        assertThat(r.totalConsumed()).isEqualByComparingTo("11.0");
        assertThat(r.totalConsumed().scale()).isEqualTo(1);
    }

    @ParameterizedTest(name = "qty={0}, R={1} => daysLeft={2}, status={3}")
    @CsvSource({
            "0, 0.5, 0, predicted",
            "1, 0.5, 2, predicted",
            "100, 0.5, 200, normal"
    })
    @DisplayName("零库存与高库存的状态分支")
    void stockBranches(String qty, String rateTotal, int expectedDays, String expectedStatus) {
        // 窗口 30 天，总量 = R × 30
        BigDecimal consumed = new BigDecimal(rateTotal).multiply(BigDecimal.valueOf(30));
        var r = calc(new BigDecimal(qty), null, null, 3, consumed, 30);

        assertThat(r.daysLeft()).isEqualTo(expectedDays);
        assertThat(r.status()).isEqualTo(expectedStatus);
    }
}
