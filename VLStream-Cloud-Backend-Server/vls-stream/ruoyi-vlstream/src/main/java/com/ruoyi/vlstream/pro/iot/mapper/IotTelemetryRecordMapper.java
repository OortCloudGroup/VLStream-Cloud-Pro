package com.ruoyi.vlstream.pro.iot.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ruoyi.vlstream.pro.iot.entity.IotTelemetryRecord;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface IotTelemetryRecordMapper extends BaseMapper<IotTelemetryRecord> {
    @Insert({"<script>",
        "INSERT INTO iot_telemetry_record (tenant_id, device_id, product_id, identifier, value_num, value_str, payload_json, reported_at) VALUES",
        "<foreach collection='items' item='r' separator=','>",
        "(#{r.tenantId}, #{r.deviceId}, #{r.productId}, #{r.identifier}, #{r.valueNum}, #{r.valueStr}, #{r.payloadJson}, #{r.reportedAt})",
        "</foreach>",
        "</script>"})
    int insertReadings(@Param("items") List<IotTelemetryRecord> items);
}
