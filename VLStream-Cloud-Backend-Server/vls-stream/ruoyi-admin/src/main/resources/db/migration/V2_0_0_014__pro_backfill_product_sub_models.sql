-- Backfill historical distinct parent-product -> sub-product blueprint links from iot_device (V2_0_0_014)

INSERT INTO iot_product_sub_model (
    id,
    tenant_id,
    parent_product_id,
    sub_product_id,
    display_alias,
    sort_order,
    create_by,
    create_time,
    update_time
)
SELECT
    CONCAT('bf-', SUBSTRING(MD5(CONCAT(pairs.tenant_id, ':', pairs.parent_product_id, ':', pairs.sub_product_id)), 1, 32)) AS id,
    pairs.tenant_id,
    pairs.parent_product_id,
    pairs.sub_product_id,
    NULL AS display_alias,
    0 AS sort_order,
    'migration' AS create_by,
    NOW() AS create_time,
    NOW() AS update_time
FROM (
    SELECT DISTINCT
        p.tenant_id AS tenant_id,
        p.product_id AS parent_product_id,
        c.product_id AS sub_product_id,
        pp.node_type AS parent_node_type,
        cp.node_type AS sub_node_type
    FROM iot_device c
    INNER JOIN iot_device p
        ON c.parent_gateway_device_id = p.device_id
        AND c.tenant_id = p.tenant_id
    INNER JOIN iot_product pp
        ON pp.id = p.product_id
        AND pp.tenant_id = p.tenant_id
        AND pp.del_flag = '0'
        AND pp.is_template = 0
    INNER JOIN iot_product cp
        ON cp.id = c.product_id
        AND cp.tenant_id = c.tenant_id
        AND cp.del_flag = '0'
        AND cp.is_template = 0
    WHERE c.del_flag = '0'
        AND p.del_flag = '0'
        AND c.parent_gateway_device_id IS NOT NULL
        AND TRIM(c.parent_gateway_device_id) <> ''
        AND p.product_id <> c.product_id
) pairs
WHERE NOT EXISTS (
    SELECT 1
    FROM iot_product_sub_model ex
    WHERE ex.tenant_id = pairs.tenant_id
        AND ex.parent_product_id = pairs.parent_product_id
        AND ex.sub_product_id = pairs.sub_product_id
)
AND NOT EXISTS (
    SELECT 1
    FROM iot_product_sub_model rev
    WHERE rev.tenant_id = pairs.tenant_id
        AND rev.parent_product_id = pairs.sub_product_id
        AND rev.sub_product_id = pairs.parent_product_id
)
AND NOT (
    EXISTS (
        SELECT 1
        FROM iot_device c2
        INNER JOIN iot_device p2
            ON c2.parent_gateway_device_id = p2.device_id
            AND c2.tenant_id = p2.tenant_id
        WHERE c2.del_flag = '0'
            AND p2.del_flag = '0'
            AND p2.tenant_id = pairs.tenant_id
            AND p2.product_id = pairs.sub_product_id
            AND c2.product_id = pairs.parent_product_id
    )
    AND NOT (
        (pairs.sub_node_type = 'SUB_DEVICE' AND pairs.parent_node_type <> 'SUB_DEVICE')
        OR (
            ((pairs.sub_node_type = 'SUB_DEVICE') = (pairs.parent_node_type = 'SUB_DEVICE'))
            AND pairs.parent_product_id < pairs.sub_product_id
        )
    )
);
