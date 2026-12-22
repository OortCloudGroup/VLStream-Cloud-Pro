package com.ruoyi.vlstream.pro.iot.gateway;

import cn.hutool.json.JSONObject;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.vlstream.pro.iot.IotTestSchema;
import com.ruoyi.vlstream.pro.iot.entity.IotGatewayEndpoint;
import com.ruoyi.vlstream.pro.iot.service.IotTslValidator;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.ByteBuffer;
import java.sql.Connection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Execute the actual catalogue migration, then feed its data through the production decoders. */
@Tag("dev")
class IotFacilityCatalogueTest {
    private final IotTslValidator validator = new IotTslValidator();
    private final ObjectMapper json = new ObjectMapper();
    private final IotSnmpProtocolAdapter snmp = new IotSnmpProtocolAdapter(null, null, null);
    private final IotModbusProtocolAdapter modbus = new IotModbusProtocolAdapter(null, null);

    @Test
    void everyPublishedModelAndEveryPointIsUsableAndReadOnly() throws Exception {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        try (Connection lifetime = ds.getConnection()) {
            IotTestSchema.initialize(ds);
            IotTestSchema.execute(ds, "V2_0_0_012__pro_facility_templates.sql");
            JdbcTemplate db = new JdbcTemplate(ds);
            assertEquals(537, count(db, "iot_product"));
            assertEquals(537, count(db, "iot_thing_model"));
            assertEquals(38, count(db, "iot_gateway_endpoint"));
            assertEquals(0, count(db, "iot_protocol_codec"));
            assertEquals(537, count(db, "iot_product p JOIN iot_thing_model m ON m.product_id=p.id " +
                "AND p.tenant_id=m.tenant_id WHERE p.tenant_id='000000' AND is_template=1 AND p.del_flag='0' " +
                "AND p.source_template_id IS NULL AND p.status='PUBLISHED' AND m.state='PUBLISHED' " +
                "AND m.published_at IS NOT NULL AND m.version=1 AND published_version=1 AND p.category IS NOT NULL"));
            assertEquals(38, count(db, "iot_gateway_endpoint WHERE tenant_id='000000' AND status='STOPPED' " +
                "AND transport_mode='CLIENT_POLL' AND device_id IS NULL AND host IS NULL AND received_count=0 " +
                "AND snmp_community IS NULL AND codec_id IS NULL AND active_port IS NULL " +
                "AND last_message_at IS NULL AND last_error IS NULL AND del_flag='0'"));
            int mapped = 0;
            int points = 0;
            for (Map<String, Object> row : db.queryForList("SELECT p.id, p.description, m.tsl_json, e.protocol_type, " +
                    "e.register_mapping_json, e.port, e.snmp_version FROM iot_product p " +
                    "JOIN iot_thing_model m ON m.product_id=p.id LEFT JOIN iot_gateway_endpoint e ON e.product_id=p.id")) {
                String id = (String) row.get("id");
                String description = (String) row.get("description");
                String tsl = (String) row.get("tsl_json");
                JsonNode schema = json.readTree(tsl);
                assertTrue(schema.path("properties").size() >= 2, id);
                assertFalse(schema.path("events").isEmpty(), id);
                assertFalse(schema.path("services").isEmpty(), id);
                validator.normalizeAndValidateTsl(tsl);
                Map<String, JSONObject> props = validator.indexProperties(tsl);
                for (JSONObject property : props.values()) {
                    assertEquals("r", property.getStr("accessMode"), id);
                    assertFalse(property.getStr("name").isEmpty(), id);
                }
                if (row.get("protocol_type") == null) {
                    assertTrue(description.contains("待配点表"), id);
                    continue;
                }
                mapped++;
                assertTrue(description.contains("https://") && description.contains("固件"), id);
                IotGatewayEndpoint endpoint = new IotGatewayEndpoint();
                endpoint.setProtocolType((String) row.get("protocol_type"));
                endpoint.setRegisterMappingJson((String) row.get("register_mapping_json"));
                boolean isSnmp = "SNMP".equals(endpoint.getProtocolType());
                assertEquals(isSnmp ? 161 : 502, row.get("port"), id);
                assertEquals(isSnmp ? "v2c" : null, row.get("snmp_version"), id);
                Map<String, Object> decoded = isSnmp ? simulateSnmp(endpoint) : decodeRegisters(endpoint);
                assertEquals(props.keySet(), decoded.keySet(), id);
                validator.validateReportedProperties(tsl, decoded);
                points += decoded.size();
            }
            assertEquals(38, mapped);
            assertEquals(182, points);
        }
    }

