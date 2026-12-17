package com.ems;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * EMS 设备维修管理系统启动类。
 * <p>位于 com.ems 根包，扫描 common 与各业务模块组件。</p>
 */
@SpringBootApplication
@EnableScheduling
@MapperScan({"com.ems.system.mapper", "com.ems.equipment.mapper",
        "com.ems.schedule.mapper", "com.ems.spare.mapper", "com.ems.repair.mapper",
        "com.ems.stat.mapper", "com.ems.pm.mapper"})
public class EmsApplication {

    public static void main(String[] args) {
        SpringApplication.run(EmsApplication.class, args);
    }
}
