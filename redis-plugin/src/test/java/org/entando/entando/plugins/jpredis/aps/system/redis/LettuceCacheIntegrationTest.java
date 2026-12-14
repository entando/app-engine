package org.entando.entando.plugins.jpredis.aps.system.redis;

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisConnectionException;
import io.lettuce.core.RedisException;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.sync.RedisCommands;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.support.caching.CacheFrontend;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.entando.entando.aps.system.services.cache.CacheInfoManager;
import org.entando.entando.aps.system.services.cache.ICacheInfoManager;
import org.entando.entando.aps.system.services.cache.IFCacheWithGroups;
import org.entando.entando.aps.system.services.tenants.ITenantManager;
import org.entando.entando.plugins.jpredis.utils.RedisClientList;
import org.entando.entando.plugins.jpredis.utils.RedisTestExtension;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.springframework.cache.Cache;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.testcontainers.containers.GenericContainer;

@ExtendWith(RedisTestExtension.class)
class LettuceCacheIntegrationTest {

    private RedisClient redisClient;
    private RedisClient adminClient;
    private RedisCommands<String, String> admin;
    private LettuceConnectionFactory connectionFactory;
    private CacheFrontendManager cacheFrontendManager;
    private long frontendConnection;
    private Cache cache;
    private String redisHost;
    private int redisPort;

    @BeforeEach
    void setUp(GenericContainer redis) {
        String host = redis.getHost();
        int port = redis.getMappedPort(6379);
        redisHost = host;
        redisPort = port;
        redisClient = Mockito.spy(RedisClient.create(RedisURI.create(host, port)));
        adminClient = RedisClient.create(RedisURI.create(host, port));
        admin = adminClient.connect().sync();
        connectionFactory = new LettuceConnectionFactory(new RedisStandaloneConfiguration(host, port));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();
        cacheFrontendManager = new CacheFrontendManager(redisClient);
        frontendConnection = RedisClientList.openedTrackingConnection(admin, this::createCache);
        cache.clear();
    }

    private void createCache() {
        cache = buildCache(cacheFrontendManager);
    }

    private Cache buildCache(CacheFrontendManager frontendManager) {
        return buildCacheManager(redisClient, connectionFactory, frontendManager).getCache("Entando_Cache");
    }

    private static LettuceCacheManager buildCacheManager(RedisClient client, LettuceConnectionFactory factory,
            CacheFrontendManager frontendManager) {
        ITenantManager tenantManager = Mockito.mock(ITenantManager.class);
        Mockito.when(tenantManager.getCodes()).thenReturn(List.of());
        LettuceCacheManager cacheManager = (LettuceCacheManager) new BaseRedisCacheConfig().cacheManager(
                client, factory, frontendManager, tenantManager);
        cacheManager.afterPropertiesSet();
        return cacheManager;
    }

    @AfterEach
    void tearDown() {
        cacheFrontendManager.close();
        connectionFactory.destroy();
        redisClient.shutdown();
        adminClient.shutdown();
    }

    @Test
    void missShouldReachRedisAfterFailedFrontendRebuild() {
        cache.put("key", "value");
        Assertions.assertEquals("value", cache.get("key").get());

        injectConnectFailure();
        Assertions.assertThrows(RedisConnectionException.class, () -> cacheFrontendManager.rebuildCacheFrontend());

        Assertions.assertDoesNotThrow(() -> cache.get("missingKey"));
    }

    @Test
    void hitShouldNotBeStaleAfterFailedFrontendRebuild() throws Exception {
        cache.put("key", "value1");
        Assertions.assertEquals("value1", cache.get("key").get());

        injectConnectFailure();
        Assertions.assertThrows(RedisConnectionException.class, () -> cacheFrontendManager.rebuildCacheFrontend());
        cache.put("key", "value2");

        Assertions.assertEquals("value2", awaitValue("key", "value2", 3000));
    }

    @Test
    void hitShouldNotBeStaleAfterFrontendReconnect() throws Exception {
        cache.put("key", "value1");
        Assertions.assertEquals("value1", cache.get("key").get());

        reconnectFrontend();
        cache.put("key", "value2");

        Assertions.assertEquals("value2", awaitValue("key", "value2", 3000));
    }

    @Test
    void missShouldNotBeStaleAfterFrontendReconnect() throws Exception {
        cache.put("key", "value1");

        reconnectFrontend();
        Assertions.assertEquals("value1", cache.get("key").get());
        cache.put("key", "value2");

        Assertions.assertEquals("value2", awaitValue("key", "value2", 3000));
    }

