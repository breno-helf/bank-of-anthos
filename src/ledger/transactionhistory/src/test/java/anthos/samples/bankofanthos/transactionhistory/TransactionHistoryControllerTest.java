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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.MockitoAnnotations.initMocks;

import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.Claim;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.google.common.cache.CacheStats;
import com.google.common.cache.LoadingCache;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.lang.Nullable;
import io.micrometer.stackdriver.StackdriverConfig;
import io.micrometer.stackdriver.StackdriverMeterRegistry;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class TransactionHistoryControllerTest {

    private TransactionHistoryController transactionHistoryController;

    @Mock
    private JWTVerifier verifier;
    @Mock
    private LedgerReader ledgerReader;
    @Mock
    private DecodedJWT jwt;
    @Mock
    private Claim claim;
    @Mock
    private Clock clock;
    @Mock
    private LoadingCache<String, Deque<Transaction>> cache;
    @Mock
    private CacheStats stats;
    @Mock
    private Deque<Transaction> transactions;

    private static final String VERSION = "v0.2.0";
    private static final String LOCAL_ROUTING_NUM = "123456789";
    private static final String OK_CODE = "ok";
    private static final String JWT_ACCOUNT_KEY = "acct";
    private static final String AUTHED_ACCOUNT_NUM = "1234567890";
    private static final String NON_AUTHED_ACCOUNT_NUM = "9876543210";
    private static final String BEARER_TOKEN = "Bearer abc";
    private static final String TOKEN = "abc";
    private static final String PUBLIC_KEY_PATH = "path/";

    @BeforeEach
    void setUp() throws Exception {
        initMocks(this);
        StackdriverMeterRegistry meterRegistry = new StackdriverMeterRegistry(new StackdriverConfig() {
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

        when(cache.stats()).thenReturn(stats);
        transactionHistoryController = new TransactionHistoryController(ledgerReader,
            meterRegistry, verifier, PUBLIC_KEY_PATH, cache, LOCAL_ROUTING_NUM, VERSION);

        // The controller registers a callback with the ledger reader in its
        // constructor; capture it so the cache-update behaviour can be tested.
        ArgumentCaptor<LedgerReaderCallback> callbackCaptor =
            ArgumentCaptor.forClass(LedgerReaderCallback.class);
        verify(ledgerReader).startWithCallback(callbackCaptor.capture());
        ledgerCallback = callbackCaptor.getValue();

        // @Value defaults are not applied outside a Spring context.
        setHistoryLimit(100);

        when(verifier.verify(TOKEN)).thenReturn(jwt);
        when(jwt.getClaim(JWT_ACCOUNT_KEY)).thenReturn(claim);
    }

    private LedgerReaderCallback ledgerCallback;

    private static Transaction transaction(String fromAcct, String fromRoute,
            String toAcct, String toRoute) {
        Transaction transaction = org.mockito.Mockito.mock(Transaction.class);
        when(transaction.getFromAccountNum()).thenReturn(fromAcct);
        when(transaction.getFromRoutingNum()).thenReturn(fromRoute);
        when(transaction.getToAccountNum()).thenReturn(toAcct);
        when(transaction.getToRoutingNum()).thenReturn(toRoute);
        return transaction;
    }

    private void setHistoryLimit(int limit) throws Exception {
        Field field = TransactionHistoryController.class
            .getDeclaredField("historyLimit");
        field.setAccessible(true);
        field.set(transactionHistoryController, limit);
    }

    private void setExtraLatency(Integer millis) throws Exception {
        Field field = TransactionHistoryController.class
            .getDeclaredField("extraLatencyMillis");
        field.setAccessible(true);
        field.set(transactionHistoryController, millis);
    }

    @Test
    @DisplayName("Given version number in the environment, " +
            "return a ResponseEntity with the version number")
    void version() {
        // When
        final ResponseEntity actualResult = transactionHistoryController.version();

        // Then
        assertNotNull(actualResult);
        assertEquals(VERSION, actualResult.getBody());
        assertEquals(HttpStatus.OK, actualResult.getStatusCode());
    }

    @Test
    @DisplayName("Given the server is serving requests, return HTTP Status 200")
    void readiness() {
        // When
        final String actualResult = transactionHistoryController.readiness();

        // Then
        assertNotNull(actualResult);
        assertEquals(OK_CODE, actualResult);
    }

    @Test
    @DisplayName("Given the ledgerReader is alive, return HTTP Status 200")
    void livenessSucceedsWhenLedgerReaderIsAlive() {
        // Given
        when(ledgerReader.isAlive()).thenReturn(true);

        // When
        final ResponseEntity actualResult = transactionHistoryController.liveness();

        // Then
        assertNotNull(actualResult);
        assertEquals(OK_CODE, actualResult.getBody());
        assertEquals(HttpStatus.OK, actualResult.getStatusCode());
    }

    @Test
    @DisplayName("Given the ledgerReader is not alive, return HTTP Status 500")
    void livenessFailsWhenLedgerReaderIsNotAlive() {
        // Given
        when(ledgerReader.isAlive()).thenReturn(false);
        
        // When
        final ResponseEntity actualResult = transactionHistoryController.liveness();

        // Then
        assertNotNull(actualResult);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, actualResult.getStatusCode());
    }

    @Test
    @DisplayName("Given the user is authenticated for the account, return HTTP Status 200")
    void getTransactionsSucceedsWhenAccountMatchesAuthenticatedUser() throws Exception {
        // Given
        when(verifier.verify(TOKEN)).thenReturn(jwt);
        when(jwt.getClaim(JWT_ACCOUNT_KEY)).thenReturn(claim);
        when(claim.asString()).thenReturn(AUTHED_ACCOUNT_NUM);
        when(cache.get(AUTHED_ACCOUNT_NUM)).thenReturn(transactions);

        // When
        final ResponseEntity actualResult = transactionHistoryController
            .getTransactions(BEARER_TOKEN, AUTHED_ACCOUNT_NUM);

        // Then
        assertNotNull(actualResult);
        assertEquals(HttpStatus.OK, actualResult.getStatusCode());
    }

    @Test
    @DisplayName("Given the user is authenticated but cannot access the account, return 401")
    void getTransactionsFailsWhenAccountDoesNotMatchAuthenticatedUser() {
        // Given
        when(verifier.verify(TOKEN)).thenReturn(jwt);
        when(jwt.getClaim(JWT_ACCOUNT_KEY)).thenReturn(claim);
        when(claim.asString()).thenReturn(AUTHED_ACCOUNT_NUM);

        // When
        final ResponseEntity actualResult = transactionHistoryController.getTransactions(BEARER_TOKEN, NON_AUTHED_ACCOUNT_NUM);

        // Then
        assertNotNull(actualResult);
        assertEquals(HttpStatus.UNAUTHORIZED, actualResult.getStatusCode());
    }

    @Test
    @DisplayName("Given the user is not authenticated, return 401")
    void getTransactionsFailsWhenUserNotAuthenticated() {
        // Given
        when(verifier.verify(TOKEN)).thenThrow(JWTVerificationException.class);

        // When
        final ResponseEntity actualResult = transactionHistoryController.getTransactions(BEARER_TOKEN, AUTHED_ACCOUNT_NUM);

        // Then
        assertNotNull(actualResult);
        assertEquals(HttpStatus.UNAUTHORIZED, actualResult.getStatusCode());
    }

    @Test
    @DisplayName("Given a configured extra latency, transactions are still returned")
    void getTransactionsAppliesExtraLatency() throws Exception {
        // Given
        when(claim.asString()).thenReturn(AUTHED_ACCOUNT_NUM);
        when(cache.get(AUTHED_ACCOUNT_NUM)).thenReturn(transactions);
        setExtraLatency(1);

        // When
        final ResponseEntity actualResult = transactionHistoryController
            .getTransactions(BEARER_TOKEN, AUTHED_ACCOUNT_NUM);

        // Then
        assertNotNull(actualResult);
        assertEquals(HttpStatus.OK, actualResult.getStatusCode());
    }

    @Test
    @DisplayName("A local transaction updates the cache for both sender and receiver")
    void ledgerCallbackUpdatesCacheForBothAccounts() {
        // Given a cache already holding entries for both accounts.
        Map<String, Deque<Transaction>> cacheMap = new HashMap<>();
        Deque<Transaction> fromHistory = new ArrayDeque<>();
        Deque<Transaction> toHistory = new ArrayDeque<>();
        cacheMap.put(AUTHED_ACCOUNT_NUM, fromHistory);
        cacheMap.put(NON_AUTHED_ACCOUNT_NUM, toHistory);
        when(cache.asMap()).thenReturn(new java.util.concurrent.ConcurrentHashMap<>(cacheMap));

        Transaction tx = transaction(AUTHED_ACCOUNT_NUM, LOCAL_ROUTING_NUM,
            NON_AUTHED_ACCOUNT_NUM, LOCAL_ROUTING_NUM);

        // When
        ledgerCallback.processTransaction(tx);

        // Then both cached histories received the new transaction.
        assertEquals(1, cache.asMap().get(AUTHED_ACCOUNT_NUM).size());
        assertEquals(1, cache.asMap().get(NON_AUTHED_ACCOUNT_NUM).size());
    }

    @Test
    @DisplayName("A transaction for an uncached or foreign account leaves the cache untouched")
    void ledgerCallbackIgnoresForeignAndUncachedAccounts() {
        // Cache only holds the sender; receiver uses a foreign routing number.
        Deque<Transaction> fromHistory = new ArrayDeque<>();
        java.util.concurrent.ConcurrentHashMap<String, Deque<Transaction>> cacheMap =
            new java.util.concurrent.ConcurrentHashMap<>();
        cacheMap.put(AUTHED_ACCOUNT_NUM, fromHistory);
        when(cache.asMap()).thenReturn(cacheMap);

        // from routing is foreign (skip), to account not cached (skip).
        Transaction tx = transaction(AUTHED_ACCOUNT_NUM, "000000000",
            "5555555555", LOCAL_ROUTING_NUM);

        // When
        ledgerCallback.processTransaction(tx);

        // Then nothing was added.
        assertEquals(0, fromHistory.size());
    }

    @Test
    @DisplayName("The cached history is trimmed once it exceeds the history limit")
    void ledgerCallbackTrimsHistoryBeyondLimit() throws Exception {
        setHistoryLimit(1);
        Deque<Transaction> history = new ArrayDeque<>();
        java.util.concurrent.ConcurrentHashMap<String, Deque<Transaction>> cacheMap =
            new java.util.concurrent.ConcurrentHashMap<>();
        cacheMap.put(AUTHED_ACCOUNT_NUM, history);
        when(cache.asMap()).thenReturn(cacheMap);

        Transaction first = transaction(AUTHED_ACCOUNT_NUM, LOCAL_ROUTING_NUM,
            NON_AUTHED_ACCOUNT_NUM, "000000000");
        Transaction second = transaction(AUTHED_ACCOUNT_NUM, LOCAL_ROUTING_NUM,
            NON_AUTHED_ACCOUNT_NUM, "000000000");

        // When two transactions arrive but the limit is one.
        ledgerCallback.processTransaction(first);
        ledgerCallback.processTransaction(second);

        // Then only the most recent transaction is retained.
        assertEquals(1, history.size());
        assertTrue(history.peekFirst() == second);
    }

    @Test
    @DisplayName("Given the cache throws an error for an authenticated user, return 500")
    void getTransactionsFailsWhenCacheThrowsError() throws Exception {
        // Given
        when(verifier.verify(TOKEN)).thenReturn(jwt);
        when(jwt.getClaim(JWT_ACCOUNT_KEY)).thenReturn(claim);
        when(claim.asString()).thenReturn(AUTHED_ACCOUNT_NUM);
        when(cache.get(AUTHED_ACCOUNT_NUM)).thenThrow(ExecutionException.class);

        // When
        final ResponseEntity actualResult = transactionHistoryController
            .getTransactions(BEARER_TOKEN, AUTHED_ACCOUNT_NUM);

        // Then
        assertNotNull(actualResult);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, actualResult.getStatusCode());
    }

}
