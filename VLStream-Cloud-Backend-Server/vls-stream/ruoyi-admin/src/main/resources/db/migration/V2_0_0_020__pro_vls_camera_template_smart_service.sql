-- Restore the service mall identifiers that V2_0_0_004 had appended to the VLStream AI camera
-- template and that V2_0_0_019 dropped when it replaced the template TSL with the full
-- VLS-Protocol v1.14 definition. DefaultSmartServiceProvisioner invokes deploy_smart_service
-- for EDGE_OM provisioning and desires smart_service_sku / smart_service_roi for EDGE_EVENT;
-- without them the template answers PENDING_TSL_CAPABILITY.
-- tsl_json is LONGTEXT, so plain string statements run on MySQL 8 and in the H2 (MODE=MySQL)
-- migration tests. Each statement is guarded by its own identifier and is safe to run again.
-- The search strings match the top-level arrays only: inside viewConfig the same keys hold
-- lists of identifiers, which never start with an object.

UPDATE iot_thing_model
SET tsl_json = REPLACE(tsl_json, '"services":[', '"services":[{"identifier":"deploy_smart_service","name":"deploy_smart_service","callType":"async"},'),
    update_time = NOW()
WHERE id = 'tm-tpl-vls-ai-ipc-v1'
  AND tenant_id = '000000'
  AND product_id = 'prod-tpl-vls-ai-ipc'
  AND tsl_json LIKE '%"services":[%'
  AND tsl_json NOT LIKE '%deploy_smart_service%';

UPDATE iot_thing_model
SET tsl_json = REPLACE(tsl_json, '"properties":[{', '"properties":[{"identifier":"smart_service_sku","name":"smart_service_sku","dataType":"STRING","accessMode":"rw"},{'),
    update_time = NOW()
WHERE id = 'tm-tpl-vls-ai-ipc-v1'
  AND tenant_id = '000000'
  AND product_id = 'prod-tpl-vls-ai-ipc'
  AND tsl_json LIKE '%"properties":[{%'
  AND tsl_json NOT LIKE '%smart_service_sku%';

UPDATE iot_thing_model
SET tsl_json = REPLACE(tsl_json, '"properties":[{', '"properties":[{"identifier":"smart_service_roi","name":"smart_service_roi","dataType":"JSON","accessMode":"rw"},{'),
    update_time = NOW()
WHERE id = 'tm-tpl-vls-ai-ipc-v1'
  AND tenant_id = '000000'
  AND product_id = 'prod-tpl-vls-ai-ipc'
  AND tsl_json LIKE '%"properties":[{%'
  AND tsl_json NOT LIKE '%smart_service_roi%';