    @Test
    void trackingShouldBeRestoredAfterFrontendReconnect() throws Exception {
        Set<Long> trackingBeforeReconnect = RedisClientList.trackingIds(admin);

        reconnectFrontend();

        Assertions.assertTrue(awaitNewTrackingConnection(trackingBeforeReconnect, 3000));
    }

    @Test
    void readShouldSucceedWhenFrontendIsReplacedBetweenLookupAndRead() {
        AtomicBoolean replaceOnNextLookup = new AtomicBoolean();
        CacheFrontendManager replacingManager = new CacheFrontendManager(redisClient) {
            @Override
            public CacheFrontend<String, Object> getCacheFrontend() {
                CacheFrontend<String, Object> taken = super.getCacheFrontend();
                if (replaceOnNextLookup.compareAndSet(true, false)) {
                    this.rebuildCacheFrontend();
                }
                return taken;
            }
        };
        try {
            Cache replacingCache = buildCache(replacingManager);
            replacingCache.put("key", "value");
            replaceOnNextLookup.set(true);

            Cache.ValueWrapper value = Assertions.assertDoesNotThrow(() -> replacingCache.get("key"));

            Assertions.assertFalse(replaceOnNextLookup.get());
            Assertions.assertEquals("value", value.get());
        } finally {
            replacingManager.close();
        }
    }

    @Test
    void readOnClosedFrontendStillPublishedShouldFail() {
        cache.put("key", "value");
        cacheFrontendManager.getCacheFrontend().close();

        RedisException thrown = Assertions.assertThrows(RedisException.class, () -> cache.get("key"));

        Assertions.assertEquals("Connection is closed", thrown.getMessage());
    }

    private void reconnectFrontend() throws InterruptedException {
        RedisClientList.killAndAwaitReconnect(admin, frontendConnection, 3000);
    }

    private boolean awaitNewTrackingConnection(Set<Long> existing, long timeoutMillis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (existing.containsAll(RedisClientList.trackingIds(admin))) {
            if (System.currentTimeMillis() > deadline) {
                return false;
            }
            Thread.sleep(50);
        }
        return true;
    }

    private void injectConnectFailure() {
        Mockito.doThrow(new RedisConnectionException("injected"))
                .when(redisClient).connect(Mockito.any(RedisCodec.class));
    }

    private Object awaitValue(String key, Object expected, long timeoutMillis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        Object value = cache.get(key).get();
        while (!expected.equals(value) && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
            value = cache.get(key).get();
        }
        return value;
    }

    private static final String CACHE = ICacheInfoManager.DEFAULT_CACHE_NAME;

    private final List<Pod> pods = new ArrayList<>();

    @AfterEach
    void closePods() {
        pods.forEach(Pod::close);
        pods.clear();
    }

    @Test
    void flushGroupRemovesTheRegisteredEntriesAndTheGroupOnly() {
        Pod pod = newPod();
        String group = "g-" + UUID.randomUUID();
        String other = "o-" + UUID.randomUUID();
        List<String> infoKeysBefore = admin.keys("Entando_CacheInfoManager::*");
        pod.manager.putInCache(CACHE, "a", "v", new String[]{group});
        pod.manager.putInCache(CACHE, "b", "v", new String[]{group, other});
        pod.manager.putInCache(CACHE, "c", "v", new String[]{other});
        pod.manager.putInCache(CACHE, "d", "v");

        pod.manager.flushGroup(CACHE, group);

        Assertions.assertFalse(exists("a"));
        Assertions.assertFalse(exists("b"));
        Assertions.assertTrue(exists("c"));
        Assertions.assertTrue(exists("d"));
        Assertions.assertEquals(0L, admin.exists(setKey(group)));
        Assertions.assertEquals(2L, admin.scard(setKey(other)), "the other group keeps all its members");
        Assertions.assertTrue(admin.sismember(setKey(other), "c"));
        Assertions.assertEquals(infoKeysBefore.size(), admin.keys("Entando_CacheInfoManager::*").size(),
                "the legacy map is not used");
    }

    @Test
    void putInGroupRegistersAnEntryWrittenByAnotherPath() {
        Pod pod = newPod();
        String group = "g-" + UUID.randomUUID();
        pod.cache.put("x", "v");

        pod.manager.putInGroup(CACHE, "x", new String[]{group});
        pod.manager.flushGroup(CACHE, group);

        Assertions.assertFalse(exists("x"));
    }

