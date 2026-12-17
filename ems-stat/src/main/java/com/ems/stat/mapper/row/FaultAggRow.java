package com.ems.stat.mapper.row;

public class FaultAggRow {

    private Long equipmentId;
    private Long faultCount;
    private Long downtimeMinutes;
    private Long repairSeconds;
    private Long responseSeconds;

    public Long getEquipmentId() { return equipmentId; }
    public void setEquipmentId(Long equipmentId) { this.equipmentId = equipmentId; }
    public Long getFaultCount() { return faultCount; }
    public void setFaultCount(Long faultCount) { this.faultCount = faultCount; }
    public Long getDowntimeMinutes() { return downtimeMinutes; }
    public void setDowntimeMinutes(Long downtimeMinutes) { this.downtimeMinutes = downtimeMinutes; }
    public Long getRepairSeconds() { return repairSeconds; }
    public void setRepairSeconds(Long repairSeconds) { this.repairSeconds = repairSeconds; }
    public Long getResponseSeconds() { return responseSeconds; }
    public void setResponseSeconds(Long responseSeconds) { this.responseSeconds = responseSeconds; }
}
