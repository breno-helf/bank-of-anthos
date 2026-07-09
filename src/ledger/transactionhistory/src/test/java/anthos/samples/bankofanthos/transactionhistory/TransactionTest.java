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

import java.lang.reflect.Field;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TransactionTest {

    private Transaction transaction;

    private static final long TRANSACTION_ID = 42L;
    private static final String FROM_ACCOUNT = "1111111111";
    private static final String FROM_ROUTING = "123456789";
    private static final String TO_ACCOUNT = "2222222222";
    private static final String TO_ROUTING = "987654321";
    private static final Integer AMOUNT = 12345;

    private static void setField(Object target, String name, Object value)
            throws Exception {
        Field field = Transaction.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    @BeforeEach
    void setUp() throws Exception {
        transaction = new Transaction();
        setField(transaction, "transactionId", TRANSACTION_ID);
        setField(transaction, "fromAccountNum", FROM_ACCOUNT);
        setField(transaction, "fromRoutingNum", FROM_ROUTING);
        setField(transaction, "toAccountNum", TO_ACCOUNT);
        setField(transaction, "toRoutingNum", TO_ROUTING);
        setField(transaction, "amount", AMOUNT);
    }

    @Test
    @DisplayName("Getters return the values populated on the entity")
    void gettersReturnPopulatedValues() {
        assertEquals(TRANSACTION_ID, transaction.getTransactionId());
        assertEquals(FROM_ACCOUNT, transaction.getFromAccountNum());
        assertEquals(FROM_ROUTING, transaction.getFromRoutingNum());
        assertEquals(TO_ACCOUNT, transaction.getToAccountNum());
        assertEquals(TO_ROUTING, transaction.getToRoutingNum());
        assertEquals(AMOUNT, transaction.getAmount());
    }

    @Test
    @DisplayName("toString formats the amount in dollars between the accounts")
    void toStringFormatsAmountInDollars() {
        // 12345 cents == $123.45
        assertEquals("1111111111->$123.45->2222222222",
                transaction.toString());
    }
}