    @Test
    void flushOfAGroupThatDoesNotExistIsANoOp() {
        Pod pod = newPod();
        pod.cache.put("kept", "v");

        Assertions.assertDoesNotThrow(() -> pod.manager.flushGroup(CACHE, "missing-" + UUID.randomUUID()));

        Assertions.assertTrue(exists("kept"));
    }

    @Test
    void keysWithSeparatorsAndNonAsciiCharactersAreFlushed() {
        Pod pod = newPod();
        String group = "g-" + UUID.randomUUID();
        List<String> keys = List.of("a::b", "citt\u00e0:\u20ac:x", "k with spaces", "{braces}", "k~group~x");
        for (String key : keys) {
            pod.manager.putInCache(CACHE, key, "v", new String[]{group});
        }

        pod.manager.flushGroup(CACHE, group);

        for (String key : keys) {
            Assertions.assertFalse(exists(key), key);
        }
    }

    @Test
    void aLargeGroupIsFlushedInBatches() {
        Pod pod = newPod();
        String group = "g-" + UUID.randomUUID();
        int total = DefaultLettuceCacheWriter.FLUSH_BATCH_SIZE * 2 + 37;
        for (int i = 0; i < total; i++) {
            pod.manager.putInCache(CACHE, "big-" + i, "v", new String[]{group});
        }
        Assertions.assertEquals(total, admin.scard(setKey(group)));

        pod.manager.flushGroup(CACHE, group);

        Assertions.assertEquals(0, admin.keys("Entando_Cache::big-*").size());
        Assertions.assertEquals(0L, admin.exists(setKey(group)));
    }

    @Test
    void theGroupSetOfACacheWithExpiryExpiresAfterItsEntries() {
        Pod pod = newPod();
        String group = "g-" + UUID.randomUUID();

        pod.manager.putInCache(CACHE, "x", "v", new String[]{group});

        long entryTtl = admin.pttl("Entando_Cache::x");
        long setTtl = admin.pttl(setKey(group));
        Assertions.assertTrue(entryTtl > 0 && entryTtl <= Duration.ofHours(4).toMillis());
        Assertions.assertTrue(setTtl > Duration.ofHours(7).toMillis()
                && setTtl <= Duration.ofHours(8).toMillis(), "set ttl " + setTtl);
    }

    @Test
    void theGroupSetOfACacheWithoutExpiryHasNoExpiry() {
        Pod pod = newPod();
        String group = "g-" + UUID.randomUUID();
        Cache noExpiry = pod.cacheManager.getCache(ICacheInfoManager.CACHE_INFO_MANAGER_CACHE_NAME);

        noExpiry.put("x", "v");
        ((IFCacheWithGroups) noExpiry).addToGroups("x", new String[]{group});

        Assertions.assertEquals(-1L, admin.pttl(ICacheInfoManager.CACHE_INFO_MANAGER_CACHE_NAME
                + "::~group~" + group));
    }

    @Test
    void clearOfTheCacheRemovesTheGroupSets() {
        Pod pod = newPod();
        String group = "g-" + UUID.randomUUID();
        pod.manager.putInCache(CACHE, "x", "v", new String[]{group});
        Assertions.assertEquals(1L, admin.exists(setKey(group)));

        pod.cache.clear();

        Assertions.assertEquals(0L, admin.exists(setKey(group)));
    }

    @Test
    void registrationAndFlushWorkWhileAPipelineIsOpenOnTheWriter() {
        Pod pod = newPod();
        String group = "pipe-" + UUID.randomUUID();
        pod.cache.put("x", "v");
        pod.cache.put("y", "v");
        DefaultLettuceCacheWriter writer = (DefaultLettuceCacheWriter) pod.cache.getNativeCache();

        writer.openPipeline();
        pod.cache.addToGroups("x", new String[]{group});
        pod.cache.addToGroups("y", new String[]{group});
        writer.closePipeline();

        Assertions.assertEquals(2L, admin.scard(setKey(group)));

        writer.openPipeline();
        try {
            pod.cache.flushGroup(group);
        } finally {
            writer.closePipeline();
        }

        Assertions.assertFalse(exists("x"));
        Assertions.assertFalse(exists("y"));
        Assertions.assertEquals(0L, admin.exists(setKey(group)));
    }

