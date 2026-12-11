package com.ruoyi.vlstream.pro.iot.service;

import cn.hutool.json.JSONException;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.common.ProAuthContext;
import com.ruoyi.vlstream.pro.iot.entity.IotBimLayout;
import com.ruoyi.vlstream.pro.iot.mapper.IotBimLayoutMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class IotBimLayoutService {

    private static final Pattern TEMPLATE_ID = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");
    private final IotBimLayoutMapper layoutMapper;

    public Map<String, Object> getLayout(String templateId) {
        IotBimLayout row = layoutMapper.selectOne(layoutQuery(ProAuthContext.requireTenantId(), templateId));
        return row == null ? emptyView(templateId) : toView(row, true);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveLayout(String templateId, BimLayoutSaveRequest req) {
        String tenantId = ProAuthContext.requireTenantId();
        LambdaQueryWrapper<IotBimLayout> query = layoutQuery(tenantId, templateId);
        if (req == null) {
            throw new ServiceException("BIM 布局不能为空", 400);
        }
        String style = normalizeStyle(req.getStylePreset());
        String pinsJson = JSONUtil.toJsonStr(normalizePins(req.getPins()));
        IotBimLayout row = layoutMapper.selectOne(query.last("FOR UPDATE"));
        boolean insert = row == null;
        Date now = new Date();
        String username = ProAuthContext.currentUsername();
        if (insert) {
            row = new IotBimLayout();
            row.setId(UUID.randomUUID().toString());
            row.setTenantId(tenantId);
            row.setTemplateId(templateId);
            row.setCreateBy(username);
            row.setCreateTime(now);
        }
        row.setRevision(row.getRevision() == null ? 1 : row.getRevision() + 1);
        row.setStylePreset(style);
        row.setPinsJson(pinsJson);
        row.setUpdateBy(username);
        row.setUpdateTime(now);
        if (insert) {
            layoutMapper.insert(row);
        } else {
            layoutMapper.updateById(row);
        }
        return toView(row, true);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> resetLayout(String templateId) {
        layoutMapper.delete(layoutQuery(ProAuthContext.requireTenantId(), templateId));
        return emptyView(templateId);
    }

    private LambdaQueryWrapper<IotBimLayout> layoutQuery(String tenantId, String templateId) {
        if (templateId == null || !TEMPLATE_ID.matcher(templateId).matches()) {
            throw new ServiceException("无效的 BIM 模板 ID", 400);
        }
        return new LambdaQueryWrapper<IotBimLayout>()
                .eq(IotBimLayout::getTenantId, tenantId)
                .eq(IotBimLayout::getTemplateId, templateId);
    }

    private String normalizeStyle(String stylePreset) {
        if (StringUtils.isBlank(stylePreset)) {
            return "day";
        }
        String style = stylePreset.trim().toLowerCase(Locale.ROOT);
        if (!"day".equals(style) && !"night".equals(style) && !"blueprint".equals(style)) {
            throw new ServiceException("无效的主题预设: " + stylePreset, 400);
        }
        return style;
    }

    private Map<String, PinOverrideDto> normalizePins(Map<String, PinOverrideDto> pins) {
        Map<String, PinOverrideDto> normalized = new LinkedHashMap<>();
        if (pins == null) {
            return normalized;
        }
        if (pins.size() > 500) {
            throw new ServiceException("BIM 标记数量不能超过 500", 400);
        }
        for (Map.Entry<String, PinOverrideDto> entry : pins.entrySet()) {
            String key = StringUtils.trimToEmpty(entry.getKey());
            if (StringUtils.isBlank(key) || key.length() > 64) {
                continue;
            }
            PinOverrideDto pin = entry.getValue();
            if (pin == null || pin.getX() == null || pin.getY() == null
                    || !Double.isFinite(pin.getX()) || !Double.isFinite(pin.getY())) {
                throw new ServiceException("BIM 标记坐标无效: " + key, 400);
            }
            PinOverrideDto result = new PinOverrideDto();
            result.setX(clampAndRound(pin.getX(), 1000.0));
            result.setY(clampAndRound(pin.getY(), 620.0));
            result.setFloorIndex(pin.getFloorIndex() == null ? 0 : Math.max(0, pin.getFloorIndex()));
            result.setZoneLabel(StringUtils.left(StringUtils.trimToEmpty(pin.getZoneLabel()), 64));
            normalized.put(key, result);
        }
        return normalized;
    }

    private double clampAndRound(double value, double max) {
        return Math.round(Math.max(0.0, Math.min(value, max)) * 10.0) / 10.0;
    }

    private Map<String, Object> emptyView(String templateId) {
        IotBimLayout row = new IotBimLayout();
        row.setTemplateId(templateId);
        row.setStylePreset("day");
        row.setRevision(0);
        return toView(row, false);
    }

    private Map<String, Object> toView(IotBimLayout row, boolean saved) {
        Map<String, Object> pins = new LinkedHashMap<>();
        if (StringUtils.isNotBlank(row.getPinsJson())) {
            try {
                pins.putAll(JSONUtil.parseObj(row.getPinsJson()));
            } catch (JSONException ex) {
                log.warn("Invalid pins JSON for BIM layout {}", row.getId());
            }
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("templateId", row.getTemplateId());
        view.put("stylePreset", row.getStylePreset());
        view.put("pins", pins);
        view.put("saved", saved);
        view.put("revision", row.getRevision());
        view.put("updateTime", row.getUpdateTime());
        return view;
    }

    @Data
    public static class BimLayoutSaveRequest {
        private String stylePreset;
        private Map<String, PinOverrideDto> pins;
    }

    @Data
    public static class PinOverrideDto {
        private Double x;
        private Double y;
        private Integer floorIndex;
        private String zoneLabel;
    }
}
