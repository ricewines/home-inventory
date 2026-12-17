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

/** 时态能力集成测试：系统时间版本、业务时点库存、位置/配置历史与预测快照。 */
class TemporalApiTest extends ApiTestSupport {

    @Test
    @DisplayName("物品历史版本：新增/编辑各生成一条，旧版本闭合，新版本开放")
    void itemHistoryVersions() throws Exception {
        String token = adminToken();

        MvcResult created = postJson("/api/items", """
                {"name":"时态测试物品","categoryId":7,"qty":5,"unit":"个","locationCode":"H01.R02.Z02","price":10}
                """, token).andExpect(status().isOk()).andReturn();
        long id = ((Number) read(created, "$.data.id")).longValue();

        List<Map<String, Object>> first = JsonPath.read(
                body(getJson("/api/temporal/items/" + id + "/history", token)
                        .andExpect(status().isOk()).andReturn()), "$.data");
        assertThat(first).hasSize(1);
        assertThat(first.get(0).get("changeType")).isEqualTo("INSERT");
        assertThat(first.get(0).get("changedBy")).isEqualTo("admin");
        assertThat(first.get(0).get("validTo")).isNull();
        assertThat(first.get(0).get("validFrom")).isNotNull();
        assertThat(((Map<?, ?>) first.get(0).get("snapshot")).get("name")).isEqualTo("时态测试物品");

        patchJson("/api/items/" + id, "{\"name\":\"时态测试物品V2\",\"qty\":8}", token)
                .andExpect(status().isOk());

        List<Map<String, Object>> history = JsonPath.read(
                body(getJson("/api/temporal/items/" + id + "/history", token).andReturn()), "$.data");
        assertThat(history).hasSize(2);
        assertThat(history.get(0).get("changeType")).isEqualTo("INSERT");
        assertThat(history.get(0).get("validTo")).isNotNull();
        assertThat(history.get(1).get("changeType")).isEqualTo("UPDATE");
        assertThat(history.get(1).get("validTo")).isNull();
        assertThat(((Map<?, ?>) history.get(1).get("snapshot")).get("name")).isEqualTo("时态测试物品V2");
        assertThat(((Number) ((Map<?, ?>) history.get(1).get("snapshot")).get("qty")).doubleValue()).isEqualTo(8.0);

        // 业务时点：今天结束时看到最新版本，库存 = 初始 +5 与编辑差额 +3 = 8
        MvcResult todaySnap = getJson("/api/temporal/items/" + id + "?asOf=" + today(), token)
                .andExpect(status().isOk())
                .andReturn();
        assertThat((String) read(todaySnap, "$.data.changeType")).isEqualTo("UPDATE");
        assertThat(((Number) read(todaySnap, "$.data.qtyAsOf")).doubleValue()).isEqualTo(8.0);
        assertThat((String) read(todaySnap, "$.data.snapshot.name")).isEqualTo("时态测试物品V2");

        // 昨天尚不存在该物品
        getJson("/api/temporal/items/" + id + "?asOf=" + todayPlus(-1), token)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("E2000"));
    }

    @Test
    @DisplayName("业务时间库存：按 biz_date 汇总流水，可回看历史业务日库存")
    void stockAsOfByBusinessDate() throws Exception {
        String token = adminToken();

        // 种子洗衣液：-90 天入库 4 瓶，-45 天出库 3 瓶，当前 1 瓶
        assertThat(qtyAsOf(token, 3L, todayPlus(-100))).isEqualTo(0.0);
        assertThat(qtyAsOf(token, 3L, todayPlus(-60))).isEqualTo(4.0);
        assertThat(qtyAsOf(token, 3L, todayPlus(-10))).isEqualTo(1.0);
        assertThat(qtyAsOf(token, 3L, today())).isEqualTo(1.0);

        // 种子牛奶：-20 天入库 8 盒，-5 天出库 6 盒
        assertThat(qtyAsOf(token, 2L, todayPlus(-10))).isEqualTo(8.0);
        assertThat(qtyAsOf(token, 2L, today())).isEqualTo(2.0);

        // 补录一笔昨天的出库后，昨日时点库存同步反映（业务时间可回填）
        postJson("/api/items/3/stock",
                "{\"delta\":-1,\"txnType\":\"out\",\"note\":\"补录昨日领用\",\"bizDate\":\"" + todayPlus(-1) + "\"}", token)
                .andExpect(status().isOk());
        assertThat(qtyAsOf(token, 3L, todayPlus(-1))).isEqualTo(0.0);
        // 前天时点不受影响
        assertThat(qtyAsOf(token, 3L, todayPlus(-2))).isEqualTo(1.0);
    }

    private double qtyAsOf(String token, long itemId, String asOf) throws Exception {
        MvcResult res = getJson("/api/temporal/items/" + itemId + "?asOf=" + asOf, token)
                .andExpect(status().isOk())
                .andReturn();
        return ((Number) read(res, "$.data.qtyAsOf")).doubleValue();
    }

    @Test
    @DisplayName("某业务日全部在册物品：包含种子物品及其当日库存")
    void itemsAsOfList() throws Exception {
        String token = adminToken();
        MvcResult res = getJson("/api/temporal/items?asOf=" + today(), token)
                .andExpect(status().isOk())
                .andReturn();
        List<Map<String, Object>> rows = JsonPath.read(body(res), "$.data");
        assertThat(rows).hasSizeGreaterThanOrEqualTo(4);

        Map<String, Object> paper = rows.stream()
                .filter(m -> ((Number) m.get("itemId")).longValue() == 1L)
                .findFirst().orElseThrow();
        assertThat(((Number) paper.get("qtyAsOf")).doubleValue()).isEqualTo(1.0);
        assertThat(paper.get("asOf")).isEqualTo(today());
        assertThat(paper.get("snapshot")).isNotNull();
    }

    @Test
    @DisplayName("位置时态：改名回看旧名；新建位置只在创建后可见；删除后不再出现在时点树")
    void locationTemporalTree() throws Exception {
        String token = adminToken();

        // 新建位置 → 改名 → 删除（空位置可删）
        postJson("/api/locations", "{\"parentCode\":\"H01.R02.Z02\",\"name\":\"时态测试柜\"}", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("H01.R02.Z02.C01"));
        patchJson("/api/locations/H01.R02.Z02.C01", "{\"name\":\"时态测试柜改名\"}", token)
                .andExpect(status().isOk());

        // 基线位置改名
        patchJson("/api/locations/H01.R02.Z02", "{\"name\":\"杂物柜\"}", token)
                .andExpect(status().isOk());

        List<Map<String, Object>> todayTree = treeAsOf(token, today());
        Map<String, Object> storageToday = todayTree.stream()
                .filter(n -> "H01.R02.Z02".equals(n.get("code"))).findFirst().orElseThrow();
        assertThat(storageToday.get("name")).isEqualTo("杂物柜");
        Map<String, Object> createdToday = todayTree.stream()
                .filter(n -> "H01.R02.Z02.C01".equals(n.get("code"))).findFirst().orElseThrow();
        assertThat(createdToday.get("name")).isEqualTo("时态测试柜改名");

        List<Map<String, Object>> yesterdayTree = treeAsOf(token, todayPlus(-1));
        Map<String, Object> storageYesterday = yesterdayTree.stream()
                .filter(n -> "H01.R02.Z02".equals(n.get("code"))).findFirst().orElseThrow();
        assertThat(storageYesterday.get("name")).isEqualTo("储物柜");
        assertThat(yesterdayTree).noneMatch(n -> "H01.R02.Z02.C01".equals(n.get("code")));

        // 删除新位置后，今天时点树也不再包含（墓碑行被排除）
        deleteReq("/api/locations/H01.R02.Z02.C01", token).andExpect(status().isOk());
        List<Map<String, Object>> afterDelete = treeAsOf(token, today());
        assertThat(afterDelete).noneMatch(n -> "H01.R02.Z02.C01".equals(n.get("code")));
        assertThat(afterDelete).anyMatch(n -> "H01.R02.Z02".equals(n.get("code")));
    }

    private List<Map<String, Object>> treeAsOf(String token, String asOf) throws Exception {
        MvcResult res = getJson("/api/temporal/locations/tree?asOf=" + asOf, token)
                .andExpect(status().isOk())
                .andReturn();
        List<Map<String, Object>> roots = JsonPath.read(body(res), "$.data");
        List<Map<String, Object>> flat = new java.util.ArrayList<>();
        collectNodes(roots, flat);
        return flat;
    }

    @SuppressWarnings("unchecked")
    private void collectNodes(List<Map<String, Object>> nodes, List<Map<String, Object>> out) {
        if (nodes == null) return;
        for (Map<String, Object> n : nodes) {
            out.add(n);
            collectNodes((List<Map<String, Object>>) n.get("children"), out);
        }
    }

    @Test
    @DisplayName("配置时态：修改后可查询历史时点值、版本列表与操作人；失败修改不留历史")
    void configTemporal() throws Exception {
        String token = adminToken();

        putJson("/api/config/consumption_alert_days", "{\"value\":\"10\"}", token)
                .andExpect(status().isOk());

        getJson("/api/config", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.consumption_alert_days").value("10"));

        getJson("/api/temporal/config?asOf=" + todayPlus(-1), token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.consumption_alert_days").value("7"));
        getJson("/api/temporal/config?asOf=" + today(), token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.consumption_alert_days").value("10"));

        List<Map<String, Object>> history = JsonPath.read(
                body(getJson("/api/temporal/config/consumption_alert_days/history", token)
                        .andExpect(status().isOk()).andReturn()), "$.data");
        assertThat(history).hasSize(2);
        assertThat(history.get(0).get("value")).isEqualTo("7");
        assertThat(history.get(0).get("validTo")).isNotNull();
        assertThat(history.get(1).get("value")).isEqualTo("10");
        assertThat(history.get(1).get("changeType")).isEqualTo("UPDATE");
        assertThat(history.get(1).get("changedBy")).isEqualTo("admin");
        assertThat(history.get(1).get("validTo")).isNull();

        // T_scan <= L/2：L=10 时 6 天应被拒绝，且不产生历史版本
        putJson("/api/config/scan_interval_days", "{\"value\":\"6\"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1000"));
        List<Map<String, Object>> scanHistory = JsonPath.read(
                body(getJson("/api/temporal/config/scan_interval_days/history", token).andReturn()), "$.data");
        assertThat(scanHistory).hasSize(1);
        assertThat(scanHistory.get(0).get("value")).isEqualTo("1");

        // 合法值 5 天可写入
        putJson("/api/config/scan_interval_days", "{\"value\":\"5\"}", token)
                .andExpect(status().isOk());
        getJson("/api/config", token)
                .andExpect(jsonPath("$.data.scan_interval_days").value("5"));
    }

    @Test
    @DisplayName("消耗预测每日快照：同日唯一，可按日期区间查询")
    void consumptionSnapshots() throws Exception {
        String token = adminToken();

        postJson("/api/consumption/recalc?trigger=manual", "{}", token).andExpect(status().isOk());

        List<Map<String, Object>> todayRows = JsonPath.read(
                body(getJson("/api/temporal/consumption/1/snapshots?from=" + today() + "&to=" + today(), token)
                        .andExpect(status().isOk()).andReturn()), "$.data");
        assertThat(todayRows).hasSize(1);
        Map<String, Object> snap = todayRows.get(0);
        assertThat(snap.get("snapshotDate")).isEqualTo(today());
        assertThat(snap.get("status")).isEqualTo("predicted");
        assertThat(((Number) snap.get("dailyRate")).doubleValue()).isEqualTo(0.367);
        assertThat(((Number) snap.get("daysLeft")).intValue()).isEqualTo(2);

        // 再次重算仍是同一条（同一物品同一业务日唯一）
        postJson("/api/consumption/recalc?trigger=manual", "{}", token).andExpect(status().isOk());
        List<Map<String, Object>> again = JsonPath.read(
                body(getJson("/api/temporal/consumption/1/snapshots?from=" + today() + "&to=" + today(), token)
                        .andReturn()), "$.data");
        assertThat(again).hasSize(1);

        getJson("/api/temporal/consumption/1/snapshots?from=" + todayPlus(1), token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    @DisplayName("时点参数非法或缺失返回 400 E1000")
    void invalidAsOfParameter() throws Exception {
        String token = adminToken();
        getJson("/api/temporal/items?asOf=not-a-date", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1000"));
        getJson("/api/temporal/items", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1000"));
        getJson("/api/temporal/locations/tree?asOf=", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1000"));
    }
}