    @Test
    void nodeTypeClassificationMigrationSplitsMainGatewayAndSubDeviceCleanly() throws Exception {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        try (Connection lifetime = ds.getConnection()) {
            IotTestSchema.initialize(ds);
            IotTestSchema.execute(ds, "V2_0_0_012__pro_facility_templates.sql");
            IotTestSchema.execute(ds, "V2_0_0_015__pro_template_node_type_and_sub_library.sql");
            JdbcTemplate db = new JdbcTemplate(ds);

            assertEquals(537, count(db, "iot_product"));
            assertEquals(86, count(db, "iot_product WHERE node_type='DIRECT'"));
            assertEquals(11, count(db, "iot_product WHERE node_type='GATEWAY'"));
            assertEquals(440, count(db, "iot_product WHERE node_type='SUB_DEVICE'"));

            // No serial or RS485/Modbus RTU template may remain in top-level MAIN (DIRECT/GATEWAY) scope.
            assertEquals(0, count(db, "iot_product WHERE node_type<>'SUB_DEVICE' AND ((serial_params IS NOT NULL AND TRIM(serial_params)<>'') OR protocol_type='SERIAL')"));
            // All 28 SNMP mapped endpoints remain in MAIN (DIRECT/GATEWAY); all 10 Modbus RTU mapped endpoints are SUB_DEVICE.
            assertEquals(28, count(db, "iot_product p JOIN iot_gateway_endpoint e ON e.product_id=p.id WHERE p.node_type<>'SUB_DEVICE' AND e.protocol_type='SNMP'"));
            assertEquals(10, count(db, "iot_product p JOIN iot_gateway_endpoint e ON e.product_id=p.id WHERE p.node_type='SUB_DEVICE' AND e.protocol_type='MODBUS_RTU'"));
            // Spot-check key templates in each bucket.
            assertEquals("GATEWAY", db.queryForObject("SELECT node_type FROM iot_product WHERE id='env-a533'", String.class));
            assertEquals("GATEWAY", db.queryForObject("SELECT node_type FROM iot_product WHERE id='env-a559'", String.class));
            assertEquals("DIRECT", db.queryForObject("SELECT node_type FROM iot_product WHERE id='env-a76'", String.class));
            assertEquals("DIRECT", db.queryForObject("SELECT node_type FROM iot_product WHERE id='env-a19'", String.class));
            assertEquals("SUB_DEVICE", db.queryForObject("SELECT node_type FROM iot_product WHERE id='env-a223'", String.class));
            assertEquals("SUB_DEVICE", db.queryForObject("SELECT node_type FROM iot_product WHERE id='env-a377'", String.class));
            assertEquals("SUB_DEVICE", db.queryForObject("SELECT node_type FROM iot_product WHERE id='env-gen10'", String.class));
        }
    }

    private int count(JdbcTemplate db, String table) {
        return db.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private Map<String, Object> simulateSnmp(IotGatewayEndpoint endpoint) throws Exception {
        Map<String, Integer> payload = new LinkedHashMap<>();
        for (IotSnmpProtocolAdapter.OidMapping point : IotSnmpProtocolAdapter.mappings(endpoint)) {
            assertTrue(point.oid.endsWith(".0"));
            assertNull(payload.put(point.oid, 1));
        }
        Map<String, Object> values = snmp.simulate(endpoint, json.writeValueAsString(payload));
        if (payload.containsKey("1.3.6.1.2.1.33.1.2.5.0")) {
            assertEquals(0.1, ((Number) values.get("batteryVoltage")).doubleValue(), 0.00001);
        }
        return values;
    }

    private Map<String, Object> decodeRegisters(IotGatewayEndpoint endpoint) {
        assertEquals("MODBUS_RTU", endpoint.getProtocolType());
        Map<String, Object> result = new LinkedHashMap<>();
        for (IotModbusProtocolAdapter.RegisterMapping point : IotModbusProtocolAdapter.mappings(endpoint)) {
            assertEquals(0, point.writeFunctionCode);
            int size = point.bits() ? 1 : point.width() * 2;
            ByteBuffer pdu = ByteBuffer.allocate(2 + size).put((byte) point.functionCode).put((byte) size);
            if (point.bits()) {
                pdu.put((byte) 1);
            } else if ("FLOAT32".equals(point.dataType)) {
                pdu.putInt("CDAB".equals(point.byteOrder) ? 0x00003f80 : 0x3f800000);
            } else {
                pdu.putShort((short) (point.bit < 0 ? 1 : 1 << point.bit));
            }
            result.putAll(modbus.parseModbusResponseBytes(Collections.singletonList(point), point.address, pdu.array()));
            if (point.bits() || point.bit >= 0) assertEquals(true, result.get(point.identifier));
            if ("FLOAT32".equals(point.dataType)) assertEquals(1.0, result.get(point.identifier));
        }
        return result;
    }
}
