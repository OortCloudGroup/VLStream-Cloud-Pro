package com.ruoyi.vlstream.test.vlstream.service;

import cn.hutool.json.JSONObject;
import org.apache.commons.lang3.StringUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Structured exception carrying VLS-Protocol 4.11 smartRule status and error codes.
 */
public class SmartRuleProtocolException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private static final Map<Integer, String> ERR_CODE_MESSAGES;

    static {
        Map<Integer, String> map = new HashMap<>();
        map.put(4001, "报文结构或字段不合法（请检查必填项、类型与键名）");
        map.put(4002, "当前固件不支持执行该事件类型（草稿类型不可启用）");
        map.put(4003, "超出设备容量限制（最多 24 条规则、同时启用 8 条、并发模型 2 个、rules 不超过 36 KB）");
        map.put(4004, "检测区域或警戒线坐标不合法");
        map.put(4005, "布防时段格式错误或存在重叠");
        map.put(4006, "联动方式不受支持或配置冲突（事件录像须同时开启上报中心，音频与草稿规则禁止联动）");
        map.put(4007, "规则 ID 不可使用保留前缀 ordinary_，或模型/检测类别不符合白名单");
        map.put(4008, "人脸标记参数不合法（姓名超长/含非法字符，或入库标志未成对传递）");
        map.put(4041, "未找到对应的人脸检测规则，请刷新配置列表");
        map.put(4042, "未找到对应的人脸抓拍记录，请刷新人脸列表");
        map.put(4091, "设备配置已被其他会话更新（revision 冲突或已达上限），请重新读取最新配置后再保存");
        map.put(4092, "暂无法采集参考图（请确认规则已启用、为静物规则、设备已校时且处于布防时段内）");
        map.put(4093, "该人脸记录已被其他会话修改，请刷新人脸列表后重新确认");
        map.put(4131, "人脸抓拍列表超出 MQTT 128 KiB 包长上限，请勿重试整包查询，可改用原厂管理后台查看");
        map.put(4221, "该人脸抓拍质量不足，无法提取有效识别特征，请仅保存姓名或更换清晰正面抓拍");
        map.put(4291, "本规则已命名人脸数已达 32 条上限，请先清除旧姓名后再试");
        map.put(5001, "设备规则引擎预构建失败，原配置未变更");
        map.put(5002, "设备配置文件写入失败，原配置未变更");
        map.put(5031, "设备标识或人脸存储目录暂不可用，请检查设备存储后重试");
        ERR_CODE_MESSAGES = Collections.unmodifiableMap(map);
    }

    private final int protocolCode;
    private final int errCode;
    private final String deviceMsg;
    private final String errDetail;
    private final String operate;

    public SmartRuleProtocolException(int protocolCode, int errCode, String message) {
        this(protocolCode, errCode, message, "", "", "");
    }

    public SmartRuleProtocolException(int protocolCode, int errCode, String message,
                                      String deviceMsg, String errDetail, String operate) {
        super(message);
        this.protocolCode = protocolCode;
        this.errCode = errCode;
        this.deviceMsg = StringUtils.defaultString(deviceMsg);
        this.errDetail = StringUtils.defaultString(errDetail);
        this.operate = StringUtils.defaultString(operate);
    }

    public static SmartRuleProtocolException validation(int code, int errCode, String message) {
        return new SmartRuleProtocolException(code, errCode, message, "", message, "");
    }

    public static SmartRuleProtocolException timeout(String operate) {
        return new SmartRuleProtocolException(
            504,
            0,
            "设备回执超时，可能固件尚未升级支持 4.11 Smart 协议，请确认固件版本或刷新核实",
            "",
            "",
            operate
        );
    }

    public static SmartRuleProtocolException fromDeviceReply(String operate, JSONObject reply) {
        Integer rawCode = reply == null ? null : reply.getInt("code");
        int code = rawCode == null || rawCode < 400 ? 500 : rawCode;
        Integer rawErrCode = reply == null ? null : reply.getInt("errCode");
        int errCode = rawErrCode == null ? 0 : rawErrCode;
        String deviceMsg = reply == null ? "" : StringUtils.defaultString(reply.getStr("msg"));
        String errDetail = reply == null ? "" : StringUtils.defaultString(reply.getStr("errDetail"));
        String mapped = ERR_CODE_MESSAGES.get(errCode);
        String finalMsg;
        if (mapped != null) {
            finalMsg = StringUtils.isNotBlank(errDetail) ? mapped + "：" + errDetail : mapped;
        } else if (StringUtils.isNotBlank(errDetail)) {
            finalMsg = StringUtils.isNotBlank(deviceMsg) ? deviceMsg + "：" + errDetail : errDetail;
        } else if (StringUtils.isNotBlank(deviceMsg)) {
            finalMsg = "设备操作失败：" + deviceMsg;
        } else {
            finalMsg = "设备拒绝 Smart 协议请求（code=" + code + ", errCode=" + errCode + "）";
        }
        return new SmartRuleProtocolException(code, errCode, finalMsg, deviceMsg, errDetail, operate);
    }

    public int getProtocolCode() {
        return protocolCode;
    }

    public int getErrCode() {
        return errCode;
    }

    public String getDeviceMsg() {
        return deviceMsg;
    }

    public String getErrDetail() {
        return errDetail;
    }

    public String getOperate() {
        return operate;
    }
}