    @Test
    void aFailedFlushGivesTheKeysBackToTheGroup() {
        Pod pod = newPod();
        String group = "fail-" + UUID.randomUUID();
        for (int i = 0; i < 10; i++) {
            pod.manager.putInCache(CACHE, "f" + i, "v", new String[]{group});
        }
        DefaultLettuceCacheWriter writer = (DefaultLettuceCacheWriter) pod.cache.getNativeCache();
        byte[] setKey = setKey(group).getBytes(StandardCharsets.UTF_8);

        Assertions.assertThrows(IllegalStateException.class, () -> writer.flushSet(CACHE, setKey, member -> {
            throw new IllegalStateException("simulated failure while converting a member");
        }));

        Assertions.assertEquals(10L, admin.scard(setKey(group)));
        Assertions.assertEquals(0, admin.keys("*~flushing~*").size());

        pod.manager.flushGroup(CACHE, group);
        for (int i = 0; i < 10; i++) {
            Assertions.assertFalse(exists("f" + i));
        }
    }

    @Test
    void withTheFeatureOffTheLegacyMapIsUsed() {
        Pod pod = newPod();
        CacheInfoManager legacy = pod.manager(false);
        String group = "g-" + UUID.randomUUID();

        legacy.putInCache(CACHE, "x", "v", new String[]{group});

        Assertions.assertEquals(0L, admin.exists(setKey(group)));
        Assertions.assertTrue(admin.keys("Entando_CacheInfoManager::*").stream()
                .anyMatch(key -> key.contains(ICacheInfoManager.GROUP_CACHE_NAME_PREFIX)));
        legacy.flushGroup(CACHE, group);
        Assertions.assertFalse(exists("x"));
    }

    @Test
    @Timeout(300)
    void twoPodsRegisteringInTheSameGroupLoseNothing() throws Exception {
        Pod podA = newPod();
        Pod podB = newPod();
        int keysPerPod = 100;
        for (int round = 1; round <= 5; round++) {
            String group = "t1-" + round + "-" + UUID.randomUUID();
            List<String> keysA = keys(group, "a", keysPerPod);
            List<String> keysB = keys(group, "b", keysPerPod);
            CountDownLatch start = new CountDownLatch(1);
            List<Throwable> errors = new ArrayList<>();
            Thread a = registrar(podA, keysA, group, start, errors);
            Thread b = registrar(podB, keysB, group, start, errors);
            a.start();
            b.start();
            start.countDown();
            a.join();
            b.join();
            Assertions.assertTrue(errors.isEmpty(), "registration failed: " + errors);
            Assertions.assertEquals(2L * keysPerPod, admin.scard(setKey(group)), "round " + round);

            podA.manager.flushGroup(CACHE, group);

            for (String key : keysA) {
                Assertions.assertFalse(exists(key), "round " + round + ": " + key);
            }
            for (String key : keysB) {
                Assertions.assertFalse(exists(key), "round " + round + ": " + key);
            }
        }
    }

    @Test
    @Timeout(300)
    void aKeyRegisteredWhileTheGroupIsBeingFlushedIsNeverLost() throws Exception {
        Pod flusher = newPod();
        Pod registrar = newPod();
        String group = "t2-" + UUID.randomUUID();
        int total = 1500;
        AtomicBoolean done = new AtomicBoolean(false);
        List<Throwable> errors = java.util.Collections.synchronizedList(new ArrayList<>());
        Thread flushing = new Thread(() -> {
            try {
                while (!done.get()) {
                    flusher.manager.flushGroup(CACHE, group);
                }
            } catch (Throwable t) {
                errors.add(t);
            }
        });
        Thread registering = new Thread(() -> {
            try {
                for (int i = 0; i < total; i++) {
                    registrar.manager.putInCache(CACHE, group + "-" + i, "v", new String[]{group});
                }
            } catch (Throwable t) {
                errors.add(t);
            } finally {
                done.set(true);
            }
        });
        flushing.start();
        registering.start();
        registering.join();
        flushing.join();
        Assertions.assertTrue(errors.isEmpty(), "no exception while registering and flushing: " + errors);

        List<String> notRegistered = new ArrayList<>();
        for (int i = 0; i < total; i++) {
            String key = group + "-" + i;
            if (exists(key) && !admin.sismember(setKey(group), key)) {
                notRegistered.add(key);
            }
        }
        Assertions.assertTrue(notRegistered.isEmpty(),
                notRegistered.size() + " cached entries are in no group set");

        flusher.manager.flushGroup(CACHE, group);
        for (int i = 0; i < total; i++) {
            Assertions.assertFalse(exists(group + "-" + i), group + "-" + i);
        }
    }

