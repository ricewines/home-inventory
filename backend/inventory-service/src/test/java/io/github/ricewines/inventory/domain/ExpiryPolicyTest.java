package io.github.ricewines.inventory.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** 临期与保修分级单元测试（含边界日）。 */
class ExpiryPolicyTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);

    @Test
    @DisplayName("临期分级：过期 / 紧急 / 预警 / 正常 / 未登记")
    void expiryStatusLevels() {
        assertThat(ExpiryPolicy.expiryStatus(null, 7, 30, TODAY)).isEqualTo("untracked");
        assertThat(ExpiryPolicy.expiryStatus(TODAY.minusDays(1), 7, 30, TODAY)).isEqualTo("expired");
        assertThat(ExpiryPolicy.expiryStatus(TODAY, 7, 30, TODAY)).isEqualTo("urgent");
        assertThat(ExpiryPolicy.expiryStatus(TODAY.plusDays(7), 7, 30, TODAY)).isEqualTo("urgent");
        assertThat(ExpiryPolicy.expiryStatus(TODAY.plusDays(8), 7, 30, TODAY)).isEqualTo("warn");
        assertThat(ExpiryPolicy.expiryStatus(TODAY.plusDays(30), 7, 30, TODAY)).isEqualTo("warn");
        assertThat(ExpiryPolicy.expiryStatus(TODAY.plusDays(31), 7, 30, TODAY)).isEqualTo("normal");
    }

    @Test
    @DisplayName("保修提醒：到期日 <= 今天 + 提前量为 due")
    void warrantyStatusLevels() {
        assertThat(ExpiryPolicy.warrantyStatus(null, 30, TODAY)).isEqualTo("untracked");
        assertThat(ExpiryPolicy.warrantyStatus(TODAY.minusDays(3), 30, TODAY)).isEqualTo("due");
        assertThat(ExpiryPolicy.warrantyStatus(TODAY.plusDays(30), 30, TODAY)).isEqualTo("due");
        assertThat(ExpiryPolicy.warrantyStatus(TODAY.plusDays(31), 30, TODAY)).isEqualTo("normal");
    }

    @Test
    @DisplayName("剩余天数：未登记返回 null，过期返回负数")
    void daysLeft() {
        assertThat(ExpiryPolicy.daysLeft(null, TODAY)).isNull();
        assertThat(ExpiryPolicy.daysLeft(TODAY.plusDays(5), TODAY)).isEqualTo(5L);
        assertThat(ExpiryPolicy.daysLeft(TODAY.minusDays(2), TODAY)).isEqualTo(-2L);
    }
}
