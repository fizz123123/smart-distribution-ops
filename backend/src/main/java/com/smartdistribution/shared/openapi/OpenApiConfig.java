package com.smartdistribution.shared.openapi;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger（OpenAPI）文件的共用設定：標題、JWT 登入方式與分組順序。
 * <p>
 * 頁面在 {@code /swagger-ui.html}；部署環境以 springdoc 的 enabled 設定關閉。
 */
@Configuration
public class OpenApiConfig {

    static final String BEARER_AUTH = "bearerAuth";

    /**
     * 建立 OpenAPI 文件的基本內容，springdoc 會再補上各 controller 的 API。
     *
     * @return OpenAPI 文件基本內容
     */
    @Bean
    public OpenAPI smartDistributionOpenApi() {
        SecurityScheme bearerJwt = new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT");

        return new OpenAPI()
                .info(new Info()
                        .title("Smart Distribution Ops API")
                        .version("v1")
                        .description("先用「" + ApiTags.AUTH + "」的登入 API 取得 accessToken，"
                                + "再按右上角 Authorize 貼上，就能測試其他 API。"))
                .components(new Components().addSecuritySchemes(BEARER_AUTH, bearerJwt))
                //所有 API 都帶上 JWT；登入等公開 API 會忽略它
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH))
                //先列出全部分組，頁面就會照這個順序顯示，而不是照 controller 掃描到的順序
                .tags(ApiTags.DISPLAY_ORDER.stream().map(name -> new Tag().name(name)).toList());
    }
}
