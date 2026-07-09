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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.web.client.ResourceAccessException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.MockitoAnnotations.initMocks;

class LedgerReaderTest {

    private LedgerReader ledgerReader;

    @Mock
    private TransactionRepository dbRepo;

    private static final String LOCAL_ROUTING_NUM = "123456789";

    @BeforeEach
    void setUp() throws Exception {
        initMocks(this);
        ledgerReader = new LedgerReader();
        inject(ledgerReader, "dbRepo", dbRepo);
        inject(ledgerReader, "pollMs", 10);
        inject(ledgerReader, "localRoutingNum", LOCAL_ROUTING_NUM);
    }

    private static void inject(Object target, String field, Object value)
            throws Exception {
        Field f = LedgerReader.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static Transaction transactionWithId(long id) throws Exception {
        Transaction t = new Transaction();
        Field f = Transaction.class.getDeclaredField("transactionId");
        f.setAccessible(true);
        f.set(t, id);
        return t;
    }

    private void awaitThreadDeath() throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (ledgerReader.isAlive() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
    }

    @Test
    @DisplayName("Given a null callback, startWithCallback throws")
    void startWithCallbackThrowsWhenCallbackNull() {
        assertThrows(IllegalStateException.class,
            () -> ledgerReader.startWithCallback(null));
    }

    @Test
    @DisplayName("Before the background thread starts, isAlive returns true")
    void isAliveTrueBeforeStart() {
        assertTrue(ledgerReader.isAlive());
    }

    @Test
    @DisplayName("New transactions are polled and passed to the callback, "
        + "then the reader stops when the remote id falls behind")
    void pollsNewTransactionsAndReactsToOutOfSync() throws Exception {
        // init -> 0, loop1 -> 5 (new, poll), loop2 -> 3 (out of sync, stop)
        when(dbRepo.latestTransactionId()).thenReturn(0L, 5L, 3L);
        when(dbRepo.findLatest(0L)).thenReturn(
            new ArrayList<>(List.of(transactionWithId(4L), transactionWithId(5L))));

        List<Transaction> processed = new CopyOnWriteArrayList<>();
        ledgerReader.startWithCallback(processed::add);

        awaitThreadDeath();

        assertFalse(ledgerReader.isAlive());
        assertEquals(2, processed.size());
        assertEquals(5L, processed.get(1).getTransactionId());
        verify(dbRepo).findLatest(0L);
    }

    @Test
    @DisplayName("Database errors at init and during polling are tolerated")
    void toleratesDatabaseErrors() throws Exception {
        when(dbRepo.latestTransactionId())
            .thenThrow(new ResourceAccessException("init down"))
            .thenReturn(0L)
            .thenThrow(new DataAccessResourceFailureException("loop down"))
            .thenReturn(-5L);
        when(dbRepo.findLatest(anyLong()))
            .thenReturn(Collections.<Transaction>emptyList());

        List<Transaction> processed = new CopyOnWriteArrayList<>();
        ledgerReader.startWithCallback(processed::add);

        awaitThreadDeath();

        assertFalse(ledgerReader.isAlive());
        assertTrue(processed.isEmpty());
    }

    @Test
    @DisplayName("A null latest transaction id is treated as the starting id")
    void nullLatestTransactionIdTreatedAsStart() throws Exception {
        // init -> null (=> -1), loop1 -> -5 (out of sync, stop)
        when(dbRepo.latestTransactionId()).thenReturn(null, -5L);

        ledgerReader.startWithCallback(t -> { });

        awaitThreadDeath();

        assertFalse(ledgerReader.isAlive());
    }
}
