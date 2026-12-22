package com.deepsight;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * DeepSight 后端服务启动入口。
 */
@SpringBootApplication
@MapperScan("com.deepsight.mapper")
public class DeepSightApplication {

    public static void main(String[] args) {
        SpringApplication.run(DeepSightApplication.class, args);
    }
}
