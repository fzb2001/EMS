package com.ems.repair.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ems.common.enums.MessageType;
import com.ems.common.enums.SupplementStatus;
import com.ems.repair.entity.RpSupplement;
import com.ems.repair.mapper.RpSupplementMapper;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * T52 补充报修超时扫描（每 30 分钟）：
 * 待同意、未发过代行通知，且提交超过 4 小时或主报修人已停用 → 写入 notified_proxy_at 并通知
 * 该设备所属车间的主管 + 全体设备管理员（SUPPLEMENT_TIMEOUT）。依赖 notified_proxy_at 幂等，不重复通知。
 */
@Service
public class SupplementTimeoutScanner {

    private static final Logger log = LoggerFactory.getLogger(SupplementTimeoutScanner.class);

    private final RpSupplementMapper supplementMapper;
    private final SysUserMapper userMapper;
    private final NotifyService notifyService;

    public SupplementTimeoutScanner(RpSupplementMapper supplementMapper, SysUserMapper userMapper,
                                    NotifyService notifyService) {
        this.supplementMapper = supplementMapper;
        this.userMapper = userMapper;
        this.notifyService = notifyService;
    }

    /** @return 本次新发出代行通知的补充报修条数 */
    public int scanTimeout() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime deadline = now.minusHours(SupplementService.PROXY_TIMEOUT_HOURS);
        List<RpSupplement> candidates = supplementMapper.selectTimeoutCandidates(deadline);
        int notified = 0;
        for (RpSupplement supplement : candidates) {
            // 条件更新抢占：只有仍为待同意且未通知过时才成功，避免并发或重复执行重复通知
            int claimed = supplementMapper.update(null, new LambdaUpdateWrapper<RpSupplement>()
                    .eq(RpSupplement::getId, supplement.getId())
                    .eq(RpSupplement::getStatus, SupplementStatus.PENDING_APPROVAL.name())
                    .isNull(RpSupplement::getNotifiedProxyAt)
                    .set(RpSupplement::getNotifiedProxyAt, now));
            if (claimed == 0) {
                continue;
            }
            String applicantName = userNameOf(supplement.getApplicantId());
            String content = "补充报修 " + supplement.getSupplementNo() + "（申请人 " + applicantName
                    + "）等待主报修人处理已超过 " + SupplementService.PROXY_TIMEOUT_HOURS
                    + " 小时或主报修人已停用，请及时登录系统代行审批";
            notifyService.sendToEquipManagersAndSupervisorsAfterCommit(supplement.getDeptId(),
                    MessageType.SUPPLEMENT_TIMEOUT, "补充报修超时未处理", content,
                    NotifyService.REF_SUPPLEMENT, supplement.getId());
            notified++;
            log.info("补充报修超时扫描：已通知代行 supplementId={}, supplementNo={}",
                    supplement.getId(), supplement.getSupplementNo());
        }
        return notified;
    }

    private String userNameOf(Long userId) {
        if (userId == null) {
            return "用户";
        }
        SysUser user = userMapper.selectById(userId);
        return user == null ? "用户#" + userId : user.getRealName();
    }
}
