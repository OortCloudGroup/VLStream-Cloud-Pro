package com.oortcloud.vlstream.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * AI 摄像头接入网关
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class CameraGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(CameraGatewayApplication.class, args);
    }
}
