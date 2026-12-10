package com.ruoyi.vlstream.pro.mall.sim;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.util.Date;

@Data
@TableName("vls_sim_carrier_config")
public class VlsSimCarrierConfig {
    @TableId
    private String id;
    private String tenantId;
    private String providerName;
    private String endpointTemplate;
    private String httpMethod;
    private String authHeaderName;
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String apiKeyEncrypted;
    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
    private String apiKey;

    public boolean getHasApiKey() { return apiKeyEncrypted != null && !apiKeyEncrypted.isEmpty(); }
    private String extraHeadersJson;
    private String usedMbJsonPath;
    private String quotaMbJsonPath;
    private Integer timeoutMs;
    private Integer enabled;
    private String lastStatus;
    private String lastError;
    private Date lastTestedAt;
    private Integer revision;
    private Date updateTime;
}
