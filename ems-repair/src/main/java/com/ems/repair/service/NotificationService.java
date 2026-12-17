package com.ems.repair.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ems.common.enums.MessageType;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.common.web.PageResult;
import com.ems.repair.entity.NtMessage;
import com.ems.repair.mapper.NtMessageMapper;
import com.ems.repair.vo.NotificationVO;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * T42 站内通知查询与已读：仅本人可见可操作。
 */
@Service
public class NotificationService {

    private final NtMessageMapper messageMapper;

    public NotificationService(NtMessageMapper messageMapper) {
        this.messageMapper = messageMapper;
    }

    public PageResult<NotificationVO> page(int pageNum, int pageSize, boolean unreadOnly, UserContext user) {
        int num = Math.max(pageNum, 1);
        int size = pageSize <= 0 ? 10 : Math.min(pageSize, 100);
        LambdaQueryWrapper<NtMessage> wrapper = new LambdaQueryWrapper<NtMessage>()
                .eq(NtMessage::getReceiverId, user.getUserId());
        if (unreadOnly) {
            wrapper.eq(NtMessage::getIsRead, 0);
        }
        wrapper.orderByDesc(NtMessage::getCreatedAt).orderByDesc(NtMessage::getId);
        Page<NtMessage> page = messageMapper.selectPage(new Page<>(num, size), wrapper);
        List<NotificationVO> list = page.getRecords().stream().map(this::toVO).toList();
        return PageResult.of(list, page.getTotal(), num, size);
    }

    public long unreadCount(UserContext user) {
        return messageMapper.selectCount(new LambdaQueryWrapper<NtMessage>()
                .eq(NtMessage::getReceiverId, user.getUserId())
                .eq(NtMessage::getIsRead, 0));
    }

    public void markRead(Long id, UserContext user) {
        NtMessage message = messageMapper.selectById(id);
        if (message == null) {
            throw BizException.notFound("通知不存在");
        }
        if (!user.getUserId().equals(message.getReceiverId())) {
            throw BizException.forbidden("无权操作他人的通知");
        }
        if (!Integer.valueOf(1).equals(message.getIsRead())) {
            messageMapper.update(null, new LambdaUpdateWrapper<NtMessage>()
                    .eq(NtMessage::getId, id)
                    .eq(NtMessage::getIsRead, 0)
                    .set(NtMessage::getIsRead, 1)
                    .set(NtMessage::getReadAt, LocalDateTime.now()));
        }
    }

    public int readAll(UserContext user) {
        return messageMapper.update(null, new LambdaUpdateWrapper<NtMessage>()
                .eq(NtMessage::getReceiverId, user.getUserId())
                .eq(NtMessage::getIsRead, 0)
                .set(NtMessage::getIsRead, 1)
                .set(NtMessage::getReadAt, LocalDateTime.now()));
    }

    private NotificationVO toVO(NtMessage message) {
        String label;
        try {
            label = MessageType.valueOf(message.getMsgType()).getLabel();
        } catch (IllegalArgumentException | NullPointerException ex) {
            label = message.getMsgType();
        }
        return new NotificationVO(message.getId(), message.getMsgType(), label, message.getTitle(),
                message.getContent(), message.getRefType(), message.getRefId(),
                Integer.valueOf(1).equals(message.getIsRead()), message.getReadAt(), message.getCreatedAt());
    }
}
