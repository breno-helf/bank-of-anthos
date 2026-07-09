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

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TransactionTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final String FROM_ACCOUNT_NUM = "1234567890";
    private static final String FROM_ROUTING_NUM = "123456789";
    private static final String TO_ACCOUNT_NUM = "5678901234";
    private static final String TO_ROUTING_NUM = "567891234";
    private static final String REQUEST_UUID = "a1b2c3d4";
    private static final int AMOUNT = 1250;

    private Transaction deserialize(String json) throws Exception {
        return objectMapper.readValue(json, Transaction.class);
    }

    @Test
    @DisplayName("Given a JSON transaction request, " +
            "all fields are mapped to the transaction")
    void deserializeMapsAllFields() throws Exception {
        // Given
        final String json = String.format(
                "{\"fromAccountNum\":\"%s\",\"fromRoutingNum\":\"%s\"," +
                "\"toAccountNum\":\"%s\",\"toRoutingNum\":\"%s\"," +
                "\"amount\":%d,\"uuid\":\"%s\"}",
                FROM_ACCOUNT_NUM, FROM_ROUTING_NUM,
                TO_ACCOUNT_NUM, TO_ROUTING_NUM,
                AMOUNT, REQUEST_UUID);

        // When
        final Transaction transaction = deserialize(json);

        // Then
        assertEquals(FROM_ACCOUNT_NUM, transaction.getFromAccountNum());
        assertEquals(FROM_ROUTING_NUM, transaction.getFromRoutingNum());
        assertEquals(TO_ACCOUNT_NUM, transaction.getToAccountNum());
        assertEquals(TO_ROUTING_NUM, transaction.getToRoutingNum());
        assertEquals(AMOUNT, transaction.getAmount());
        assertEquals(REQUEST_UUID, transaction.getRequestUuid());
        assertEquals(0L, transaction.getTransactionId());
    }

    @Test
    @DisplayName("Given no uuid in the request, " +
            "getRequestUuid returns the empty string")
    void requestUuidDefaultsToEmptyString() throws Exception {
        // Given
        final String json = String.format(
                "{\"fromAccountNum\":\"%s\",\"fromRoutingNum\":\"%s\"," +
                "\"toAccountNum\":\"%s\",\"toRoutingNum\":\"%s\"," +
                "\"amount\":%d}",
                FROM_ACCOUNT_NUM, FROM_ROUTING_NUM,
                TO_ACCOUNT_NUM, TO_ROUTING_NUM, AMOUNT);

        // When
        final Transaction transaction = deserialize(json);

        // Then
        assertEquals("", transaction.getRequestUuid());
    }

    @Test
    @DisplayName("toString formats the amount in dollars " +
            "between sender and receiver")
    void toStringFormatsAmountInDollars() throws Exception {
        // Given
        final String json = String.format(
                "{\"fromAccountNum\":\"%s\",\"fromRoutingNum\":\"%s\"," +
                "\"toAccountNum\":\"%s\",\"toRoutingNum\":\"%s\"," +
                "\"amount\":%d,\"uuid\":\"%s\"}",
                FROM_ACCOUNT_NUM, FROM_ROUTING_NUM,
                TO_ACCOUNT_NUM, TO_ROUTING_NUM,
                AMOUNT, REQUEST_UUID);

        // When
        final Transaction transaction = deserialize(json);

        // Then
        assertEquals(String.format("%s->$%.2f->%s",
                        FROM_ACCOUNT_NUM, 12.50, TO_ACCOUNT_NUM),
                transaction.toString());
    }
}
