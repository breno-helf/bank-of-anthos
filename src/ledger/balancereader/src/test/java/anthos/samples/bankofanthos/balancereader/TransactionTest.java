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

package anthos.samples.bankofanthos.balancereader;

import java.lang.reflect.Field;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TransactionTest {

    private static void set(Transaction t, String field, Object value)
            throws Exception {
        Field f = Transaction.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(t, value);
    }

    private static Transaction sampleTransaction() throws Exception {
        Transaction t = new Transaction();
        set(t, "transactionId", 42L);
        set(t, "fromAccountNum", "1111111111");
        set(t, "fromRoutingNum", "123456789");
        set(t, "toAccountNum", "2222222222");
        set(t, "toRoutingNum", "987654321");
        set(t, "amount", 12345);
        return t;
    }

    @Test
    @DisplayName("Accessors expose the underlying transaction fields")
    void gettersReturnFieldValues() throws Exception {
        Transaction t = sampleTransaction();

        assertEquals(42L, t.getTransactionId());
        assertEquals("1111111111", t.getFromAccountNum());
        assertEquals("123456789", t.getFromRoutingNum());
        assertEquals("2222222222", t.getToAccountNum());
        assertEquals("987654321", t.getToRoutingNum());
        assertEquals(12345, t.getAmount());
    }

    @Test
    @DisplayName("toString renders the amount in dollars between the accounts")
    void toStringFormatsAmountInDollars() throws Exception {
        Transaction t = sampleTransaction();

        assertEquals("1111111111->$123.45->2222222222", t.toString());
    }
}
