package com.ifrik;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/** Les modules ne se parlent que par leurs API publiques, sans cycle (ADR 0001). */
class ModularityTests {

    @Test
    void modulesRespectTheirBoundaries() {
        ApplicationModules.of(IfrikApplication.class).verify();
    }
}
