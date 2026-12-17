package com.ems.common.util;

import com.ems.common.web.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.function.Function;

/**
 * 业务编号生成器：{prefix}-yyyyMMdd-{4 位当日序号}。
 * <p>取当日已落库最大编号 +1，由业务表唯一索引兜底冲突，冲突时最多重试 {@value #MAX_ATTEMPTS} 次。
 * 编号随业务行一次落库，不维护独立编号表。</p>
 */
@Component
public class NoGenerator {

    public static final int MAX_ATTEMPTS = 3;

    private static final DateTimeFormatter DATE_PART = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final Logger log = LoggerFactory.getLogger(NoGenerator.class);

    /**
     * 按「前缀+日期」粒度的进程内互斥锁：单实例部署下把同一天同一前缀的取号+落库串行化，
     * 避免多线程同时读到同一最大值后把 3 次重试全部耗尽；跨实例仍由数据库唯一索引兜底重试。
     */
    private final java.util.concurrent.ConcurrentHashMap<String, Object> sequenceLocks =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 生成下一个编号并执行落库动作。
     *
     * @param prefix      业务前缀，如 BX / BC / GD / PM
     * @param date        业务日期（自然日，序号按日重置）
     * @param maxNoQuery  入参为 like 模式（如 {@code BX-20261216-%}），返回当日已落库最大完整编号或 null
     * @param saveAction  使用候选编号执行业务插入；唯一索引冲突时抛出 DuplicateKeyException
     * @return saveAction 的返回值
     */
    public <T> T nextDaily(String prefix, LocalDate date,
                           Function<String, String> maxNoQuery, Function<String, T> saveAction) {
        if (prefix == null || prefix.isBlank() || date == null || maxNoQuery == null || saveAction == null) {
            throw new IllegalArgumentException("编号生成参数不能为空");
        }
        String datePart = date.format(DATE_PART);
        String prefixWithDate = prefix + "-" + datePart;
        return generateWithRetry(prefixWithDate, prefixWithDate + "-%", maxNoQuery, saveAction);
    }

    /**
     * 生成无日期的固定格式编号：{prefix}-{4 位序号}，如设备编码 EQ-CNC-0001、备件编号 PJ-0001。
     * 序号取已有同前缀最大编号 +1，进程内按前缀串行化，数据库唯一索引兜底冲突重试。
     */
    public <T> T nextSequence(String prefix, Function<String, String> maxNoQuery, Function<String, T> saveAction) {
        if (prefix == null || prefix.isBlank() || maxNoQuery == null || saveAction == null) {
            throw new IllegalArgumentException("编号生成参数不能为空");
        }
        return generateWithRetry(prefix, prefix + "-%", maxNoQuery, saveAction);
    }

    private <T> T generateWithRetry(String lockKey, String likePattern,
                                    Function<String, String> maxNoQuery, Function<String, T> saveAction) {
        Object lock = sequenceLocks.computeIfAbsent(lockKey, key -> new Object());
        synchronized (lock) {
            String maxNo = maxNoQuery.apply(likePattern);
            int nextSeq = (maxNo == null || maxNo.isBlank()) ? 1 : parseSeq(maxNo) + 1;
            for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
                String candidate = lockKey + "-" + String.format("%04d", nextSeq);
                try {
                    return saveAction.apply(candidate);
                } catch (DuplicateKeyException ex) {
                    log.debug("编号 {} 冲突，第 {} 次尝试", candidate, attempt);
                    // 冲突重试不能只依赖重新查询 MAX：MySQL 可重复读快照下同事务内重新查询看不到
                    // 其他事务刚提交的编号，因此至少以上一次冲突编号 +1 作为下一候选。
                    int retryBase = nextSeq;
                    String freshMax = maxNoQuery.apply(likePattern);
                    if (freshMax != null && !freshMax.isBlank()) {
                        retryBase = Math.max(retryBase, parseSeq(freshMax));
                    }
                    nextSeq = retryBase + 1;
                }
            }
        }
        throw new BizException(500, "编号生成失败，请重试");
    }

    private int parseSeq(String maxNo) {
        int idx = maxNo.lastIndexOf('-');
        if (idx < 0 || idx == maxNo.length() - 1) {
            throw new BizException(500, "编号生成失败：已有编号格式非法");
        }
        try {
            return Integer.parseInt(maxNo.substring(idx + 1));
        } catch (NumberFormatException ex) {
            throw new BizException(500, "编号生成失败：已有编号格式非法");
        }
    }
}
