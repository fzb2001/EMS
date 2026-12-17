package com.ems.init;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * T56 种子数据初始化入口：仅 {@code --spring.profiles.active=init} 时执行。
 * 默认初始化完成后退出（{@code ems.init.exit=true}），便于部署脚本一键初始化；
 * 如需初始化后继续运行可设置 {@code EMS_INIT_EXIT=false}。
 */
@Component
@Profile("init")
public class InitRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(InitRunner.class);

    private final SeedDataService seedDataService;
    private final ApplicationContext applicationContext;
    private final boolean exitAfterInit;

    public InitRunner(SeedDataService seedDataService, ApplicationContext applicationContext,
                      @Value("${ems.init.exit:true}") boolean exitAfterInit) {
        this.seedDataService = seedDataService;
        this.applicationContext = applicationContext;
        this.exitAfterInit = exitAfterInit;
    }

    @Override
    public void run(String... args) {
        SeedDataService.SeedSummary summary = seedDataService.init();
        log.info("种子数据初始化完成：{}", summary);
        if (exitAfterInit) {
            int code = SpringApplication.exit(applicationContext, () -> 0);
            System.exit(code);
        }
    }
}