    @Test
    void theFlushIsSeenByTheLocalCacheOfAnotherPod() throws Exception {
        Pod podA = newPod();
        Pod podB = newPod();
        String group = "g-" + UUID.randomUUID();
        podA.manager.putInCache(CACHE, "shared", "v1", new String[]{group});
        Assertions.assertEquals("v1", podB.cache.get("shared").get());

        podA.manager.flushGroup(CACHE, group);

        long deadline = System.currentTimeMillis() + 3000;
        while (null != podB.cache.get("shared") && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        Assertions.assertNull(podB.cache.get("shared"));
    }

    @Test
    @Timeout(300)
    void twoPodsRegisteringInTheSameGroupLoseKeysInTheLegacyMapButNotInTheSets() throws Exception {
        Pod podA = newPod();
        Pod podB = newPod();
        CacheInfoManager legacyA = podA.manager(false);
        CacheInfoManager legacyB = podB.manager(false);
        int keysPerPod = 150;
        int legacyLost = 0;
        for (int round = 1; round <= 20 && legacyLost == 0; round++) {
            String group = "legacy-" + round + "-" + UUID.randomUUID();
            List<String> keysA = keys(group, "a", keysPerPod);
            List<String> keysB = keys(group, "b", keysPerPod);
            registerConcurrently(legacyA, keysA, legacyB, keysB, group);

            legacyA.flushGroup(CACHE, group);

            legacyLost += countExisting(keysA) + countExisting(keysB);
        }
        Assertions.assertTrue(legacyLost > 0,
                "the legacy map is expected to lose registrations when two pods write it concurrently");

        String group = "sets-" + UUID.randomUUID();
        List<String> keysA = keys(group, "a", keysPerPod);
        List<String> keysB = keys(group, "b", keysPerPod);
        registerConcurrently(podA.manager, keysA, podB.manager, keysB, group);

        podA.manager.flushGroup(CACHE, group);

        Assertions.assertEquals(0, countExisting(keysA) + countExisting(keysB));
    }

    private void registerConcurrently(CacheInfoManager managerA, List<String> keysA, CacheInfoManager managerB,
            List<String> keysB, String group) throws InterruptedException {
        CountDownLatch start = new CountDownLatch(1);
        List<Throwable> errors = java.util.Collections.synchronizedList(new ArrayList<>());
        Thread a = registrar(managerA, keysA, group, start, errors);
        Thread b = registrar(managerB, keysB, group, start, errors);
        a.start();
        b.start();
        start.countDown();
        a.join();
        b.join();
        Assertions.assertTrue(errors.isEmpty(), "registration failed: " + errors);
    }

    private int countExisting(List<String> keys) {
        int existing = 0;
        for (String key : keys) {
            existing += exists(key) ? 1 : 0;
        }
        return existing;
    }

    private Thread registrar(Pod pod, List<String> keys, String group, CountDownLatch start,
            List<Throwable> errors) {
        return registrar(pod.manager, keys, group, start, errors);
    }

    private Thread registrar(CacheInfoManager manager, List<String> keys, String group, CountDownLatch start,
            List<Throwable> errors) {
        return new Thread(() -> {
            try {
                start.await();
                for (String key : keys) {
                    manager.putInCache(CACHE, key, "v", new String[]{group});
                }
            } catch (Throwable t) {
                errors.add(t);
            }
        });
    }

    private List<String> keys(String group, String owner, int count) {
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            keys.add(group + "-" + owner + "-" + i);
        }
        return keys;
    }

    private String setKey(String group) {
        return "Entando_Cache::~group~" + group;
    }

    private boolean exists(String key) {
        return admin.exists("Entando_Cache::" + key) > 0;
    }

    private Pod newPod() {
        Pod pod = new Pod();
        pods.add(pod);
        return pod;
    }

    private final class Pod {

        private final RedisClient client = RedisClient.create(RedisURI.create(redisHost, redisPort));
        private final LettuceConnectionFactory factory;
        private final CacheFrontendManager frontendManager;
        private final LettuceCacheManager cacheManager;
        private final LettuceCache cache;
        private final CacheInfoManager manager;

        private Pod() {
            factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration(redisHost, redisPort));
            factory.afterPropertiesSet();
            factory.start();
            frontendManager = new CacheFrontendManager(client);
            cacheManager = buildCacheManager(client, factory, frontendManager);
            cache = (LettuceCache) cacheManager.getCache(CACHE);
            manager = manager(true);
        }

        private CacheInfoManager manager(boolean groupsEnabled) {
            CacheInfoManager info = new CacheInfoManager() {
                @Override
                protected boolean isGroupsFeatureEnabled() {
                    return groupsEnabled;
                }
            };
            info.setSpringCacheManager(cacheManager);
            return info;
        }

        private void close() {
            frontendManager.close();
            factory.destroy();
            client.shutdown();
        }
    }
}
