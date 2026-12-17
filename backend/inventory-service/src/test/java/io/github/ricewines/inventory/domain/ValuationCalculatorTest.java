package io.github.ricewines.inventory.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** 折旧估值口径单元测试：线性折旧、残值下限、零年限不折旧。 */
class ValuationCalculatorTest {
    private static final BigDecimal RATE = new BigDecimal("0.05");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);

    @Test
    @DisplayName("使用 1 年 / 3 年：按线性折旧并保留两位小数")
    void linearDepreciation() {
        BigDecimal v = ValuationCalculator.currentValue(
                new BigDecimal("5999.00"), LocalDate.of(2025, 1, 10), 3, RATE, TODAY);

        // used = 0.05 × 1 / 3 = 0.016667；5999 × (1 - 0.016667) = 5899.014667 -> 5899.01
        assertThat(v).isEqualByComparingTo("5899.01");
        assertThat(v.scale()).isEqualTo(2);
    }

    @Test
    @DisplayName("使用年限超过折旧年限：估值不低于残值（price × 5%）")
    void neverBelowResidualValue() {
        BigDecimal v = ValuationCalculator.currentValue(
                new BigDecimal("1000.00"), LocalDate.of(2000, 1, 1), 1, RATE, TODAY);

        assertThat(v).isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("折旧年限为空或 0：不参与折旧，按原值计价")
    void zeroOrNullYearsMeansNoDepreciation() {
        BigDecimal zero = ValuationCalculator.currentValue(
                new BigDecimal("25.5"), LocalDate.of(2010, 1, 1), 0, RATE, TODAY);
        BigDecimal none = ValuationCalculator.currentValue(
                new BigDecimal("25.5"), LocalDate.of(2010, 1, 1), null, RATE, TODAY);

        assertThat(zero).isEqualByComparingTo("25.50");
        assertThat(none).isEqualByComparingTo("25.50");
    }

    @Test
    @DisplayName("价格或购买日期为空：无法估值，返回 null")
    void nullInputsReturnNull() {
        assertThat(ValuationCalculator.currentValue(null, TODAY, 3, RATE, TODAY)).isNull();
        assertThat(ValuationCalculator.currentValue(new BigDecimal("10"), null, 3, RATE, TODAY)).isNull();
    }

    @Test
    @DisplayName("购买日期晚于估值日：已用年限按 0 处理，不提前折旧")
    void futurePurchaseNotDepreciated() {
        BigDecimal v = ValuationCalculator.currentValue(
                new BigDecimal("100.00"), LocalDate.of(2027, 6, 1), 3, RATE, TODAY);

        assertThat(v).isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("残值率缺省时按 5% 计算")
    void nullResidualRateFallsBackToFivePercent() {
        BigDecimal withNull = ValuationCalculator.currentValue(
                new BigDecimal("1000.00"), LocalDate.of(2000, 1, 1), 1, null, TODAY);
        BigDecimal withRate = ValuationCalculator.currentValue(
                new BigDecimal("1000.00"), LocalDate.of(2000, 1, 1), 1, RATE, TODAY);

        assertThat(withNull).isEqualByComparingTo(withRate);
    }
}
