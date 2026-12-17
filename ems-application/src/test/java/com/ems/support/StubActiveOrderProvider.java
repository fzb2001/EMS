package com.ems.support;

import com.ems.equipment.spi.EquipmentActiveOrderProvider;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 测试替身：模拟 M2 报修模块提供的活动工单摘要。
 */
public class StubActiveOrderProvider implements EquipmentActiveOrderProvider {

    public final Map<Long, ActiveOrderInfo> activeOrders = new ConcurrentHashMap<>();

    @Override
    public Optional<ActiveOrderInfo> findActiveByEquipment(Long equipmentId) {
        return Optional.ofNullable(activeOrders.get(equipmentId));
    }
}
