/*
 * Copyright 2020, Google LLC.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package anthos.samples.bankofanthos.transactionhistory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.micrometer.stackdriver.StackdriverConfig;
import io.micrometer.stackdriver.StackdriverMeterRegistry;
import java.lang.reflect.Field;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TransactionHistoryApplicationTest {

    @Test
    @DisplayName("The Stackdriver meter registry bean is constructed")
    void stackdriverBeanIsCreated() {
        StackdriverMeterRegistry registry =
                TransactionHistoryApplication.stackdriver();
        try {
            assertNotNull(registry);
        } finally {
            registry.close();
        }
    }

    @Test
    @DisplayName("The Stackdriver config exposes the expected metadata")
    void stackdriverConfigExposesMetadata() throws Exception {
        StackdriverMeterRegistry registry =
                TransactionHistoryApplication.stackdriver();
        try {
            StackdriverConfig config = extractConfig(registry);
            assertNotNull(config);
            // ENABLE_METRICS is set to "false" in the test environment.
            assertFalse(config.enabled());
            // Unknown keys are not backed by any property source.
            assertNull(config.get("some.unknown.key"));
            assertEquals("k8s_container", config.resourceType());
            // projectId falls back to empty string when not running on GCP.
            assertNotNull(config.projectId());
            // resourceLabels derives the container name from HOSTNAME
            // ("transactionhistory-test" -> "transactionhistory").
            assertEquals("transactionhistory",
                    config.resourceLabels().get("container_name"));
        } finally {
            registry.close();
        }
    }

    @Test
    @DisplayName("PreDestroy hook runs without error")
    void destroyLogsShutdown() {
        TransactionHistoryApplication application =
                new TransactionHistoryApplication();
        // Should complete cleanly; exercises the @PreDestroy hook.
        application.destroy();
    }

    private static StackdriverConfig extractConfig(Object registry)
            throws Exception {
        Class<?> type = registry.getClass();
        while (type != null) {
            for (Field field : type.getDeclaredFields()) {
                if (StackdriverConfig.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    return (StackdriverConfig) field.get(registry);
                }
            }
            type = type.getSuperclass();
        }
        return null;
    }
}
