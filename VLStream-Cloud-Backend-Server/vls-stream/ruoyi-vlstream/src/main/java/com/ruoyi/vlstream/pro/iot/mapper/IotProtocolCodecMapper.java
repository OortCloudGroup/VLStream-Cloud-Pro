package com.ruoyi.vlstream.pro.iot.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ruoyi.vlstream.pro.iot.entity.IotProtocolCodec;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface IotProtocolCodecMapper extends BaseMapper<IotProtocolCodec> {
    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT id,name,codec_type,direction,script_content,mapping_json,source_parser_uid,source_parser_version FROM iot_protocol_codec " +
        "WHERE tenant_id=#{tenantId} AND product_id=#{productId} AND enabled=1 AND del_flag='0' " +
        "ORDER BY update_time DESC,id DESC")
    List<IotProtocolCodec> selectTemplateRules(@Param("tenantId") String tenantId, @Param("productId") String productId);
}
