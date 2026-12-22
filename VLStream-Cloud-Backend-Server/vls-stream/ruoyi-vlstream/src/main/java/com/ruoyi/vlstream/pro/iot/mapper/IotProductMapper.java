package com.ruoyi.vlstream.pro.iot.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ruoyi.vlstream.pro.iot.entity.IotProduct;
import com.ruoyi.vlstream.pro.iot.entity.IotTemplateSummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface IotProductMapper extends BaseMapper<IotProduct> {

    // Only system seeds have no source. A user's "save as template" remains private even in tenant 000000.
    String VISIBLE = "p.del_flag = '0' AND p.is_template = 1 AND p.status = 'PUBLISHED' " +
        "AND (p.tenant_id = #{tenantId} OR (p.tenant_id = '000000' AND p.source_template_id IS NULL)) ";
    String PAGE_VISIBLE = VISIBLE + "<if test='tenantOnly'>AND p.tenant_id=#{tenantId} AND p.source_template_id IS NOT NULL </if>";
    String CATEGORY = "COALESCE(NULLIF(p.category,''),'未分类')";
    String MATCH_GATEWAY = " FROM iot_gateway_endpoint e WHERE e.tenant_id=p.tenant_id " +
        "AND e.product_id=p.id AND e.del_flag='0'";
    String WITH_MAPPING = " AND e.register_mapping_json IS NOT NULL AND TRIM(e.register_mapping_json) NOT IN ('', '[]')";
    String SCOPE_FILTER = "<choose>" +
        "<when test=\"nodeScope == 'SUB_DEVICE'\">AND p.node_type = 'SUB_DEVICE' </when>" +
        "<when test=\"nodeScope == 'ALL'\"></when>" +
        "<otherwise>AND p.node_type &lt;&gt; 'SUB_DEVICE' </otherwise>" +
        "</choose>";

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT p.* FROM iot_product p WHERE " + VISIBLE + "AND p.node_type <> 'SUB_DEVICE' " +
            "ORDER BY CASE WHEN p.tenant_id = '000000' THEN 0 ELSE 1 END, p.create_time DESC")
    List<IotProduct> selectVisibleTemplates(@Param("tenantId") String tenantId);

    @InterceptorIgnore(tenantLine = "true")
    @Select("<script>SELECT p.* FROM iot_product p WHERE " + VISIBLE + SCOPE_FILTER +
            "ORDER BY CASE WHEN p.tenant_id = '000000' THEN 0 ELSE 1 END, p.create_time DESC</script>")
    List<IotProduct> selectVisibleTemplatesScoped(@Param("tenantId") String tenantId,
                                                  @Param("nodeScope") String nodeScope);

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT p.* FROM iot_product p WHERE p.id = #{id} AND " + VISIBLE + "LIMIT 1")
    IotProduct selectVisibleTemplateById(@Param("id") String id, @Param("tenantId") String tenantId);

    @InterceptorIgnore(tenantLine = "true")
    @Select("<script>SELECT DISTINCT " + CATEGORY + " FROM iot_product p WHERE " + PAGE_VISIBLE + SCOPE_FILTER +
            "ORDER BY 1</script>")
    List<String> selectTemplateCategories(@Param("tenantId") String tenantId,
                                          @Param("nodeScope") String nodeScope, @Param("tenantOnly") boolean tenantOnly);

    @InterceptorIgnore(tenantLine = "true")
    @Select("<script>SELECT DISTINCT p.protocol_type FROM iot_product p WHERE " + PAGE_VISIBLE + SCOPE_FILTER +
            "ORDER BY 1</script>")
    List<String> selectTemplateProtocols(@Param("tenantId") String tenantId,
                                         @Param("nodeScope") String nodeScope, @Param("tenantOnly") boolean tenantOnly);

    @InterceptorIgnore(tenantLine = "true")
    @Select("<script>" +
        "SELECT p.id,p.tenant_id,p.source_template_id,p.product_key,p.name,p.vendor,p.node_type,p.protocol_type,p.data_format," +
        "p.trait_codes_json,p.icon_url,p.description,p.serial_params," + CATEGORY + " AS category," +
        "(SELECT COUNT(*) FROM iot_protocol_codec c WHERE c.tenant_id=p.tenant_id " +
        "AND c.product_id=p.id AND c.del_flag='0' AND c.enabled=1) AS codec_count," +
        "(SELECT COUNT(*)" + MATCH_GATEWAY + ") AS endpoint_count," +
        "EXISTS(SELECT 1" + MATCH_GATEWAY + WITH_MAPPING + " AND e.protocol_type IN ('MODBUS_TCP','MODBUS_RTU')) AS has_modbus," +
        "EXISTS(SELECT 1" + MATCH_GATEWAY + WITH_MAPPING + " AND e.protocol_type='SNMP') AS has_snmp " +
        "FROM iot_product p WHERE " + PAGE_VISIBLE + SCOPE_FILTER +
        "<if test='keyword != null'>AND (LOCATE(LOWER(#{keyword}),LOWER(p.name))>0 " +
        "OR LOCATE(LOWER(#{keyword}),LOWER(p.vendor))>0 OR LOCATE(LOWER(#{keyword}),LOWER(p.product_key))>0 " +
        "OR LOCATE(LOWER(#{keyword}),LOWER(p.description))>0) </if>" +
        "<if test='category != null'>AND " + CATEGORY + "=#{category} </if>" +
        "<if test='protocolType != null'>AND p.protocol_type=#{protocolType} </if>" +
        "<if test='mappedOnly'>AND EXISTS(SELECT 1" + MATCH_GATEWAY + WITH_MAPPING +
        " AND e.protocol_type IN ('MODBUS_TCP','MODBUS_RTU','SNMP')) </if>" +
        "ORDER BY has_snmp DESC,has_modbus DESC,codec_count DESC," +
        "CASE WHEN p.tenant_id='000000' THEN 0 ELSE 1 END,p.create_time DESC,p.id</script>")
    Page<IotTemplateSummary> selectTemplatePage(Page<IotTemplateSummary> page, @Param("tenantId") String tenantId,
                                                @Param("keyword") String keyword, @Param("category") String category,
                                                @Param("protocolType") String protocolType, @Param("mappedOnly") boolean mappedOnly,
                                                @Param("nodeScope") String nodeScope, @Param("tenantOnly") boolean tenantOnly);

    @InterceptorIgnore(tenantLine = "true")
    @Select("SELECT * FROM iot_product WHERE id = #{id} AND tenant_id = #{tenantId} AND del_flag = '0' LIMIT 1")
    IotProduct selectByIdScoped(@Param("id") String id, @Param("tenantId") String tenantId);
}
