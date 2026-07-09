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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.MockitoAnnotations.openMocks;

import com.google.common.cache.LoadingCache;
import java.lang.reflect.Field;
import java.util.Deque;
import java.util.LinkedList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.springframework.data.domain.Pageable;

class TransactionCacheTest {

    private TransactionCache transactionCache;

    @Mock
    private TransactionRepository dbRepo;

    private static final String LOCAL_ROUTING_NUM = "123456789";
    private static final String ACCOUNT_NUM = "1234567890";
    private static final Integer CACHE_SIZE = 1000000;
    private static final Integer EXPIRE_MINUTES = 60;
    private static final Integer HISTORY_LIMIT = 100;

    @BeforeEach
    void setUp() throws Exception {
        openMocks(this);
        transactionCache = new TransactionCache();
        Field dbRepoField = TransactionCache.class.getDeclaredField("dbRepo");
        dbRepoField.setAccessible(true);
        dbRepoField.set(transactionCache, dbRepo);
    }

    @Test
    @DisplayName("A cache miss loads the account's transactions from the repository")
    void cacheMissLoadsTransactionsFromRepository() throws Exception {
        // Given
        LinkedList<Transaction> stored = new LinkedList<>();
        stored.add(new Transaction());
        when(dbRepo.findForAccount(eq(ACCOUNT_NUM), eq(LOCAL_ROUTING_NUM),
                any(Pageable.class))).thenReturn(stored);

        LoadingCache<String, Deque<Transaction>> cache =
                transactionCache.initializeCache(CACHE_SIZE, EXPIRE_MINUTES,
                        LOCAL_ROUTING_NUM, HISTORY_LIMIT);

        // When
        Deque<Transaction> result = cache.get(ACCOUNT_NUM);

        // Then
        assertSame(stored, result);
        verify(dbRepo, times(1)).findForAccount(eq(ACCOUNT_NUM),
                eq(LOCAL_ROUTING_NUM), any(Pageable.class));
    }

    @Test
    @DisplayName("A subsequent lookup for the same account is served from cache")
    void cacheHitDoesNotHitRepositoryAgain() throws Exception {
        // Given
        LinkedList<Transaction> stored = new LinkedList<>();
        when(dbRepo.findForAccount(eq(ACCOUNT_NUM), eq(LOCAL_ROUTING_NUM),
                any(Pageable.class))).thenReturn(stored);

        LoadingCache<String, Deque<Transaction>> cache =
                transactionCache.initializeCache(CACHE_SIZE, EXPIRE_MINUTES,
                        LOCAL_ROUTING_NUM, HISTORY_LIMIT);

        // When
        cache.get(ACCOUNT_NUM);
        cache.get(ACCOUNT_NUM);

        // Then - repository consulted only on the first (miss) lookup
        verify(dbRepo, times(1)).findForAccount(eq(ACCOUNT_NUM),
                eq(LOCAL_ROUTING_NUM), any(Pageable.class));
    }

    @Test
    @DisplayName("The cache loader requests a page sized to the history limit")
    void cacheLoaderUsesHistoryLimitAsPageSize() throws Exception {
        // Given
        when(dbRepo.findForAccount(eq(ACCOUNT_NUM), eq(LOCAL_ROUTING_NUM),
                any(Pageable.class))).thenReturn(new LinkedList<>());

        LoadingCache<String, Deque<Transaction>> cache =
                transactionCache.initializeCache(CACHE_SIZE, EXPIRE_MINUTES,
                        LOCAL_ROUTING_NUM, HISTORY_LIMIT);

        // When
        cache.get(ACCOUNT_NUM);

        // Then
        ArgumentCaptor<Pageable> pageCaptor =
                ArgumentCaptor.forClass(Pageable.class);
        verify(dbRepo).findForAccount(eq(ACCOUNT_NUM), eq(LOCAL_ROUTING_NUM),
                pageCaptor.capture());
        assertEquals(HISTORY_LIMIT.intValue(),
                pageCaptor.getValue().getPageSize());
    }
}
