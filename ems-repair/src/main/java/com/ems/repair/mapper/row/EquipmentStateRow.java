package com.ems.repair.mapper.row;

public class EquipmentStateRow {

    private Long equipmentId;
    private String status;
    private Integer manualMaintenance;
    private Integer hasActiveDowntime;

    public Long getEquipmentId() { return equipmentId; }
    public void setEquipmentId(Long equipmentId) { this.equipmentId = equipmentId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getManualMaintenance() { return manualMaintenance; }
    public void setManualMaintenance(Integer manualMaintenance) { this.manualMaintenance = manualMaintenance; }
    public Integer getHasActiveDowntime() { return hasActiveDowntime; }
    public void setHasActiveDowntime(Integer hasActiveDowntime) { this.hasActiveDowntime = hasActiveDowntime; }
}
