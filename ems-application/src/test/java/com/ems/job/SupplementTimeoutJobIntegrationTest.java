package com.ems.job;

import com.ems.common.enums.Role;
import com.ems.equipment.entity.EqCategory;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.entity.EqLocation;
import com.ems.repair.service.SupplementTimeoutScanner;
import com.ems.support.CommitTestSupport;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T52 补充报修超时扫描：
 * 待同意且（超过 4 小时未处理 或 主报修人已停用）且未发过代行通知 → 写 notified_proxy_at 并通知本车间主管 + 全体设备管理员；
 * 重复执行不重复通知。
 */
class SupplementTimeoutJobIntegrationTest extends CommitTestSupport {

    @Autowired
    private SupplementTimeoutScanner scanner;

    private SysDepartment deptA;
    private SysUser equip;
    private SysUser supA;
    private SysUser supB;
    private SysUser reporterActive;
    private SysUser reporterDisabled;
    private SysUser applicant;
    private SysUser tech;
    private EqEquipment equipment;
    private long requestActive;
    private long requestDisabled;
    private long orderActive;
    private long orderDisabled;

    @BeforeEach
    void setUp() {
        deptA = createDept("超时一车间");
        SysDepartment deptB = createDept("超时二车间");
        equip = createUser("jbequip", Role.EQUIP_MANAGER, null, false);
        supA = createUser("jbsupA", Role.OPERATOR, deptA.getId(), true);
        supB = createUser("jbsupB", Role.OPERATOR, deptB.getId(), true);
        reporterActive = createUser("jbrepA", Role.OPERATOR, deptA.getId(), false);
        reporterDisabled = createUser("jbrepB", Role.OPERATOR, deptA.getId(), false);
        applicant = createUser("jbapp", Role.OPERATOR, deptA.getId(), false);
        tech = createUser("jbtech", Role.TECHNICIAN, deptA.getId(), false);
        EqCategory category = createCategory("超时分类", unique("JT"));
        EqLocation location = createLocation(0, 3, "超时产线");
        equipment = createEquipment("超时测试设备", category.getId(), location.getId(), deptA.getId());
        jdbcTemplate.update("UPDATE sys_user SET status = 0 WHERE id = ?", reporterDisabled.getId());

        LocalDateTime now = LocalDateTime.now();
        requestActive = insertRequestRow(equipment.getId(), deptA.getId(), reporterActive.getId(), true,
                now.minusHours(6));
        orderActive = insertWorkOrderRow(requestActive, equipment.getId(), deptA.getId(), tech.getId(),
                "IN_PROGRESS", now.minusHours(6));
        requestDisabled = insertRequestRow(equipment.getId(), deptA.getId(), reporterDisabled.getId(), true,
                now.minusHours(2));
        orderDisabled = insertWorkOrderRow(requestDisabled, equipment.getId(), deptA.getId(), tech.getId(),
                "IN_PROGRESS", now.minusHours(2));
    }

    @Test
    void scan_notifiesTimeoutAndDisabledReporterOnce_andSkipsFreshOrHandled() {
        LocalDateTime now = LocalDateTime.now();
        long timeoutId = insertSupplementRow(requestActive, orderActive, equipment.getId(), deptA.getId(),
                applicant.getId(), "PENDING_APPROVAL", now.minusHours(5), null);
        long disabledReporterId = insertSupplementRow(requestDisabled, orderDisabled, equipment.getId(),
                deptA.getId(), applicant.getId(), "PENDING_APPROVAL", now.minusHours(1), null);
        // 主报修人启用且未超 4 小时 → 不通知
        long freshId = insertSupplementRow(requestActive, orderActive, equipment.getId(), deptA.getId(),
                applicant.getId(), "PENDING_APPROVAL", now.minusHours(1), null);
        // 已处理 / 已通知过 → 跳过
        insertSupplementRow(requestActive, orderActive, equipment.getId(), deptA.getId(),
                applicant.getId(), "MERGED", now.minusHours(6), null);
        insertSupplementRow(requestActive, orderActive, equipment.getId(), deptA.getId(),
                applicant.getId(), "PENDING_APPROVAL", now.minusHours(6), now.minusHours(1));

        int notified = scanner.scanTimeout();

        assertThat(notified).isEqualTo(2);
        assertThat(notifiedProxyAt(timeoutId)).isNotNull();
        assertThat(notifiedProxyAt(disabledReporterId)).isNotNull();
        assertThat(notifiedProxyAt(freshId)).isNull();
        assertThat(supplementNo(timeoutId)).isNotBlank();

        // 设备管理员与一车间主管各收到 2 条；二车间主管不相关
        assertThat(timeoutMessageCount(equip.getId())).isEqualTo(2);
        assertThat(timeoutMessageCount(supA.getId())).isEqualTo(2);
        assertThat(timeoutMessageCount(supB.getId())).isZero();
        String content = stringValue("SELECT content FROM nt_message WHERE receiver_id = ? "
                + "AND msg_type = 'SUPPLEMENT_TIMEOUT' ORDER BY id ASC LIMIT 1", equip.getId());
        assertThat(content).contains(supplementNo(timeoutId)).contains("代行");
        String title = stringValue("SELECT title FROM nt_message WHERE receiver_id = ? "
                + "AND msg_type = 'SUPPLEMENT_TIMEOUT' LIMIT 1", equip.getId());
        assertThat(title).isEqualTo("补充报修超时未处理");
        assertThat(countMessagesContaining(supplementNo(freshId))).isZero();

        // 重复执行幂等：notified_proxy_at 已写入 → 不再通知
        assertThat(scanner.scanTimeout()).isZero();
        assertThat(timeoutMessageCount(equip.getId())).isEqualTo(2);
        assertThat(timeoutMessageCount(supA.getId())).isEqualTo(2);
    }

    private LocalDateTime notifiedProxyAt(long supplementId) {
        return jdbcTemplate.queryForObject("SELECT notified_proxy_at FROM rp_supplement WHERE id = ?",
                LocalDateTime.class, supplementId);
    }

    private String supplementNo(long supplementId) {
        return jdbcTemplate.queryForObject("SELECT supplement_no FROM rp_supplement WHERE id = ?",
                String.class, supplementId);
    }

    private int timeoutMessageCount(long receiverId) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM nt_message WHERE receiver_id = ? "
                + "AND msg_type = 'SUPPLEMENT_TIMEOUT'", Integer.class, receiverId);
        return count == null ? 0 : count;
    }

    private int countMessagesContaining(String keyword) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM nt_message WHERE msg_type = "
                + "'SUPPLEMENT_TIMEOUT' AND content LIKE ?", Integer.class, "%" + keyword + "%");
        return count == null ? 0 : count;
    }

    private String stringValue(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, String.class, args);
    }
}
