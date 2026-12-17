package com.ems.common.util;

import com.ems.common.web.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 编号生成契约测试：按日递增、冲突重试、并发生成不重号。
 */
class NoGeneratorTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 16);

    private final NoGenerator generator = new NoGenerator();

    @Test
    void firstNumberOfDay_startsAt0001() {
        InMemoryNoTable table = new InMemoryNoTable();

        String no = generator.nextDaily("BX", DATE, table::maxByPrefix, table::insert);

        assertThat(no).isEqualTo("BX-20261216-0001");
    }

    @Test
    void nextNumber_incrementsFromCurrentMaxOfSameDay() {
        InMemoryNoTable table = new InMemoryNoTable();
        table.insert("BX-20261216-0007");

        String no = generator.nextDaily("BX", DATE, table::maxByPrefix, table::insert);

        assertThat(no).isEqualTo("BX-20261216-0008");
    }

    @Test
    void differentDay_hasIndependentSequence() {
        InMemoryNoTable table = new InMemoryNoTable();
        table.insert("BX-20261215-0099");

        String no = generator.nextDaily("BX", DATE, table::maxByPrefix, table::insert);

        assertThat(no).isEqualTo("BX-20261216-0001");
    }

    @Test
    void duplicateKeyConflict_retriesAndSucceedsWithNextSequence() {
        InMemoryNoTable table = new InMemoryNoTable();
        AtomicInteger attempts = new AtomicInteger();

        String no = generator.nextDaily("GD", DATE, table::maxByPrefix, candidate -> {
            if (attempts.incrementAndGet() == 1) {
                // 模拟并发：另一事务抢先占用了该编号，并且已落库
                table.insert(candidate);
                throw new DuplicateKeyException("uk_order_no");
            }
            return table.insert(candidate);
        });

        assertThat(no).isEqualTo("GD-20261216-0002");
        assertThat(attempts.get()).isEqualTo(2);
    }

    @Test
    void persistentConflict_failsAfterThreeAttemptsWith500() {
        InMemoryNoTable table = new InMemoryNoTable();
        AtomicInteger attempts = new AtomicInteger();

        assertThatThrownBy(() -> generator.nextDaily("GD", DATE, table::maxByPrefix, candidate -> {
            attempts.incrementAndGet();
            throw new DuplicateKeyException("uk_order_no");
        }))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> assertThat(((BizException) ex).getCode()).isEqualTo(500))
                .hasMessageContaining("编号生成失败");
        assertThat(attempts.get()).isEqualTo(3);
    }

    @Test
    void concurrentGeneration_neverProducesDuplicates() throws Exception {
        InMemoryNoTable table = new InMemoryNoTable();
        int threads = 24;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                Callable<String> task = () -> {
                    start.await(5, TimeUnit.SECONDS);
                    return generator.nextDaily("BX", DATE, table::maxByPrefix, table::insert);
                };
                futures.add(pool.submit(task));
            }
            start.countDown();
            List<String> results = new ArrayList<>();
            for (Future<String> future : futures) {
                results.add(future.get(15, TimeUnit.SECONDS));
            }

            assertThat(results).doesNotHaveDuplicates().hasSize(threads);
            assertThat(table.codes()).hasSize(threads);
            assertThat(results).contains("BX-20261216-0001").contains("BX-20261216-0024");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void nextSequence_generatesFixedFormatWithoutDate() {
        InMemoryNoTable table = new InMemoryNoTable();

        String first = generator.nextSequence("EQ-CNC", table::maxByPrefix, table::insert);
        String second = generator.nextSequence("EQ-CNC", table::maxByPrefix, table::insert);

        assertThat(first).isEqualTo("EQ-CNC-0001");
        assertThat(second).isEqualTo("EQ-CNC-0002");
    }

    @Test
    void nextSequence_conflictRetriesThenFailsWith500() {
        InMemoryNoTable table = new InMemoryNoTable();
        AtomicInteger attempts = new AtomicInteger();

        assertThatThrownBy(() -> generator.nextSequence("PJ", table::maxByPrefix, candidate -> {
            attempts.incrementAndGet();
            throw new DuplicateKeyException("uk_part_no");
        }))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> assertThat(((BizException) ex).getCode()).isEqualTo(500));
        assertThat(attempts.get()).isEqualTo(3);
    }

    /**
     * 模拟带唯一索引的业务表：insert 冲突抛 DuplicateKeyException，max 只返回已落库最大值。
     */
    private static final class InMemoryNoTable {

        private final Set<String> codes = ConcurrentHashMap.newKeySet();

        String insert(String code) {
            if (!codes.add(code)) {
                throw new DuplicateKeyException("duplicate: " + code);
            }
            return code;
        }

        String maxByPrefix(String likePattern) {
            String prefix = likePattern.endsWith("%")
                    ? likePattern.substring(0, likePattern.length() - 1)
                    : likePattern;
            return codes.stream()
                    .filter(code -> code.startsWith(prefix))
                    .max(String::compareTo)
                    .orElse(null);
        }

        Set<String> codes() {
            return codes;
        }
    }
}
