package io.github.ricewines.inventory.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 五级位置编码单元测试：逐级递进、同级最大号 +1、删除后不回收。 */
class LocationCodesTest {

    @Test
    @DisplayName("层级递进：H→R→Z→C→S，末级 S 不可再添加")
    void nextLevelChain() {
        assertThat(LocationCodes.nextLevel("H")).isEqualTo("R");
        assertThat(LocationCodes.nextLevel("R")).isEqualTo("Z");
        assertThat(LocationCodes.nextLevel("Z")).isEqualTo("C");
        assertThat(LocationCodes.nextLevel("C")).isEqualTo("S");
        assertThat(LocationCodes.nextLevel("S")).isNull();
        assertThat(LocationCodes.nextLevel("X")).isNull();
        assertThat(LocationCodes.nextLevel(null)).isNull();
    }

    @Test
    @DisplayName("同一父位置下无子节点时从 01 开始")
    void firstChild() {
        assertThat(LocationCodes.childCode("H01", "R", List.of()))
                .isEqualTo("H01.R01");
        assertThat(LocationCodes.childCode("H01.R02.Z02", "C", null))
                .isEqualTo("H01.R02.Z02.C01");
    }

    @Test
    @DisplayName("取同级最大序号 +1，并忽略更深层后代编码")
    void nextChildIgnoresDescendants() {
        List<String> existing = List.of(
                "H01.R01", "H01.R01.Z01", "H01.R01.Z09",
                "H01.R02", "H01.R02.Z01", "H01.R02.Z02");

        assertThat(LocationCodes.childCode("H01", "R", existing)).isEqualTo("H01.R03");
        assertThat(LocationCodes.childCode("H01.R01", "Z", existing)).isEqualTo("H01.R01.Z10");
    }

    @Test
    @DisplayName("编号删除后不回收：存在空档时仍取 max+1")
    void deletedNumbersAreNotReused() {
        List<String> existing = List.of("H01.R01", "H01.R03");

        assertThat(LocationCodes.childCode("H01", "R", existing)).isEqualTo("H01.R04");
    }

    @Test
    @DisplayName("两位数字补零")
    void zeroPaddedTwoDigits() {
        assertThat(LocationCodes.childCode("H01.R02.Z02", "S", List.of("H01.R02.Z02.S01")))
                .isEqualTo("H01.R02.Z02.S02");
    }
}
