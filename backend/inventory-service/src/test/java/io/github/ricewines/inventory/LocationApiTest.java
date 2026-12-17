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

/** 五级位置接口集成测试：位置树、自动编码、改名、删除约束。 */
class LocationApiTest extends ApiTestSupport {

    private List<String> allCodes(String token) throws Exception {
        MvcResult res = getJson("/api/locations/tree", token).andExpect(status().isOk()).andReturn();
        return JsonPath.read(body(res), "$.data..code");
    }

    @Test
    @DisplayName("位置树与按位置查物品")
    void treeAndItems() throws Exception {
        String token = adminToken();

        getJson("/api/locations/tree", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].code").value("H01"))
                .andExpect(jsonPath("$.data[0].name").value("我的家"))
                .andExpect(jsonPath("$.data[0].children").isArray());

        assertThat(allCodes(token)).contains("H01.R01", "H01.R02.Z02", "H01.R01.Z01.C01.S01");

        MvcResult items = getJson("/api/locations/H01.R02.Z02/items", token)
                .andExpect(status().isOk()).andReturn();
        List<Map<String, Object>> list = JsonPath.read(body(items), "$.data");
        assertThat(list).extracting(m -> ((Number) m.get("id")).longValue()).contains(1L, 3L);
    }

    @Test
    @DisplayName("新增位置：按父级下一层自动编号，连续新增递增，末级不可再加")
    void createLocationCodes() throws Exception {
        String token = adminToken();

        postJson("/api/locations", "{\"parentCode\":\"H01.R02.Z02\",\"name\":\"亚麻柜\"}", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("H01.R02.Z02.C01"))
                .andExpect(jsonPath("$.data.level").value("C"));

        postJson("/api/locations", "{\"parentCode\":\"H01.R02.Z02\",\"name\":\"药品柜\"}", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("H01.R02.Z02.C02"));

        // 末级 S 不允许继续添加
        postJson("/api/locations", "{\"parentCode\":\"H01.R01.Z01.C01.S01\",\"name\":\"越界\"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1001"));

        postJson("/api/locations", "{\"parentCode\":\"H01.R99\",\"name\":\"父级不存在\"}", token)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("E2000"));

        postJson("/api/locations", "{\"parentCode\":\"H01.R02.Z02\",\"name\":\" \"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1001"));
    }

    @Test
    @DisplayName("位置改名、删除约束与删除后编码不复用")
    void renameAndRemove() throws Exception {
        String token = adminToken();

        patchJson("/api/locations/H01.R02.Z02", "{\"name\":\"杂物柜\"}", token)
                .andExpect(status().isOk());
        getJson("/api/locations/tree", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$..name").value(org.hamcrest.Matchers.hasItem("杂物柜")));

        patchJson("/api/locations/H01.R02.Z02", "{\"name\":\"\"}", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1001"));
        patchJson("/api/locations/H01.R99", "{\"name\":\"不存在\"}", token)
                .andExpect(status().isNotFound());

        // 位置下仍有物品：禁止删除
        deleteReq("/api/locations/H01.R02.Z02", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1001"));
        // 房屋级禁止删除
        deleteReq("/api/locations/H01", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1001"));
        // 有子位置：禁止删除
        deleteReq("/api/locations/H01.R02", token)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E1001"));

        // 新建 C01 → 删除 → 再新建仍取 C02（编号删除后不回收）
        postJson("/api/locations", "{\"parentCode\":\"H01.R02.Z02\",\"name\":\"临时柜\"}", token)
                .andExpect(jsonPath("$.data.code").value("H01.R02.Z02.C01"));
        deleteReq("/api/locations/H01.R02.Z02.C01", token).andExpect(status().isOk());
        assertThat(allCodes(token)).doesNotContain("H01.R02.Z02.C01");

        postJson("/api/locations", "{\"parentCode\":\"H01.R02.Z02\",\"name\":\"新柜\"}", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("H01.R02.Z02.C02"));
    }
}
