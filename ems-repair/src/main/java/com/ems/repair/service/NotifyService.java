package com.ems.repair.service;

import com.ems.common.enums.MessageType;
import com.ems.common.enums.Role;
import com.ems.repair.entity.NtMessage;
import com.ems.repair.mapper.NtMessageMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 站内信发送：统一在事务提交后（afterCommit）用 REQUIRES_NEW 新事务落库，
 * 避免主事务回滚产生幽灵通知，也避免在已提交的旧连接上写入导致通知未提交。
 */
@Service
public class NotifyService {

    public static final String REF_WORK_ORDER = "WORK_ORDER";
    public static final String REF_SUPPLEMENT = "SUPPLEMENT";

    private final NtMessageMapper messageMapper;
    private final TransactionTemplate requiresNew;

    public NotifyService(NtMessageMapper messageMapper, PlatformTransactionManager transactionManager) {
        this.messageMapper = messageMapper;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void sendAfterCommit(List<Long> receiverIds, MessageType type, String title, String content,
                                String refType, Long refId) {
        if (receiverIds == null) {
            return;
        }
        List<Long> receivers = receiverIds.stream().filter(Objects::nonNull).distinct().toList();
        if (receivers.isEmpty()) {
            return;
        }
        Runnable task = () -> requiresNew.executeWithoutResult(status -> {
            LocalDateTime now = LocalDateTime.now();
            for (Long receiverId : receivers) {
                NtMessage message = new NtMessage();
                message.setReceiverId(receiverId);
                message.setMsgType(type.name());
                message.setTitle(title);
                message.setContent(content);
                message.setRefType(refType);
                message.setRefId(refId);
                message.setIsRead(0);
                message.setCreatedAt(now);
                messageMapper.insert(message);
            }
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    public void sendToRoleAfterCommit(Role role, MessageType type, String title, String content,
                                      String refType, Long refId) {
        sendAfterCommit(messageMapper.selectEnabledUserIdsByRole(role.name()), type, title, content, refType, refId);
    }

    public void sendToEquipManagersAfterCommit(MessageType type, String title, String content,
                                               String refType, Long refId) {
        sendToRoleAfterCommit(Role.EQUIP_MANAGER, type, title, content, refType, refId);
    }

    /** 全员设备管理员 + 指定车间的启用主管（用于报完成待确认、补充报修超时代行通知） */
    public void sendToEquipManagersAndSupervisorsAfterCommit(Long deptId, MessageType type, String title,
                                                             String content, String refType, Long refId) {
        List<Long> receivers = new java.util.ArrayList<>(messageMapper.selectEnabledUserIdsByRole(
                Role.EQUIP_MANAGER.name()));
        if (deptId != null) {
            receivers.addAll(messageMapper.selectEnabledSupervisorIdsByDept(deptId));
        }
        sendAfterCommit(receivers, type, title, content, refType, refId);
    }
}
