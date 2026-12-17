package io.github.ricewines.inventory;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 消耗预测、补货合并、提醒与幂等巡检接口集成测试。 */
class ConsumptionApiTest extends ApiTestSupport {

    @SuppressWarnings("unchecked")
    private Map<String, Object> findById(List<Map<String, Object>> rows, long itemId) {
        return rows.stream()
                .filter(m -> ((Number) m.get("itemId")).longValue() == itemId)
                .findFirst()
                .orElseThrow(() -> new AssertionError("未找到 itemId=" + itemId + " 的记录: " + rows));
    }

    @Test
    @DisplayName("种子抽纸命中预测：样本 4、窗口 30 天、R=0.367、剩余 2 天、建议量 11")
    void seedItemHitsPredicted() throws Exception {
        String token = adminToken();

        MvcResult res = getJson("/api/consumption/1", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("predicted"))
                .andReturn();

        assertThat((Integer) read(res, "$.data.sampleCount")).isEqualTo(4);
        assertThat(((Number) read(res, "$.data.windowDays")).intValue()).isEqualTo(30);
        assertThat(((Number) read(res, "$.data.totalConsumed")).doubleValue()).isEqualTo(11.0);
        assertThat(((Number) read(res, "$.data.dailyRate")).doubleValue()).isEqualTo(0.367);
        assertThat((Integer) read(res, "$.data.daysLeft")).isEqualTo(2);
        assertThat((String) read(res, "$.data.predictedEmptyDate")).isEqualTo(todayPlus(2));
        assertThat(((Number) read(res, "$.data.suggestedQty")).doubleValue()).isEqualTo(11.0);
        assertThat((Integer) read(res, "$.data.alertDays")).isEqualTo(7);

        // 看板包含全部 active 物品；抽纸状态为 predicted 且带预计耗尽日
        MvcResult board = getJson("/api/consumption/forecast", token).andExpect(status().isOk()).andReturn();
        List<Map<String, Object>> rows = JsonPath.read(body(board), "$.data");
        assertThat(rows).hasSizeGreaterThanOrEqualTo(4);
        Map<String, Object> paperRow = rows.stream()
                .filter(m -> ((Number) m.get("itemId")).longValue() == 1L)
                .findFirst().orElseThrow();
        assertThat(paperRow.get("status")).isEqualTo("predicted");
        assertThat(paperRow.get("predictedEmptyDate")).isEqualTo(todayPlus(2));

        // 无样本物品（iPhone）为 idle
        MvcResult idle = getJson("/api/consumption/4", token).andExpect(status().isOk()).andReturn();
        assertThat((String) read(idle, "$.data.status")).isEqualTo("idle");
        assertThat(((Number) read(idle, "$.data.dailyRate")).doubleValue()).isEqualTo(0.0);
    }

    @Test
    @DisplayName("全量重算：定时触发同日幂等跳过，手动触发强制重算")
    void recalcIdempotency() throws Exception {
        String token = adminToken();

        // 启动补算已写入今日 last_scan_date
        postJson("/api/consumption/recalc?trigger=scheduled", "{}", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updated").value(0))
                .andExpect(jsonPath("$.data.skippedDedup").value(1))
                .andExpect(jsonPath("$.data.scanDate").value(today()));

        MvcResult manual = postJson("/api/consumption/recalc?trigger=manual", "{}", token)
                .andExpect(status().isOk())
                .andReturn();
        assertThat((Integer) read(manual, "$.data.updated")).isGreaterThanOrEqualTo(4);
        assertThat((Integer) read(manual, "$.data.skippedDedup")).isZero();
        assertThat((Integer) read(manual, "$.data.predicted")).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("提前量覆盖：设置单品 L 后生效，非法值拒绝")
    void alertDaysOverride() throws Exception {
        String token = adminToken();

        patchJson("/api/consumption/2/alert-days", "{\"days\":10}", token)
                .andExpect(status().isOk());
        getJson("/api/consumption/2", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.alertDays").value(10));

        patchJson("/api/consumption/2/alert-days", "{\"days\":-1}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1000"));
    }

    @Test
    @DisplayName("预测提醒：启动补算生成待处理提醒；处理动作后提醒关闭；未知动作拒绝")
    void reminderAndHandle() throws Exception {
        String token = adminToken();

        MvcResult reminders = getJson("/api/reminders", token).andExpect(status().isOk()).andReturn();
        List<Map<String, Object>> pending = JsonPath.read(body(reminders), "$.data");
        assertThat(pending).anySatisfy(m -> {
            assertThat(((Number) m.get("itemId")).longValue()).isEqualTo(1L);
            assertThat(m.get("type")).isEqualTo("predicted_restock");
            assertThat(m.get("status")).isEqualTo("pending");
        });

        postJson("/api/consumption/1/handle", "{\"action\":\"purchased\"}", token)
                .andExpect(status().isOk());

        MvcResult after = getJson("/api/reminders", token).andReturn();
        List<Map<String, Object>> remaining = JsonPath.read(body(after), "$.data");
        assertThat(remaining).noneSatisfy(m -> {
            assertThat(((Number) m.get("itemId")).longValue()).isEqualTo(1L);
            assertThat(m.get("type")).isEqualTo("predicted_restock");
        });

        postJson("/api/consumption/1/handle", "{\"action\":\"unknown\"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1000"));
    }

    @Test
    @DisplayName("合并补货清单：阈值路径与预测路径去重合并，sources 标明来源")
    @SuppressWarnings("unchecked")
    void mergedRestockSources() throws Exception {
        String token = adminToken();

        MvcResult res = getJson("/api/restock", token).andExpect(status().isOk()).andReturn();
        List<Map<String, Object>> rows = JsonPath.read(body(res), "$.data");

        Map<String, Object> paper = rows.stream()
                .filter(m -> ((Number) m.get("itemId")).longValue() == 1L)
                .findFirst().orElseThrow();
        assertThat((List<String>) paper.get("sources")).contains("threshold", "predicted");
        assertThat(((Number) paper.get("daysLeft")).intValue()).isEqualTo(2);

        Map<String, Object> milk = rows.stream()
                .filter(m -> ((Number) m.get("itemId")).longValue() == 2L)
                .findFirst().orElseThrow();
        assertThat((List<String>) milk.get("sources")).containsExactly("threshold");

        MvcResult threshold = getJson("/api/restock/threshold", token).andExpect(status().isOk()).andReturn();
        List<Map<String, Object>> lowOnly = JsonPath.read(body(threshold), "$.data");
        assertThat(lowOnly).extracting(m -> ((Number) m.get("id")).longValue()).contains(1L, 2L, 3L);
    }

    @Test
    @DisplayName("不存在的物品返回 404")
    void forecastUnknownItem() throws Exception {
        String token = adminToken();
        getJson("/api/consumption/999999", token)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("E2000"));
    }
}
