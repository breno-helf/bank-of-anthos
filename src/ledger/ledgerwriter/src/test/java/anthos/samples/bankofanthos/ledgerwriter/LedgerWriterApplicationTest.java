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

package anthos.samples.bankofanthos.ledgerwriter;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import io.micrometer.stackdriver.StackdriverMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

class LedgerWriterApplicationTest {

    private final LedgerWriterApplication ledgerWriterApplication =
            new LedgerWriterApplication();

    @Test
    @DisplayName("The RestTemplate bean is created")
    void restTemplateBeanIsCreated() {
        // When
        final RestTemplate restTemplate =
                ledgerWriterApplication.restTemplate();

        // Then
        assertNotNull(restTemplate);
    }

    @Test
    @DisplayName("Given metrics export is disabled, " +
            "the Stackdriver meter registry bean is created")
    void stackdriverMeterRegistryBeanIsCreated() {
        // When
        final StackdriverMeterRegistry meterRegistry =
                LedgerWriterApplication.stackdriver();

        // Then
        assertNotNull(meterRegistry);
        meterRegistry.close();
    }

    @Test
    @DisplayName("The shutdown hook completes without error")
    void destroyCompletesWithoutError() {
        // When, Then
        assertDoesNotThrow(() -> {
            ledgerWriterApplication.destroy();
        });
    }
}
