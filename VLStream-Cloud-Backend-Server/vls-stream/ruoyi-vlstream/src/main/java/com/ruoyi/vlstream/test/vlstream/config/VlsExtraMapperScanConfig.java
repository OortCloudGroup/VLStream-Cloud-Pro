package com.ruoyi.vlstream.test.vlstream.config;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

@Configuration
@MapperScan(
    basePackages = {
        "com.ruoyi.vlstream.test.vlstream.gateway",
        "com.ruoyi.vlstream.test.vlstream.finetune",
        "com.ruoyi.vlstream.test.vlstream.scene"
    },
    annotationClass = Mapper.class
)
public class VlsExtraMapperScanConfig {
}
