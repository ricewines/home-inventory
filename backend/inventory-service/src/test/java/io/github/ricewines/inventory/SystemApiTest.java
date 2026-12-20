package io.github.ricewines.inventory;

import io.github.ricewines.inventory.domain.ValuationCalculator;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 临期看板、资产汇总、分类、配置、反馈、提醒与备份导入导出接口集成测试。 */
class SystemApiTest extends ApiTestSupport {

    private long createItem(String token, String name, String jsonExtra) throws Exception {
        MvcResult res = postJson("/api/items",
                "{\"name\":\"" + name + "\",\"categoryId\":7,\"qty\":1,\"unit\":\"个\",\"locationCode\":\"H01.R02.Z02\""
                        + jsonExtra + "}", token)
                .andExpect(status().isOk()).andReturn();
        return ((Number) read(res, "$.data.id")).longValue();
    }

    @Test
    @DisplayName("临期看板：过期 / 紧急 / 预警按日期分级，未登记效期单独计数")
    void expiryBoardLevels() throws Exception {
        String token = adminToken();

        long expired = createItem(token, "已过期测试品",
                ",\"purchaseDate\":\"" + todayPlus(-5) + "\",\"expiryDate\":\"" + todayPlus(-1) + "\"");
        long urgent = createItem(token, "紧急测试品",
                ",\"purchaseDate\":\"" + today() + "\",\"expiryDate\":\"" + todayPlus(3) + "\"");
        long warn = createItem(token, "预警测试品",
                ",\"purchaseDate\":\"" + today() + "\",\"expiryDate\":\"" + todayPlus(20) + "\"");
        createItem(token, "未登记效期测试品", "");

        MvcResult board = getJson("/api/expiry/board", token).andExpect(status().isOk()).andReturn();
        List<Map<String, Object>> expiredRows = JsonPath.read(body(board), "$.data.expired");
        List<Map<String, Object>> urgentRows = JsonPath.read(body(board), "$.data.urgent");
        List<Map<String, Object>> warnRows = JsonPath.read(body(board), "$.data.warn");
        Integer untracked = read(board, "$.data.untrackedCount");

        assertThat(expiredRows).extracting(m -> ((Number) m.get("id")).longValue()).contains(expired);
        assertThat(urgentRows).extracting(m -> ((Number) m.get("id")).longValue()).contains(urgent);
        assertThat(warnRows).extracting(m -> ((Number) m.get("id")).longValue()).contains(warn);
        assertThat(untracked).isGreaterThanOrEqualTo(1);

        // 单品快照中的分级与看板一致
        getJson("/api/items/" + urgent, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expiryStatus").value("urgent"))
                .andExpect(jsonPath("$.data.daysLeft").value(3));
    }

    @Test
    @DisplayName("资产汇总与单品估值：与折旧口径一致")
    void assetSummaryAndCurrentValue() throws Exception {
        String token = adminToken();

        BigDecimal expectedIphone = ValuationCalculator.currentValue(
                new BigDecimal("5999.00"), LocalDate.of(2025, 1, 10), 3,
                new BigDecimal("0.05"), LocalDate.now());
        MvcResult iphone = getJson("/api/items/4", token).andExpect(status().isOk()).andReturn();
        assertThat(((Number) read(iphone, "$.data.currentValue")).doubleValue())
                .isEqualTo(expectedIphone.doubleValue());

        MvcResult summary = getJson("/api/assets/summary", token).andExpect(status().isOk()).andReturn();
        assertThat((Integer) read(summary, "$.data.itemCount")).isGreaterThanOrEqualTo(4);
        assertThat(((Number) read(summary, "$.data.totalValue")).doubleValue()).isGreaterThan(0.0);
        List<Map<String, Object>> byCategory = JsonPath.read(body(summary), "$.data.byCategory");
        assertThat(byCategory).isNotEmpty();
        assertThat(byCategory).extracting(m -> m.get("category")).contains("数码产品", "日化");
    }

    @Test
    @DisplayName("资产汇总：无价格/无购买日期的物品不触发 NPE（回归 1.0.1 线上报错）")
    void assetSummaryWithNullPriceAndDate() throws Exception {
        // 1. 准备：创建一个既无价格也无购买日期的物品，模拟线上触发空指针的数据形态
        String token = adminToken();
        createItem(token, "无估值测试品", ""); // 未传 price/purchaseDate，currentValue 将返回 null

        // 2. 调用资产汇总接口：修复前会因 BigDecimal.add(null) 抛 500，修复后应正常返回
        MvcResult summary = getJson("/api/assets/summary", token)
                .andExpect(status().isOk())                              // 断言不再是 500
                .andExpect(jsonPath("$.code").value("0"))                // 断言业务成功码
                .andReturn();

        // 3. 断言金额字段存在且为有效数值，空估值被安全归零而非报错
        //    先赋给明确类型的变量，避免 assertThat 泛型推断产生重载歧义
        Object totalValue = read(summary, "$.data.totalValue");
        assertThat(totalValue).isNotNull();
        assertThat(((Number) totalValue).doubleValue())
                .isGreaterThanOrEqualTo(0.0);
        assertThat(((Number) read(summary, "$.data.originalValue")).doubleValue())
                .isGreaterThanOrEqualTo(0.0);
        assertThat((Integer) read(summary, "$.data.itemCount")).isGreaterThanOrEqualTo(5);
    }

    @Test
    @DisplayName("分类字典与配置读写")
    void categoriesAndConfig() throws Exception {
        String token = adminToken();

        MvcResult cats = getJson("/api/categories", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(9))
                .andReturn();
        List<Map<String, Object>> list = JsonPath.read(body(cats), "$.data");
        // 断言含新增的"药品"分类（default_years=0 不参与折旧）及原有分类
        assertThat(list).extracting(m -> m.get("name")).contains("数码产品", "日化", "药品");
        assertThat(list).filteredOn(m -> "药品".equals(m.get("name")))
                .extracting(m -> m.get("defaultYears")).containsExactly(0);

        getJson("/api/config", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.consumption_window_days").value("90"))
                .andExpect(jsonPath("$.data.residual_rate").value("0.05"));

        putJson("/api/config/currency", "{\"value\":\"$\"}", token).andExpect(status().isOk());
        getJson("/api/config", token)
                .andExpect(jsonPath("$.data.currency").value("$"));
    }

    @Test
    @DisplayName("反馈：匿名可提交；列表需登录；空内容拒绝")
    void feedbackFlow() throws Exception {
        postJson("/api/feedback",
                "{\"category\":\"bug\",\"content\":\"集成测试反馈内容\",\"contact\":\"tester@example.com\"}", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("open"))
                .andExpect(jsonPath("$.data.id").isNumber());

        getJson("/api/feedback", null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("E4010"));

        String token = adminToken();
        MvcResult list = getJson("/api/feedback", token).andExpect(status().isOk()).andReturn();
        List<Map<String, Object>> rows = JsonPath.read(body(list), "$.data");
        assertThat(rows).anySatisfy(m -> assertThat(m.get("content")).isEqualTo("集成测试反馈内容"));

        postJson("/api/feedback", "{\"category\":\"bug\",\"content\":\"  \"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1001"));
    }

    @Test
    @DisplayName("启动补算生成的预测提醒可查询")
    void startupReminders() throws Exception {
        String token = adminToken();
        MvcResult res = getJson("/api/reminders", token).andExpect(status().isOk()).andReturn();
        List<Map<String, Object>> rows = JsonPath.read(body(res), "$.data");
        assertThat(rows).anySatisfy(m -> {
            assertThat(((Number) m.get("itemId")).longValue()).isEqualTo(1L);
            assertThat(m.get("type")).isEqualTo("predicted_restock");
            assertThat(m.get("level")).isEqualTo("warn");
            assertThat(m.get("status")).isEqualTo("pending");
        });
    }

    @Test
    @DisplayName("备份导出与导入：导入位置/物品同时写入历史版本")
    void backupExportAndImport() throws Exception {
        String token = adminToken();

        MvcResult exported = getJson("/api/backup/export", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.schemaVersion").value(1))
                .andReturn();
        assertThat((List<?>) read(exported, "$.data.locations")).isNotEmpty();
        assertThat((List<?>) read(exported, "$.data.items")).isNotEmpty();
        assertThat((List<?>) read(exported, "$.data.stockTxns")).isNotEmpty();

        String payload = """
                {"locations":[{"code":"H01.R09","name":"阳台","level":"R"}],
                 "items":[{"name":"导入物品X","categoryId":7,"qty":2,"unit":"个","locationCode":"H01.R09"}]}
                """;
        postJson("/api/backup/import", payload, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.importedLocations").value(1))
                .andExpect(jsonPath("$.data.importedItems").value(1))
                .andExpect(jsonPath("$.data.failed").value(0));

        MvcResult tree = getJson("/api/locations/tree", token).andExpect(status().isOk()).andReturn();
        List<String> codes = JsonPath.read(body(tree), "$..code");
        assertThat(codes).contains("H01.R09");

        MvcResult search = getJson("/api/search?keyword=导入物品X", token)
                .andExpect(status().isOk()).andReturn();
        List<Map<String, Object>> found = JsonPath.read(body(search), "$.data");
        assertThat(found).hasSize(1);
        long newId = ((Number) found.get(0).get("id")).longValue();

        List<Map<String, Object>> history = JsonPath.read(
                body(getJson("/api/temporal/items/" + newId + "/history", token).andReturn()), "$.data");
        assertThat(history).hasSize(1);
        assertThat(history.get(0).get("changeType")).isEqualTo("INSERT");
        assertThat(history.get(0).get("changedBy")).isEqualTo("admin");

        // 缺位置的导入项计入 failed
        postJson("/api/backup/import",
                "{\"items\":[{\"name\":\"无位置导入\",\"categoryId\":7,\"qty\":1,\"unit\":\"个\",\"locationCode\":\"H99.R01\"}]}",
                token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.failed").value(1));
    }
}
