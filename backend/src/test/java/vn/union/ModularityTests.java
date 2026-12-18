package vn.union;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModularityTests {

    static final ApplicationModules MODULES = ApplicationModules.of(UnionApplication.class);

    @Test
    void verifiesModularStructure() {
        MODULES.verify();
    }
}
