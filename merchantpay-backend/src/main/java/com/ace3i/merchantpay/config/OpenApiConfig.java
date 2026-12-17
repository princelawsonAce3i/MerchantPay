package com.ace3i.merchantpay.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI merchantPayOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("MerchantPay API")
                        .version("v1 (POC)")
                        .description("API d'encaissement marchand par QR Code. "
                                + "Le PSP est actuellement SIMULÉ ; l'adaptateur PI-SPI sera ajouté après lecture "
                                + "de la documentation officielle."))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }
}
