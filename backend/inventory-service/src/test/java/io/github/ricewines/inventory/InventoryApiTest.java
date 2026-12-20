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

/** 物品台账、编辑、归档、库存调整与流水接口集成测试。 */
class InventoryApiTest extends ApiTestSupport {

    private static final String NEW_ITEM = """
            {"name":"测试抽纸","categoryId":7,"qty":2,"unit":"提","locationCode":"H01.R02.Z02",
             "price":25.5,"purchaseDate":"2026-11-01","expiryDate":"2027-11-01",
             "lowStock":2,"targetStock":6}
            """;

    @Test
    @DisplayName("列表与检索：种子数据可查，按关键字/位置/分类过滤")
    void listAndSearch() throws Exception {
        String token = adminToken();

        MvcResult all = getJson("/api/items?page=1&size=50", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("0"))
                .andReturn();
        assertThat((Integer) read(all, "$.data.total")).isGreaterThanOrEqualTo(4);

        MvcResult byKeyword = getJson("/api/items?keyword=抽纸", token).andExpect(status().isOk()).andReturn();
        List<Map<String, Object>> items = JsonPath.read(body(byKeyword), "$.data.items");
        assertThat(items).extracting(m -> m.get("name")).contains("抽纸");

        MvcResult byLocation = getJson("/api/items?locationCode=H01.R02", token).andReturn();
        List<Map<String, Object>> inRoom = JsonPath.read(body(byLocation), "$.data.items");
        assertThat(inRoom).extracting(m -> ((Number) m.get("id")).longValue())
                .contains(1L, 2L, 3L);

        MvcResult byCategory = getJson("/api/items?categoryId=6", token).andReturn();
        List<Map<String, Object>> milk = JsonPath.read(body(byCategory), "$.data.items");
        assertThat(milk).extracting(m -> m.get("name")).containsExactly("牛奶");

        MvcResult search = getJson("/api/search?keyword=抽纸", token)
                .andExpect(status().isOk()).andReturn();
        List<Map<String, Object>> found = JsonPath.read(body(search), "$.data");
        assertThat(found).isNotEmpty();
        assertThat(found).extracting(m -> m.get("name")).contains("抽纸");

        getJson("/api/search?keyword=", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    @DisplayName("新增物品：参数校验（名称/分类/数量/日期/位置）与成功创建")
    void createValidationAndSuccess() throws Exception {
        String token = adminToken();

        postJson("/api/items", "{\"name\":\"\",\"categoryId\":7,\"qty\":1,\"unit\":\"提\",\"locationCode\":\"H01.R02.Z02\"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1001"));

        postJson("/api/items", "{\"name\":\"无分类\",\"qty\":1,\"unit\":\"提\",\"locationCode\":\"H01.R02.Z02\"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1001"));

        postJson("/api/items", "{\"name\":\"负库存\",\"categoryId\":7,\"qty\":-1,\"unit\":\"提\",\"locationCode\":\"H01.R02.Z02\"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1003"));

