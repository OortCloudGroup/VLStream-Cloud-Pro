UPDATE sys_menu
SET parent_id = 920004,
    order_num = 30,
    update_time = NOW()
WHERE (menu_id = 930106 OR path = '/other-devices')
  AND EXISTS (SELECT 1 FROM (SELECT menu_id FROM sys_menu WHERE menu_id = 920004) p);
