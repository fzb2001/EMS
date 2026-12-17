package com.ems.repair.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("rp_supplement")
public class RpSupplement {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String supplementNo;
    private Long requestId;
    private Long workOrderId;
    private Long equipmentId;
    private Long deptId;
    private Long applicantId;
    private String supplementDesc;
    private String photos;
    private String status;
    private Long approvedBy;
    private LocalDateTime approvedAt;
    private Integer isProxy;
    private String rejectReason;
    private LocalDateTime notifiedProxyAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSupplementNo() { return supplementNo; }
    public void setSupplementNo(String supplementNo) { this.supplementNo = supplementNo; }
    public Long getRequestId() { return requestId; }
    public void setRequestId(Long requestId) { this.requestId = requestId; }
    public Long getWorkOrderId() { return workOrderId; }
    public void setWorkOrderId(Long workOrderId) { this.workOrderId = workOrderId; }
    public Long getEquipmentId() { return equipmentId; }
    public void setEquipmentId(Long equipmentId) { this.equipmentId = equipmentId; }
    public Long getDeptId() { return deptId; }
    public void setDeptId(Long deptId) { this.deptId = deptId; }
    public Long getApplicantId() { return applicantId; }
    public void setApplicantId(Long applicantId) { this.applicantId = applicantId; }
    public String getSupplementDesc() { return supplementDesc; }
    public void setSupplementDesc(String supplementDesc) { this.supplementDesc = supplementDesc; }
    public String getPhotos() { return photos; }
    public void setPhotos(String photos) { this.photos = photos; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getApprovedBy() { return approvedBy; }
    public void setApprovedBy(Long approvedBy) { this.approvedBy = approvedBy; }
    public LocalDateTime getApprovedAt() { return approvedAt; }
    public void setApprovedAt(LocalDateTime approvedAt) { this.approvedAt = approvedAt; }
    public Integer getIsProxy() { return isProxy; }
    public void setIsProxy(Integer isProxy) { this.isProxy = isProxy; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
    public LocalDateTime getNotifiedProxyAt() { return notifiedProxyAt; }
    public void setNotifiedProxyAt(LocalDateTime notifiedProxyAt) { this.notifiedProxyAt = notifiedProxyAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