        postJson("/api/items", "{\"name\":\"日期倒挂\",\"categoryId\":7,\"qty\":1,\"unit\":\"提\",\"locationCode\":\"H01.R02.Z02\","
                        + "\"purchaseDate\":\"2026-11-01\",\"expiryDate\":\"2026-10-01\"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1002"));

        postJson("/api/items", "{\"name\":\"日期格式错\",\"categoryId\":7,\"qty\":1,\"unit\":\"提\",\"locationCode\":\"H01.R02.Z02\","
                        + "\"expiryDate\":\"2026/12/01\"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1000"));

        postJson("/api/items", "{\"name\":\"位置不存在\",\"categoryId\":7,\"qty\":1,\"unit\":\"提\",\"locationCode\":\"H99.R01\"}", token)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("E2000"));

        MvcResult created = postJson("/api/items", NEW_ITEM, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("0"))
                .andExpect(jsonPath("$.data.name").value("测试抽纸"))
                .andExpect(jsonPath("$.data.status").value("active"))
                // 口径回归：qty=2 恰好等于 lowStock=2，新口径下应为 normal（数量 < 安全库存才算低）
                .andExpect(jsonPath("$.data.stockStatus").value("normal"))
                .andReturn();
        Number id = read(created, "$.data.id");
        assertThat(id.longValue()).isPositive();
        assertThat(((Number) read(created, "$.data.qty")).doubleValue()).isEqualTo(2.0);

        MvcResult detail = getJson("/api/items/" + id.longValue(), token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.locationCode").value("H01.R02.Z02"))
                .andReturn();
        // 新增即有一条初始入库流水
        List<Map<String, Object>> txns = JsonPath.read(body(getJson("/api/items/" + id.longValue() + "/txns", token)
                .andExpect(status().isOk()).andReturn()), "$.data");
        assertThat(txns).hasSize(1);
        assertThat(txns.get(0).get("txnType")).isEqualTo("in");
        assertThat(txns.get(0).get("bizDate")).isEqualTo(today());
        assertThat(body(detail)).contains("测试抽纸");
    }

    @Test
    @DisplayName("编辑与归档：修改字段、数量差额写流水、归档后默认列表不可见")
    void editAndArchive() throws Exception {
        String token = adminToken();
        Number id = read(postJson("/api/items", NEW_ITEM, token).andExpect(status().isOk()).andReturn(), "$.data.id");

        patchJson("/api/items/" + id.longValue(),
                "{\"name\":\"测试抽纸二代\",\"brand\":\"清风\",\"qty\":5}", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("测试抽纸二代"))
                .andExpect(jsonPath("$.data.brand").value("清风"))
                .andReturn();

        List<Map<String, Object>> txns = JsonPath.read(body(getJson("/api/items/" + id.longValue() + "/txns", token)
                .andExpect(status().isOk()).andReturn()), "$.data");
        // 初始 +2，编辑 +3（差额流水）
        assertThat(txns).hasSize(2);
        assertThat(((Number) txns.get(0).get("qtyDelta")).doubleValue()).isEqualTo(3.0);
        assertThat(txns.get(0).get("note")).isEqualTo("手工修数");

        deleteReq("/api/items/" + id.longValue(), token).andExpect(status().isOk());

        MvcResult active = getJson("/api/items?keyword=测试抽纸二代", token).andExpect(status().isOk()).andReturn();
        assertThat((Integer) read(active, "$.data.total")).isZero();

        MvcResult archived = getJson("/api/items?keyword=测试抽纸二代&status=archived", token).andReturn();
        assertThat((Integer) read(archived, "$.data.total")).isEqualTo(1);

        getJson("/api/items/999999", token)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("E2000"));
    }

    @Test
    @DisplayName("库存调整：超领拦截、出库扣减、盘点倒推、业务日期回填与未来日期校验")
    void adjustStockFlow() throws Exception {
        String token = adminToken();

        // 牛奶当前库存 2，领用 5 应被拦截
        postJson("/api/items/2/stock", "{\"delta\":-5,\"txnType\":\"out\",\"note\":\"超领\"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1003"));

        // 出库 1，回填业务日期
        postJson("/api/items/2/stock", "{\"delta\":-1,\"txnType\":\"out\",\"note\":\"领用\",\"bizDate\":\"2026-12-10\"}", token)
                .andExpect(status().isOk());
        MvcResult detail = getJson("/api/items/2", token).andExpect(status().isOk()).andReturn();
        assertThat(((Number) read(detail, "$.data.qty")).doubleValue()).isEqualTo(1.0);

        List<Map<String, Object>> txns = JsonPath.read(body(getJson("/api/items/2/txns", token).andReturn()), "$.data");
        assertThat(txns.get(0).get("txnType")).isEqualTo("out");
        assertThat(((Number) txns.get(0).get("qtyDelta")).doubleValue()).isEqualTo(-1.0);
        assertThat(((Number) txns.get(0).get("qtyAfter")).doubleValue()).isEqualTo(1.0);
        assertThat(txns.get(0).get("bizDate")).isEqualTo("2026-12-10");

        // 盘点倒推：实际剩余 3，系统自动算差额 +2
        postJson("/api/items/2/stock", "{\"qtyAfter\":3,\"note\":\"盘点校准\"}", token)
                .andExpect(status().isOk());
        MvcResult counted = getJson("/api/items/2", token).andReturn();
        assertThat(((Number) read(counted, "$.data.qty")).doubleValue()).isEqualTo(3.0);
        List<Map<String, Object>> after = JsonPath.read(body(getJson("/api/items/2/txns", token).andReturn()), "$.data");
        assertThat(after.get(0).get("txnType")).isEqualTo("in");
        assertThat(((Number) after.get(0).get("qtyDelta")).doubleValue()).isEqualTo(2.0);
        assertThat(after.get(0).get("bizDate")).isEqualTo(today());

        // 业务日期不能晚于今天
        postJson("/api/items/2/stock", "{\"delta\":1,\"bizDate\":\"" + todayPlus(1) + "\"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1000"));
    }
}
