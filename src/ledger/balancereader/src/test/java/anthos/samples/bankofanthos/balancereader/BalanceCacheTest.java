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

import com.google.common.cache.LoadingCache;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.MockitoAnnotations.initMocks;

class BalanceCacheTest {

    private BalanceCache balanceCache;

    @Mock
    private TransactionRepository dbRepo;

    private static final String LOCAL_ROUTING_NUM = "123456789";
    private static final String ACCOUNT_NUM = "1234567890";

    @BeforeEach
    void setUp() throws Exception {
        initMocks(this);
        balanceCache = new BalanceCache();
        Field f = BalanceCache.class.getDeclaredField("dbRepo");
        f.setAccessible(true);
        f.set(balanceCache, dbRepo);
    }

    @Test
    @DisplayName("On a cache miss, the balance is loaded from the repository")
    void loadsBalanceFromRepositoryOnMiss() throws Exception {
        when(dbRepo.findBalance(ACCOUNT_NUM, LOCAL_ROUTING_NUM)).thenReturn(250L);

        LoadingCache<String, Long> cache =
            balanceCache.initializeCache(1000000, LOCAL_ROUTING_NUM);

        assertEquals(250L, cache.get(ACCOUNT_NUM));
        // Second read is served from the cache, not the repository.
        assertEquals(250L, cache.get(ACCOUNT_NUM));
        verify(dbRepo, times(1)).findBalance(ACCOUNT_NUM, LOCAL_ROUTING_NUM);
    }

    @Test
    @DisplayName("When the repository returns null, the cached balance is zero")
    void defaultsToZeroWhenRepositoryReturnsNull() throws Exception {
        when(dbRepo.findBalance(ACCOUNT_NUM, LOCAL_ROUTING_NUM)).thenReturn(null);

        LoadingCache<String, Long> cache =
            balanceCache.initializeCache(1000000, LOCAL_ROUTING_NUM);

        assertEquals(0L, cache.get(ACCOUNT_NUM));
    }
}
