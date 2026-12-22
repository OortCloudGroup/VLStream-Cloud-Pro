-- Classify facility templates into DIRECT / GATEWAY / SUB_DEVICE by real networking capability (V2_0_0_015)
-- Scope strictly restricted to system seed templates (tenant_id='000000', is_template=1, source_template_id IS NULL, id LIKE 'env-%').

-- 1. Gateway host / collector / relay gateway templates -> GATEWAY
UPDATE iot_product
SET node_type = 'GATEWAY'
WHERE tenant_id = '000000'
  AND is_template = 1
  AND source_template_id IS NULL
  AND del_flag = '0'
  AND id LIKE 'env-%'
  AND (
      category IN ('监控主机', '中继网关')
      OR id IN ('env-a559', 'env-a563')
  );

-- 2. Serial / RS485 / RS232 / Modbus RTU devices & pure downstream sensor/module generic profiles -> SUB_DEVICE
UPDATE iot_product
SET node_type = 'SUB_DEVICE'
WHERE tenant_id = '000000'
  AND is_template = 1
  AND source_template_id IS NULL
  AND del_flag = '0'
  AND id LIKE 'env-%'
  AND node_type <> 'GATEWAY'
  AND (
      (serial_params IS NOT NULL AND TRIM(serial_params) <> '')
      OR protocol_type = 'SERIAL'
      OR id IN (
          'env-gen02', 'env-gen03', 'env-gen04', 'env-gen06', 'env-gen07', 'env-gen09',
          'env-gen10', 'env-gen11', 'env-gen12', 'env-gen14', 'env-gen15', 'env-gen16',
          'env-gen17', 'env-gen18', 'env-gen19', 'env-gen20', 'env-gen21', 'env-gen22',
          'env-gen26'
      )
  );

-- 3. Composite index to speed up scoped main/sub template library queries
CREATE INDEX idx_iot_library_node ON iot_product (is_template, del_flag, node_type, tenant_id, category, protocol_type);
