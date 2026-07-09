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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.google.common.cache.CacheStats;
import com.google.common.cache.LoadingCache;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.lang.Nullable;
import io.micrometer.stackdriver.StackdriverConfig;
import io.micrometer.stackdriver.StackdriverMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.MockitoAnnotations.initMocks;

/**
 * Exercises the ledger callback registered by the controller constructor,
 * which keeps cached balances in sync with incoming transactions.
 */
class BalanceReaderControllerCallbackTest {

    @Mock
    private LedgerReader ledgerReader;
    @Mock
    private LoadingCache<String, Long> cache;
    @Mock
    private CacheStats stats;
    @Mock
    private Clock clock;

    private static final String LOCAL_ROUTING_NUM = "123456789";
    private static final String OTHER_ROUTING_NUM = "999999999";
    private static final String VERSION = "v0.2.0";
    private static final String CACHED_ACCT = "1111111111";
    private static final String OTHER_ACCT = "2222222222";
    private static final String UNCACHED_ACCT = "3333333333";

    private ConcurrentMap<String, Long> backingMap;
    private LedgerReaderCallback callback;

    @BeforeEach
    void setUp() {
        initMocks(this);
        StackdriverMeterRegistry meterRegistry =
            new StackdriverMeterRegistry(new StackdriverConfig() {
                @Override
                public boolean enabled() {
                    return false;
                }

                @Override
                public String projectId() {
                    return "test";
                }

                @Override
                @Nullable
                public String get(String key) {
                    return null;
                }
            }, clock);

        backingMap = new ConcurrentHashMap<>();
        when(cache.stats()).thenReturn(stats);
        when(cache.asMap()).thenReturn(backingMap);

        new BalanceReaderController(ledgerReader, mock(com.auth0.jwt.JWTVerifier.class),
            meterRegistry, cache, LOCAL_ROUTING_NUM, VERSION);

        ArgumentCaptor<LedgerReaderCallback> captor =
            ArgumentCaptor.forClass(LedgerReaderCallback.class);
        verify(ledgerReader).startWithCallback(captor.capture());
        callback = captor.getValue();
    }

    private Transaction transaction(String fromAcct, String fromRoute,
            String toAcct, String toRoute, int amount) throws Exception {
        Transaction t = new Transaction();
        setField(t, "fromAccountNum", fromAcct);
        setField(t, "fromRoutingNum", fromRoute);
        setField(t, "toAccountNum", toAcct);
        setField(t, "toRoutingNum", toRoute);
        setField(t, "amount", amount);
        return t;
    }

    private static void setField(Transaction t, String field, Object value)
            throws Exception {
        Field f = Transaction.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(t, value);
    }

    @Test
    @DisplayName("A local transfer debits the sender and credits the receiver "
        + "when both accounts are cached")
    void updatesBothCachedAccountsOnLocalTransfer() throws Exception {
        backingMap.put(CACHED_ACCT, 500L);
        backingMap.put(OTHER_ACCT, 200L);

        callback.processTransaction(transaction(
            CACHED_ACCT, LOCAL_ROUTING_NUM, OTHER_ACCT, LOCAL_ROUTING_NUM, 100));

        verify(cache).put(CACHED_ACCT, 400L);
        verify(cache).put(OTHER_ACCT, 300L);
    }

    @Test
    @DisplayName("Accounts that are not cached are left untouched")
    void ignoresUncachedAccounts() throws Exception {
        callback.processTransaction(transaction(
            UNCACHED_ACCT, LOCAL_ROUTING_NUM,
            UNCACHED_ACCT, LOCAL_ROUTING_NUM, 100));

        verify(cache, never()).put(anyString(), anyLong());
    }

    @Test
    @DisplayName("External routing numbers do not affect the local cache")
    void ignoresForeignRoutingNumbers() throws Exception {
        backingMap.put(CACHED_ACCT, 500L);
        backingMap.put(OTHER_ACCT, 200L);

        callback.processTransaction(transaction(
            CACHED_ACCT, OTHER_ROUTING_NUM, OTHER_ACCT, OTHER_ROUTING_NUM, 100));

        verify(cache, never()).put(anyString(), anyLong());
    }

    @Test
    @DisplayName("An incoming deposit from another bank credits the receiver")
    void creditsReceiverOnIncomingDeposit() throws Exception {
        backingMap.put(CACHED_ACCT, 500L);

        callback.processTransaction(transaction(
            OTHER_ACCT, OTHER_ROUTING_NUM, CACHED_ACCT, LOCAL_ROUTING_NUM, 250));

        verify(cache).put(CACHED_ACCT, 750L);
        verify(cache, never()).put(eq(OTHER_ACCT), anyLong());
    }
}
