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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.mockito.MockitoAnnotations.openMocks;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.stubbing.Answer;
import org.springframework.web.client.ResourceAccessException;

class LedgerReaderTest {

    private LedgerReader ledgerReader;

    @Mock
    private TransactionRepository dbRepo;

    private static final String LOCAL_ROUTING_NUM = "123456789";

    @BeforeEach
    void setUp() throws Exception {
        openMocks(this);
        ledgerReader = new LedgerReader();
        setField("dbRepo", dbRepo);
        setField("pollMs", 10);
        setField("localRoutingNum", LOCAL_ROUTING_NUM);
    }

    private void setField(String name, Object value) throws Exception {
        Field field = LedgerReader.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(ledgerReader, value);
    }

    private static Transaction transactionWithId(long id) throws Exception {
        Transaction transaction = new Transaction();
        Field field = Transaction.class.getDeclaredField("transactionId");
        field.setAccessible(true);
        field.set(transaction, id);
        return transaction;
    }

    /**
     * Answer that returns/throws a fixed sequence of latestTransactionId
     * results, one per invocation. After the sequence is exhausted it keeps
     * returning the final value so the background thread stays terminated.
     */
    private static Answer<Long> sequenceAnswer(Object... results) {
        AtomicInteger index = new AtomicInteger(0);
        return invocation -> {
            int i = Math.min(index.getAndIncrement(), results.length - 1);
            Object value = results[i];
            if (value instanceof RuntimeException) {
                throw (RuntimeException) value;
            }
            return (Long) value;
        };
    }

    private void waitForThreadToStop() throws InterruptedException {
        for (int i = 0; i < 200 && ledgerReader.isAlive(); i++) {
            Thread.sleep(10);
        }
    }

    @Test
    @DisplayName("A null callback is rejected with IllegalStateException")
    void startWithCallbackRejectsNullCallback() {
        assertThrows(IllegalStateException.class,
                () -> ledgerReader.startWithCallback(null));
    }

    @Test
    @DisplayName("isAlive is true before the background thread has started")
    void isAliveTrueBeforeStart() {
        assertTrue(ledgerReader.isAlive());
    }

    @Test
    @DisplayName("New ledger transactions are read and dispatched to the callback")
    void backgroundThreadPollsAndDispatchesNewTransactions() throws Exception {
        // init returns null (no transactions yet -> STARTING id), then a higher
        // remote id triggers a poll, then a transient DB error is tolerated,
        // then a lower id signals the ledger is out of sync and stops the loop.
        when(dbRepo.latestTransactionId()).thenAnswer(sequenceAnswer(
                (Long) null,
                10L,
                new ResourceAccessException("db down"),
                3L));

        LinkedList<Transaction> newTransactions = new LinkedList<>();
        newTransactions.add(transactionWithId(10L));
        when(dbRepo.findLatest(-1L)).thenReturn(newTransactions);

        List<Transaction> processed = Collections.synchronizedList(
                new ArrayList<>());
        ledgerReader.startWithCallback(processed::add);

        waitForThreadToStop();

        // Out-of-sync remote id must have terminated the reader.
        assertFalse(ledgerReader.isAlive());
        assertTrue(processed.stream()
                .anyMatch(t -> t.getTransactionId() == 10L));
    }

    @Test
    @DisplayName("A database error during initialization is tolerated")
    void toleratesDatabaseErrorDuringInitialization() throws Exception {
        when(dbRepo.latestTransactionId()).thenAnswer(sequenceAnswer(
                new ResourceAccessException("db down at init"),
                5L,
                1L));
        when(dbRepo.findLatest(-1L)).thenReturn(
                new LinkedList<>(Arrays.asList(transactionWithId(5L))));

        List<Transaction> processed = Collections.synchronizedList(
                new ArrayList<>());
        ledgerReader.startWithCallback(processed::add);

        waitForThreadToStop();

        assertFalse(ledgerReader.isAlive());
    }
}
