package com.smartdistribution.shared.openapi;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiDocsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void apiDocsAreOpenWithoutLoginAndDescribeJwtAndGroups() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes." + OpenApiConfig.BEARER_AUTH + ".scheme")
                        .value("bearer"))
                .andExpect(jsonPath("$.tags[0].name").value(ApiTags.AUTH))
                .andExpect(jsonPath("$.paths['/api/v1/sales-orders'].get.tags", hasItem(ApiTags.SALES_ORDER)))
                //Pageable 拆成個別查詢參數
                .andExpect(jsonPath("$.paths['/api/v1/sales-orders'].get.parameters[*].name", hasItem("page")));
    }

    @Test
    void swaggerPageIsOpenWithoutLogin() throws Exception {
        //swagger-ui.html 會轉址到真正的頁面；沒開放的話會是 401
        mockMvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection());
    }
}
