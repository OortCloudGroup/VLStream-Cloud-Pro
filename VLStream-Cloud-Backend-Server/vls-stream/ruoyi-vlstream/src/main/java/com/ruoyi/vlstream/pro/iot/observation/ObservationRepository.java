package com.ruoyi.vlstream.pro.iot.observation;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.vlstream.pro.iot.entity.IotDevice;
import com.ruoyi.vlstream.pro.iot.mapper.IotDeviceMapper;
import com.ruoyi.vlstream.pro.iot.service.IotDeviceService;
import com.ruoyi.vlstream.test.vlstream.service.WvpVlStreamDeviceResolver;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.ruoyi.vlstream.pro.iot.observation.CameraReport.*;

@Repository
@RequiredArgsConstructor
class ObservationRepository {
    private static final String SCOPE = " WHERE tenant_id=? AND camera_id=? AND target_id=?";
    private static final String TABLE = " FROM iot_camera_observation";
    private static final String ORDER = " ORDER BY sampled_ms DESC,id DESC";
    private final JdbcTemplate db;
    private final IotDeviceMapper devices;
    private final IotDeviceService deviceService;
    private final ObservationBindings bindings;
    private final WvpVlStreamDeviceResolver wvp;

    ObservationScope resolve(ObservationBindings.Camera b, String sensor, boolean lock) {
        if (b == null) throw denied();
        String tenant = b.getTenantId(), cameraId = b.getDeviceId();
        boolean online = wvp.verifyObservationOwner(cameraId, tenant, b.getWvpRowId());
        if (lock) lockDevice(tenant, cameraId);
        IotDevice camera = deviceService.requireOwnedDevice(cameraId, tenant);
        if (!cameraId.equals(camera.getDeviceId()) || StringUtils.isNotBlank(camera.getParentGatewayDeviceId())
                || "SUB_DEVICE".equals(camera.getNodeType()) || StringUtils.isBlank(camera.getExternalAdapterRefJson())) throw denied();
        JSONObject ref = JSONUtil.parseObj(camera.getExternalAdapterRefJson());
        if (!"VLSTREAM".equalsIgnoreCase(ref.getStr("wvpProtocol")) || !b.getWvpRowId().equals(ref.getStr("wvpRowId"))
                || !cameraId.equals(ref.getStr("deviceId", cameraId))) throw denied();
        IotDeviceMapper.DetailSource main = published(tenant, camera);
        if (sensor == null) return new ObservationScope(b, camera, camera, main.getTslJson(), online);
        if (cameraId.equals(sensor)) throw denied();
        if (lock) lockDevice(tenant, sensor);
        IotDevice child = deviceService.requireOwnedDevice(sensor, tenant);
        if (!sensor.equals(child.getDeviceId()) || !cameraId.equals(child.getParentGatewayDeviceId())
                || !"SUB_DEVICE".equals(child.getNodeType())) throw denied();
        IotDeviceMapper.DetailSource model = published(tenant, child);
        if (db.queryForList("SELECT m.id FROM iot_product_sub_model m JOIN iot_product p ON p.id=m.sub_product_id"
                + " AND p.tenant_id=m.tenant_id AND p.node_type='SUB_DEVICE' WHERE m.tenant_id=?"
                + " AND m.parent_product_id=? AND m.sub_product_id=?", String.class,
                tenant, main.getProductId(), model.getProductId()).isEmpty()) throw denied();
        return new ObservationScope(b, camera, child, model.getTslJson(), online);
    }

    private IotDeviceMapper.DetailSource published(String tenant, IotDevice device) {
        IotDeviceMapper.DetailSource row = devices.selectPublishedDetail(tenant, device.getDeviceId());
        if (row == null || !tenant.equals(device.getTenantId()) || !row.getProductId().equals(device.getProductId())
                || StringUtils.isBlank(row.getTslJson())) throw denied();
        return row;
    }

    private void lockDevice(String tenant, String device) {
        // One serialization point across JVMs, before any consistent read or business side effect.
        if (db.queryForList("SELECT id FROM iot_device WHERE tenant_id=? AND device_id=? AND del_flag='0' FOR UPDATE",
                String.class, tenant, device).size() != 1) throw denied();
    }

    ObservationScope forUser(String tenant, String device, boolean lock) {
        IotDevice target = deviceService.requireOwnedDevice(device, tenant);
        String parent = target.getParentGatewayDeviceId();
        ObservationBindings.Camera b = bindings.find(StringUtils.defaultIfBlank(parent, device));
        if (b == null || !tenant.equals(b.getTenantId())) throw denied();
        return resolve(b, StringUtils.isBlank(parent) ? null : device, lock);
    }

    static ServiceException denied() { return new ServiceException("设备或发布模型未授权", 403); }

    ObjectNode settings(ObservationScope s) {
        List<String> data = db.queryForList("SELECT settings_json FROM iot_camera_audio_settings" + SCOPE,
            String.class, s.tenant(), s.parent(), s.instance());
        return data.isEmpty() ? AudioSettings.defaults() : read(data.get(0));
    }

    ObjectNode save(ObservationScope s, ObjectNode settings) {
        int revision = settings.get("revision").intValue();
        settings.put("revision", revision + 1);
        if (revision == 0) {
            if (this.settings(s).path("revision").asInt() != 0) throw conflict();
            db.update("INSERT INTO iot_camera_audio_settings(tenant_id,camera_id,target_id,revision,settings_json)"
                + " VALUES (?,?,?,?,?)", s.tenant(), s.parent(), s.instance(), 1, settings.toString());
        } else if (db.update("UPDATE iot_camera_audio_settings SET revision=?,settings_json=?" + SCOPE + " AND revision=?",
                revision + 1, settings.toString(), s.tenant(), s.parent(), s.instance(), revision) != 1) throw conflict();
        return settings;
    }

