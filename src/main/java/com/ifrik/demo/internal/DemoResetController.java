package com.ifrik.demo.internal;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** N'existe qu'avec le profil demo ET IFRIK_DEMO_RESET_ENABLED=true ; réservé à l'admin (règle d'URL /admin). */
@RestController
@RequestMapping("/api/v1/admin/demo")
@Profile("demo")
@ConditionalOnProperty(name = "ifrik.demo.reset-enabled", havingValue = "true")
@Tag(name = "Admin : démonstration")
class DemoResetController {

    private final DemoResetService reset;

    DemoResetController(DemoResetService reset) {
        this.reset = reset;
    }

    @PostMapping("/reset")
    @Operation(summary = "Remettre la démo à zéro ; tous les utilisateurs doivent se reconnecter")
    Map<String, String> reset() {
        reset.reset();
        return Map.of("status", "RESET", "message",
                "La démonstration a été remise à zéro. Tous les utilisateurs doivent se reconnecter.");
    }
}
