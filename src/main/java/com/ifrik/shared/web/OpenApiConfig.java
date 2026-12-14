package com.ifrik.shared.web;

import com.ifrik.shared.Actor;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Contrat OpenAPI publié sur /v3/api-docs et lisible sur /swagger-ui.html (ADR 0001, AC-10). */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    static {
        // L'utilisateur courant est injecté depuis le jeton, ce n'est pas un paramètre de requête.
        SpringDocUtils.getConfig().addRequestWrapperToIgnore(Actor.class);
    }

    @Bean
    OpenAPI ifrikOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("API IFRIK (démonstration)")
                        .version("v1")
                        .description("Transferts Tchad et Cameroun, KYC simulé. Toutes les données sont fictives. "
                                + "Erreurs au format Problem Details avec une propriété « code » stable."))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }
}