    static ServiceException conflict() { return new ServiceException("记录或配置版本冲突", 409); }

    JSONObject receipt(ObservationScope s, String message, String hash) {
        return db.query("SELECT request_hash,reply_json FROM iot_camera_receipt WHERE tenant_id=? AND camera_id=? AND message_id=?",
            rs -> {
                if (!rs.next()) return null;
                if (!hash.equals(rs.getString(1))) throw conflict();
                return JSONUtil.parseObj(rs.getString(2));
            }, s.tenant(), s.parent(), message);
    }

    void saveReceipt(ObservationScope s, String message, String hash, JSONObject reply) {
        db.update("INSERT INTO iot_camera_receipt(tenant_id,camera_id,message_id,request_hash,reply_json) VALUES (?,?,?,?,?)",
            s.tenant(), s.parent(), message, hash, reply.toString());
    }

    boolean duplicate(ObservationScope s, CameraReport report, String hash) {
        List<String> existing = db.queryForList("SELECT fingerprint" + TABLE + SCOPE + " AND kind=? AND rule_id=? AND record_id=?",
            String.class, s.tenant(), s.parent(), s.instance(), report.kind, report.rule, report.record);
        if (existing.isEmpty()) return false;
        if (!hash.equals(existing.get(0))) throw conflict();
        return true;
    }

    void verifyInterval(ObservationScope s, CameraReport report) {
        if (!db.queryForList("SELECT id" + TABLE + SCOPE + " AND kind='flow' AND rule_id=?"
            + " AND sampled_ms>? AND started_ms<? LIMIT 1", Long.class, s.tenant(), s.parent(), s.instance(),
            report.rule, report.start, report.time).isEmpty()) throw conflict();
    }

    ObjectNode linkedDirection(ObservationScope s, String observation) {
        if (StringUtils.isBlank(observation)) return null;
        List<String> rows = db.queryForList("SELECT data_json" + TABLE + SCOPE + " AND kind='doa' AND observation_id=? LIMIT 1",
            String.class, s.tenant(), s.parent(), s.instance(), observation);
        return rows.isEmpty() ? null : read(rows.get(0));
    }

    boolean cooling(ObservationScope s, String rule, String category, long since) {
        return !db.queryForList("SELECT id" + TABLE + SCOPE + " AND alarm_rule=? AND sound_type=? AND received_ms>? LIMIT 1",
            Long.class, s.tenant(), s.parent(), s.instance(), rule, category, since).isEmpty();
    }

    void insert(ObservationScope s, CameraReport r, String hash, ObjectNode data, long now, String alarmRule) {
        db.update("INSERT INTO iot_camera_observation(tenant_id,camera_id,target_id,kind,rule_id,record_id,observation_id,"
            + "sampled_ms,started_ms,received_ms,sound_type,alarm_rule,fingerprint,data_json) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            s.tenant(), s.parent(), s.instance(), r.kind, r.rule, r.record, r.observation, r.time, r.start, now,
            data.path("sound_type").textValue(), alarmRule, hash, data.toString());
    }

    ObjectNode latest(ObservationScope s, String kind, String rule) {
        List<String> result = db.queryForList("SELECT data_json" + TABLE + SCOPE + " AND kind=? AND rule_id=?" + ORDER + " LIMIT 1",
            String.class, s.tenant(), s.parent(), s.instance(), kind, rule);
        return result.isEmpty() ? null : read(result.get(0));
    }

    List<ObjectNode> history(ObservationScope s, String kind, String category, String rule, long from, long to, int limit, int offset) {
        List<Object> args = new ArrayList<>(Arrays.asList(s.tenant(), s.parent(), s.instance(), kind, from, to));
        String columns = SOUND.equals(kind) ? "tenant_id,camera_id,target_id,observation_id,sampled_ms,id,data_json" : "data_json";
        String sql = "SELECT " + columns + TABLE + SCOPE + " AND kind=? AND sampled_ms>=? AND sampled_ms<?";
        if (StringUtils.isNotBlank(category)) {
            sql += " AND sound_type=?";
            args.add(category);
        }
        if (StringUtils.isNotBlank(rule)) {
            sql += " AND rule_id=?";
            args.add(rule);
        }
        args.add(limit);
        args.add(offset);
        String page = sql + ORDER + " LIMIT ? OFFSET ?";
        if (!SOUND.equals(kind)) return db.query(page, (rs, row) -> read(rs.getString(1)), args.toArray());
        // Page before joining. A stable observation ID may match several labels but only one direction.
        return db.query("SELECT p.data_json,d.data_json FROM (" + page + ") p LEFT JOIN iot_camera_observation d"
                + " ON d.tenant_id=p.tenant_id AND d.camera_id=p.camera_id AND d.target_id=p.target_id"
                + " AND d.kind='doa' AND d.observation_id=p.observation_id ORDER BY p.sampled_ms DESC,p.id DESC",
            (rs, row) -> {
                ObjectNode data = read(rs.getString(1));
                if (rs.getString(2) != null) data.set("direction", read(rs.getString(2)));
                return data;
            }, args.toArray());
    }
}
