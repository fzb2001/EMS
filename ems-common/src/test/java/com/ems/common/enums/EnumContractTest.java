package com.ems.common.enums;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 枚举契约测试：状态集合语义与中文标签是接口下发的唯一来源。
 */
class EnumContractTest {

    @Test
    void workOrderStatus_activeAndTerminalSetsMatchSpec() {
        assertThat(WorkOrderStatus.PENDING.isActive()).isTrue();
        assertThat(WorkOrderStatus.ASSIGNED.isActive()).isTrue();
        assertThat(WorkOrderStatus.IN_PROGRESS.isActive()).isTrue();
        assertThat(WorkOrderStatus.WAITING_CONFIRM.isActive()).isTrue();
        assertThat(WorkOrderStatus.CLOSED.isActive()).isFalse();
        assertThat(WorkOrderStatus.CANCELLED.isActive()).isFalse();

        assertThat(WorkOrderStatus.CLOSED.isTerminal()).isTrue();
        assertThat(WorkOrderStatus.CANCELLED.isTerminal()).isTrue();
        assertThat(WorkOrderStatus.PENDING.isTerminal()).isFalse();

        Set<WorkOrderStatus> active = EnumSet.noneOf(WorkOrderStatus.class);
        for (WorkOrderStatus s : WorkOrderStatus.values()) {
            if (s.isActive()) {
                active.add(s);
            }
        }
        assertThat(active).containsExactlyInAnyOrder(
                WorkOrderStatus.PENDING, WorkOrderStatus.ASSIGNED,
                WorkOrderStatus.IN_PROGRESS, WorkOrderStatus.WAITING_CONFIRM);
    }

    @Test
    void labels_matchBusinessGlossary() {
        assertThat(WorkOrderStatus.PENDING.getLabel()).isEqualTo("待派工");
        assertThat(WorkOrderStatus.ASSIGNED.getLabel()).isEqualTo("已派工");
        assertThat(WorkOrderStatus.IN_PROGRESS.getLabel()).isEqualTo("维修中");
        assertThat(WorkOrderStatus.WAITING_CONFIRM.getLabel()).isEqualTo("待确认");
        assertThat(WorkOrderStatus.CLOSED.getLabel()).isEqualTo("已关闭");
        assertThat(WorkOrderStatus.CANCELLED.getLabel()).isEqualTo("已取消");

        assertThat(EquipmentStatus.RUNNING.getLabel()).isEqualTo("运行中");
        assertThat(EquipmentStatus.MAINTENANCE.getLabel()).isEqualTo("维修中");
        assertThat(EquipmentStatus.STOPPED.getLabel()).isEqualTo("停用");
        assertThat(EquipmentStatus.SCRAPPED.getLabel()).isEqualTo("报废");

        assertThat(Priority.URGENT.getLabel()).isEqualTo("紧急");
        assertThat(Priority.NORMAL.getLabel()).isEqualTo("一般");
        assertThat(Priority.LOW.getLabel()).isEqualTo("低");

        assertThat(SupplementStatus.PENDING_APPROVAL.getLabel()).isEqualTo("待同意");
        assertThat(SupplementStatus.MERGED.getLabel()).isEqualTo("已并入");
        assertThat(SupplementStatus.INVALID.getLabel()).isEqualTo("已失效");
    }

    @Test
    void everyEnumHasNonBlankLabelAndCodeEqualsName() {
        for (Class<? extends LabeledEnum> type : allLabeledEnums()) {
            LabeledEnum[] constants = type.getEnumConstants();
            assertThat(constants).as(type.getSimpleName()).isNotEmpty();
            for (LabeledEnum item : constants) {
                assertThat(item.getCode()).as(type.getSimpleName()).isEqualTo(((Enum<?>) item).name());
                assertThat(item.getLabel()).as(type.getSimpleName() + "." + item.getCode())
                        .isNotBlank();
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Iterable<Class<? extends LabeledEnum>> allLabeledEnums() {
        return Arrays.asList(
                Role.class, EquipmentStatus.class, OrderType.class, WorkOrderStatus.class,
                Priority.class, RequestStatus.class, SupplementStatus.class,
                StockChangeType.class, PmPlanStatus.class, PmGenResult.class, WorkOrderAction.class,
                MessageType.class);
    }
}
