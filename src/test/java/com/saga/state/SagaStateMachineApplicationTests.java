package com.saga.state;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// the recovery job must never advance transfers of the developer's database just because tests run
@SpringBootTest(properties = {"saga.recovery.enabled=false", "outbox.enabled=false"})
class SagaStateMachineApplicationTests {

    @Test
    void contextLoads() {
    }

}
