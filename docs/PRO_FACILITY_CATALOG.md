# 动环设备接入与清单审计

## 现场怎么用

1. 到设备模型的物模型库，按品牌、型号、品类或协议查找。选「仅看带点表」可缩小到有 OID 或寄存器的模板。先核对下表的网卡、固件与探头条件。待配点表只提供建议的属性、事件和服务，需向厂家取得点表或帧规约。
2. 基于模板创建租户模型，检查属性和量程，发布后登记测试设备。克隆的端点为 STOPPED，未绑定设备、主机或密钥。编辑网关，绑定设备，填入地址与端口。SNMP 需只读团体名和匹配版本。RTU 需配置串口服务器的透明传输端口与现场站号，默认端口 502 是可编辑的网关初值。透传链路传送带 CRC 的完整 RTU 帧。
3. 先用隔离的测试设备做模拟上报。SNMP_JSON 的键为数字 OID，值为原始读数。模拟不会请求南向设备，但会更新在线状态、影子和遥测，并可能触发告警或外部通知。联调前停用无关规则。手动轮询确认读数与面板一致后，再启动周期采集。若某个 OID 未提供，先删除或修正该点位。
4. 配置变更前先停网关。保存成库模板时不继承写授权。运行中写入要求管理员在网关中逐点开启，且已发布模型为可写属性。回执不确定时先回读，不要直接重试。服务重启后需手工恢复轮询。

## 覆盖口径

按输入文件的工作表顺序，A 表指「支持的设备清单」，B 表指「支持的设备清单1」。A76 表示 A 表的 Excel 第 76 行。键 ENV-A76 对应产品 ID `env-a76`。第三表「支持的设备清单2」只有表头。第一张表优先，旧表只补新条目。原文件不变。

|处理结果|行数|依据|
|---|---:|---|
|原始数据区|888|A 表 566 行，B 表 322 行，已扣除表头|
|剔除|48|含空白或仅有分类 5 行，删除或停用 19 行，杂牌、山寨、未知或测试 17 行，个人修改 6 行，已删除记录在旧表的副本 1 行|
|合并|333|跨表重复 300 行，同型号协议、别名或个人版本重复 33 行|
|保留|507|含 4 条仅 B 表有的有效记录。相同型号但通信方式、相制、通道数或固件明显不同的配置可分列|
|新增通用模板|30|4 个标准 MIB 模板和 26 个通用品类模板|
|本次新增总数|537|38 个带映射，499 个待配点表。另有 4 个旧样板，不计入本次新增|

**不能把 537 解读为已适配的硬件型号数。** 原表混有型号、系列、通信卡、协议变体、虚拟变量和逻辑监控项。507 条中 16 条有厂商点表，18 条有条件适用的标准 MIB，473 条只提供 TSL。新增通用模板单独计数。38 个采集模板合计 182 个只读点，覆盖 SNMP 28 个模板、119 点和 Modbus RTU 10 个模板、63 点。采集实现限于表列的只读子集，未认证整台设备，也没有真实设备验收。

### 验证记录

|检查|实际结果|范围|
|---|---|---|
|后端|132 项通过，0 失败，0 跳过|Corretto 1.8.0_442，Maven 3.6.3，编译到 ruoyi-admin。框架 1 项，工作流 4 项，ruoyi-vlstream 127 项|
|协议与模板|537 份 TSL、182 个点位逐一通过校验|解析实际迁移，调用 IotTslValidator 和协议解码器。跨租户克隆、另存和再克隆使用 A76、A223。另有编解码器重绑、越权、敏感字段、写授权清除和回滚用例|
|本地模拟|通过|SNMP v1/v2c 回环 UDP、OID 转换、凭据脱敏和地址校验。Modbus TCP 模拟、FC01/02/03/04、位与字节序、FC05/06/15/16 回执。另行检查 RTU 透传 FC04、FC06 和错误 CRC 拦截|
|数据库|两轮独立建库，均通过|MySQL 8.4.8 关闭网络监听，通过共享内存直跑 001、006、011、012 原始脚本。537 对产品与模型，4,077 个只读属性。含原样板共 541 个模板，仅看带点表返回 38 个|
|迁移顺序|首次 2 份，校验通过，第二次 0 份|Flyway 8.5.13 + H2 2.2.224 MySQL 模式，使用 001、006 中的相关表结构，从 2.0.0.10 基线执行 011、012。未重放历史全库|
|前端|生产构建成功，858 项 Node 测试通过|含模板分页与过滤、协议标签、映射校验、凭据和写入保护。构建仍有 Sass、字体、VForm 和包体积警告|
|交互|1366×768、1600×900 通过检查|Playwright 本地预览，以实际种子数据模拟接口。检查筛选、长说明、登记绑定、凭据重填及写入确认。未连接现场设备或生产库，未下发现场控制指令|

后端在 Maven 根目录执行以下命令。首次扩大回归时 Surefire 子进程提前退出。测试库改用 H2 流式执行 SQL 后，重跑整组通过，包含先前中断的 ProPhase4OpenApiTest 全部 10 项。

```sh
mvn -ntp -Pdev -pl ruoyi-admin -am "-Dtest=Iot*Test,Pro*Test,VlsMqttV3AndCompatTest,GatewayRequestLogTest" -Dsurefire.failIfNoSpecifiedTests=false test
```

前端在 VLStream-Web/VLStream-ui 执行以下命令。全量测试中既有的 session-expiry 测试依赖根目录下的 codex/menu-flyway-20261102，验证期间临时提供该目录，已清理。

```sh
npm run build
node --test --test-concurrency=4 test/*.test.mjs
```

### 清洗和取证

- 仅向下补齐分组栏的主类、次类和品牌，切换分组时重置。按型号、通信方式与协议复核同名、大小写、旧版注释和参数冲突。去除作者标注、驱动、组态文件、原 IP 和其他安装环境信息。保留了无具体料号但品牌或品类明确的通用条目。未知品牌的 ACA600、DB506 也按保守口径列为剔除。
- 串口速率、数据位和停止位来自清单。原表数字校验码未给出编码规范，按原码提示现场复核。9601/9N2 标为异常。型号与协议列相冲突的，通过说明提示核对。PING、数据库监控和虚拟变量使用上游采集或计算结果，产品层 HTTP JSON 表示集成建议，不代表平台新增了 ICMP 或数据库采集器。
- 对 502 条物理或网络协议候选按品牌、型号、品类和协议组织 257 组公开检索词，分批查询，又针对匹配的产品及管理卡核对厂商原件和标准。检索聚合的结果可能只包含其中部分型号。仅采纳能定位到具体对象、地址、数据格式及适用条件的证据。其他条目的「待配点表」表示本次未取得足够证据，不据此断言厂家没有相关文档。
- 典型排除情况包括只有通信方式的产品页、二手代码、传感器索引未定、同系列协议卡不明和资料限制披露。例如 [华为 UPS2000-G](https://info.support.huawei.com/Energy/info/zh_CN/dataCenter/docView/EDOC1000019918) 未以 UPS5000-E 的点表代替。NetBotz 的传感器索引需现场确定，Trap 也不能当成 GET。TTSIM-1 的集成材料有限制披露声明，未引入点表。TCP/串口私有帧未取得可复核的完整规约，未预置解析脚本。
- 物模型是读数和告警的约定。通用属性与量程是建模参考，未宣称为厂商额定值。事件 `alarmChanged` 与异步服务 `requestSnapshot` 为接口定义，需业务规则或设备适配配合，不会自动产生厂家下行命令。

## 有采集映射的模板

SNMP 标量带实例后缀 .0。Modbus 映射使用十进制 PDU 地址。下表的证据链接与适用范围同步写入模板说明。

|键|模型|点数|类型|适用范围|来源|
|---|---|---:|---|---|---|
|UPS|标准 UPS 电池监测|5|标准点表|需实现 UPS-MIB 的电池状态、剩余时间、电量、电压和温度对象。|[RFC 1628 §4 UPS-MIB 电池组](https://www.rfc-editor.org/rfc/rfc1628.html)|
|A76|UPS 华为 UPS5000 SNMP|5|标准点表|限 UPS5000-E 启用 UPS-RFC1628-MIB 的监控模块，不含扩展告警。|[RFC 1628 §4 UPS-MIB 电池组](https://www.rfc-editor.org/rfc/rfc1628.html)、[华为 UPS5000-E 监控模块 A.3.4.4](https://info.support.huawei.com/Energy/info/en_US/dataCenter/docView/EDOC1100233310)|
|A125|UPS 山特 SNMP|5|标准点表|限配备 NMC G2 并启用 IETF UPS MIB，维能达卡不适用。|[RFC 1628 §4 UPS-MIB 电池组](https://www.rfc-editor.org/rfc/rfc1628.html)、[山特 NMC G2 通信卡规格](https://www.santak.com/product/nmc-g2-card.html)|
|A156|UPS 伊顿 9395 三相 SNMP|5|标准点表|限 9395 配 INDGW-X2 并启用标准 IETF UPS MIB。|[RFC 1628 §4 UPS-MIB 电池组](https://www.rfc-editor.org/rfc/rfc1628.html)、[Eaton INDGW-X2 兼容性及 MIB 表](https://www.eaton.com/content/dam/eaton/products/backup-power-ups-surge-it-power-distribution/power-management-software-connectivity/pq-emea-upsconnectivity-brochure-en-gb.pdf#page=4)|
|A21|UPS 艾默生 APM100 snmp|5|标准点表|限适配 IntelliSlot Unity 8.4.5.0 的 APM、NX、NXL、NXR，须启用 RFC-1628 MIB，核对实际子型号。|[RFC 1628 §4 UPS-MIB 电池组](https://www.rfc-editor.org/rfc/rfc1628.html)、[Vertiv Unity 8.4.5.0 支持列表](https://www.vertiv.com/493d6f/globalassets/documents/firmware/intellislot/70920-vertiv-liebert-intellislot-unity-card-v8.4.5.0_revo_09-25.pdf)、[Unity SL-52645 RFC-1628 开关](https://www.vertiv.com/globalassets/shared/Liebert-IntelliSlot-Unity-Card-UM-EN-NA-SL-52645.pdf#page=60)|
|A30|UPS 艾默生 NX SNMP|5|标准点表|限适配 IntelliSlot Unity 8.4.5.0 的 APM、NX、NXL、NXR，须启用 RFC-1628 MIB，核对实际子型号。|[RFC 1628 §4 UPS-MIB 电池组](https://www.rfc-editor.org/rfc/rfc1628.html)、[Vertiv Unity 8.4.5.0 支持列表](https://www.vertiv.com/493d6f/globalassets/documents/firmware/intellislot/70920-vertiv-liebert-intellislot-unity-card-v8.4.5.0_revo_09-25.pdf)、[Unity SL-52645 RFC-1628 开关](https://www.vertiv.com/globalassets/shared/Liebert-IntelliSlot-Unity-Card-UM-EN-NA-SL-52645.pdf#page=60)|
|A35|UPS 艾默生 NXL SNMP|5|标准点表|限适配 IntelliSlot Unity 8.4.5.0 的 APM、NX、NXL、NXR，须启用 RFC-1628 MIB，核对实际子型号。|[RFC 1628 §4 UPS-MIB 电池组](https://www.rfc-editor.org/rfc/rfc1628.html)、[Vertiv Unity 8.4.5.0 支持列表](https://www.vertiv.com/493d6f/globalassets/documents/firmware/intellislot/70920-vertiv-liebert-intellislot-unity-card-v8.4.5.0_revo_09-25.pdf)、[Unity SL-52645 RFC-1628 开关](https://www.vertiv.com/globalassets/shared/Liebert-IntelliSlot-Unity-Card-UM-EN-NA-SL-52645.pdf#page=60)|
|A40|UPS 艾默生 NXR SNMP|5|标准点表|限适配 IntelliSlot Unity 8.4.5.0 的 APM、NX、NXL、NXR，须启用 RFC-1628 MIB，核对实际子型号。|[RFC 1628 §4 UPS-MIB 电池组](https://www.rfc-editor.org/rfc/rfc1628.html)、[Vertiv Unity 8.4.5.0 支持列表](https://www.vertiv.com/493d6f/globalassets/documents/firmware/intellislot/70920-vertiv-liebert-intellislot-unity-card-v8.4.5.0_revo_09-25.pdf)、[Unity SL-52645 RFC-1628 开关](https://www.vertiv.com/globalassets/shared/Liebert-IntelliSlot-Unity-Card-UM-EN-NA-SL-52645.pdf#page=60)|
|SYS|通用 SNMP 管理代理|3|标准点表|仅采集代理说明、运行时间和名称。|[RFC 3418 SNMPv2-MIB system](https://www.rfc-editor.org/rfc/rfc3418.html)|
|HOST|主机资源监测|4|标准点表|需启用主机资源 MIB 并授权系统与内存标量。分区索引因主机而异，未绑定磁盘表。|[RFC 2790 HOST-RESOURCES-MIB](https://www.rfc-editor.org/rfc/rfc2790.html)|
|A512|IT 服务器AIX snmp|4|标准点表|需启用主机资源 MIB 并授权系统与内存标量。分区索引因主机而异，未绑定磁盘表。|[RFC 2790 HOST-RESOURCES-MIB](https://www.rfc-editor.org/rfc/rfc2790.html)|
|A513|IT 服务器Linux|4|标准点表|需启用主机资源 MIB 并授权系统与内存标量。分区索引因主机而异，未绑定磁盘表。|[RFC 2790 HOST-RESOURCES-MIB](https://www.rfc-editor.org/rfc/rfc2790.html)|
|A516|IT 虚拟机服务器SNMP|4|标准点表|需启用主机资源 MIB 并授权系统与内存标量。分区索引因主机而异，未绑定磁盘表。|[RFC 2790 HOST-RESOURCES-MIB](https://www.rfc-editor.org/rfc/rfc2790.html)|
|A517|IT 服务器Windows SNMP(3分区)|4|标准点表|需启用主机资源 MIB 并授权系统与内存标量。分区索引因主机而异，未绑定磁盘表。|[RFC 2790 HOST-RESOURCES-MIB](https://www.rfc-editor.org/rfc/rfc2790.html)|
|A518|IT 服务器Windows SNMP(4分区)|4|标准点表|需启用主机资源 MIB 并授权系统与内存标量。分区索引因主机而异，未绑定磁盘表。|[RFC 2790 HOST-RESOURCES-MIB](https://www.rfc-editor.org/rfc/rfc2790.html)|
|A519|IT 服务器Windows SNMP(5分区)|4|标准点表|需启用主机资源 MIB 并授权系统与内存标量。分区索引因主机而异，未绑定磁盘表。|[RFC 2790 HOST-RESOURCES-MIB](https://www.rfc-editor.org/rfc/rfc2790.html)|
|SW|标准交换机接口统计|4|标准点表|需实现 system 组和 ifNumber。采集接口总数，端口索引须从实机获取。|[RFC 3418 SNMPv2-MIB system](https://www.rfc-editor.org/rfc/rfc3418.html)、[RFC 2863 IF-MIB](https://www.rfc-editor.org/rfc/rfc2863.html)|
|A520|IT 交换机|4|标准点表|需实现 system 组和 ifNumber。采集接口总数，端口索引须从实机获取。|[RFC 3418 SNMPv2-MIB system](https://www.rfc-editor.org/rfc/rfc3418.html)、[RFC 2863 IF-MIB](https://www.rfc-editor.org/rfc/rfc2863.html)|
|A521|IT 交换机 92口|4|标准点表|需实现 system 组和 ifNumber。采集接口总数，端口索引须从实机获取。|[RFC 3418 SNMPv2-MIB system](https://www.rfc-editor.org/rfc/rfc3418.html)、[RFC 2863 IF-MIB](https://www.rfc-editor.org/rfc/rfc2863.html)|
|A522|IT 交换机 222口|4|标准点表|需实现 system 组和 ifNumber。采集接口总数，端口索引须从实机获取。|[RFC 3418 SNMPv2-MIB system](https://www.rfc-editor.org/rfc/rfc3418.html)、[RFC 2863 IF-MIB](https://www.rfc-editor.org/rfc/rfc2863.html)|
|A524|IT 光纤交换机|4|标准点表|需实现 system 组和 ifNumber。采集接口总数，端口索引须从实机获取。|[RFC 3418 SNMPv2-MIB system](https://www.rfc-editor.org/rfc/rfc3418.html)、[RFC 2863 IF-MIB](https://www.rfc-editor.org/rfc/rfc2863.html)|
|A523|IT H3C 核心交换机|4|标准点表|适用于提供 IF-MIB 和 system 组的 H3C 交换机，核对 S12500R 52xx 或实际机型。|[RFC 3418 SNMPv2-MIB system](https://www.rfc-editor.org/rfc/rfc3418.html)、[RFC 2863 IF-MIB](https://www.rfc-editor.org/rfc/rfc2863.html)、[H3C S12500R IF-MIB 52xx](https://www.h3c.com/en/Support/Resource_Center/EN/Switches/Catalog/S12500R/S12500R/Technical_Documents/Reference_Guides/MIB_Companion/H3C_S12500R_Switch_Router_S-12226/03/202310/1945978_294551_0.htm)|
|A3|UPS APC Smart AP9619 单相 SNMP|4|厂商点表|限 Smart-UPS 网卡暴露 upsAdv 标量。三相仅取设备汇总值，电量为 0 时核对是否支持。|[Schneider FA156048 PowerNet 4.5.7](https://www.se.com/in/en/faqs/FA156048/)|
|A4|UPS APC Smart AP9631 三相 SNMP|4|厂商点表|限 Smart-UPS 网卡暴露 upsAdv 标量。三相仅取设备汇总值，电量为 0 时核对是否支持。|[Schneider FA156048 PowerNet 4.5.7](https://www.se.com/in/en/faqs/FA156048/)|
|A5|UPS APC smart 96XX SNMP|4|厂商点表|限 Smart-UPS 网卡暴露 upsAdv 标量。三相仅取设备汇总值，电量为 0 时核对是否支持。|[Schneider FA156048 PowerNet 4.5.7](https://www.se.com/in/en/faqs/FA156048/)|
|A7|UPS APC Smart AP9635 SNMP|4|厂商点表|限 Smart-UPS 网卡暴露 upsAdv 标量。三相仅取设备汇总值，电量为 0 时核对是否支持。|[Schneider FA156048 PowerNet 4.5.7](https://www.se.com/in/en/faqs/FA156048/)|
|A355|ATS APC smart 32 SNMP|4|厂商点表|限支持 automaticTransferSwitch.atsStatus 的 ATS。|[Schneider FA156048 PowerNet 4.5.7](https://www.se.com/in/en/faqs/FA156048/)|
|A452|空调 施耐德 内机InRow RC SNMP|4|厂商点表|限 InRow RC 的 airIRRCUnitStatus 组，G2、G3 另核。|[Schneider FA156048 PowerNet 4.5.7](https://www.se.com/in/en/faqs/FA156048/)|
|A2|UPS APC AP9622 RTU|8|厂商点表|仅 AP9622 的 Smart-UPS / Matrix-UPS 表，地址按十六进制转十进制。|[APC AP9622 BMI 寄存器附录 ASTE-6Z5QFM R0](https://iportal.se.com/Contents/docs/UPS-ASTE-6Z5QFM_R0_EN.PDF)|
|A13|UPS APC Symmetra rtu|5|厂商点表|限 AP9622 的 Symmetra 表。|[APC AP9622 BMI 寄存器附录 ASTE-6Z5QFM R0](https://iportal.se.com/Contents/docs/UPS-ASTE-6Z5QFM_R0_EN.PDF)|
|A18|UPS APC AP9635 三相 RTU|9|厂商点表|限 AP9635 配三相 Smart-UPS VT 或 MGE Galaxy 3500，不适用 Galaxy 7000。|[APC 990-5702A 页 2–3](https://download.se.com/files?p_Doc_Ref=Modbus_MGE_Galax_Smart_UPS)|
|A223|电量仪 施耐德 PM5000 RTU|8|厂商点表|仅 PM51xx / PM53xx 支持列，寄存器号减一，高字在前。|[Schneider FA234017 PM51xx/53xx v2011/v2021 R01](https://www.se.com/ca/en/faqs/FA234017/)、[PM5000 高字在前 FA275749](https://www.se.com/us/en/faqs/FA275749/)|
|A222|电量仪 施耐德 PM800 RTU|5|厂商点表|仅 50/60 Hz 系统，寄存器号减一。跳过依赖现场 CT/PT 缩放档位的值。|[Schneider FA212650 PM800 v12.7xx 页 9–11](https://www.se.com/us/en/faqs/FA212650/)|
|A221|电量仪 施耐德 PM1200 RTU|6|厂商点表|用单值区，每次两字，寄存器号减一，低字在前。禁将 3001 块拆读。|[Schneider PM1200 2010 单值表页 15](https://ckm-content.se.com/ckmContent/sfc/servlet.shepherd/document/download/0691H00000CqN5uQAF#page=15)|
|A231|电量仪 索科曼 DIRIS A20 rtu|7|厂商点表|C850 的 U16 短表，电流仅适用于小于 65.535 A 的读数，核对变比与量程。|[Socomec DIRIS A-20 V202.80 表 C850](https://emea.socomec.com/sites/default/files/2024-03/DIRIS-A-20---MULTI-FUNCTION-METERS_COMMUNICATION-TABLE_2018-01_CMT_EN_0.html)|
|A377|漏水 TTK FG SYS JBUS|5|厂商点表|限新 JBUS 地址表，系统和 3 个回路，bit 4 漏水、bit 7 断线。|[TTK FG-SYS V3.2 页 35–37](https://www.ttkasia.com/wp-content/uploads/2025/07/FG-SYS_Inst_guide_CN_v3.2_202009.pdf#page=37)|
|A378|漏水 TTK FG NET RTU|5|厂商点表|限新 JBUS 地址表，系统和 3 个回路，bit 4 漏水、bit 7 断线。|[TTK FG-NET V3.1.9 JBUS/MODBUS](https://www.ttk.fr/wp-content/uploads/2023/02/FG-NET_Operation-Installation-Manual_EN_v3.1.9_022023-1.pdf#page=97)|
|A393|空调 艾默生 Liebert CRV RTU|5|厂商点表|仅 Liebert CRV CR012 配 IntelliSlot，温度选择摄氏，须安装对应探头。输入表减 30001，状态表减 10001。|[Vertiv SL-28170 表 3.10/3.11](https://www.vertiv.com/49c77a/globalassets/shared/liebert-intellislot-modbus-rtu-reference-guide-SL-28170_0.pdf)|

### 关键换算

- UPS-MIB 的电压单位为 0.1 V。主机和 SNMP 代理的 TimeTicks 乘 0.01 得秒。APC InRow RC 温度、风机转速乘 0.1。APC、ATS 和标准 UPS 电池枚举沿用 MIB 数字，中文含义见属性规格。
- PM1200 使用 3901 起的单值区，每次两字、低字在前。[3001 整块读取要求](https://www.se.com/th/en/faqs/FA212915/) 不适用于这里的单值区。PM800 使用 50/60 Hz 的缩放。PM51xx、PM53xx 从表中寄存器号减一后使用高字在前的浮点数。
- FG-SYS 与 FG-NET 使用系统寄存器 4096 和分回路 4097 至 4099。CRV CR012 的离散状态用 FC02，温度用 FC04 并乘 0.1。未把未核实的继电器地址或控制值写进任何预置点表。

## 各品类与待配点表明细

|品类|来自清单|另增通用|带点表|待配点表|
|---|---:|---:|---:|---:|
|UPS|151|2|15|138|
|电量仪|76|1|4|73|
|配电开关、断路器|9|1|0|10|
|电池检测|15|1|0|16|
|列头柜、配电柜|28|1|0|29|
|直流电源|13|1|0|14|
|发电机|8|1|0|9|
|PDU|12|1|0|13|
|逆变器、光电|2|1|0|3|
|ATS|1|0|1|0|
|温湿度|15|1|0|16|
|采集模块|24|1|0|25|
|漏水|8|1|2|7|
|空调|90|1|2|89|
|空调自启动|3|1|0|4|
|气体检测|5|1|0|6|
|水泵|1|1|0|2|
|新风机|7|1|0|8|
|温控器|1|1|0|2|
|压差|1|1|0|2|
|流量积算仪|1|1|0|2|
|噪音|1|1|0|2|
|消防|6|1|0|7|
|网络PING|1|0|0|1|
|服务器|6|1|7|0|
|交换机|5|1|6|0|
|光放|6|1|0|7|
|中继网关|1|2|1|2|
|数据库|1|0|0|1|
|监控主机|5|1|0|6|
|液位|1|1|0|2|
|虚拟变量|2|0|0|2|
|能效|1|0|0|1|

下表只列出待配点表的 499 项。键前统一省略 ENV-。RS232 与 Modbus ASCII 需串口网关或定制解析。原表写明串口通信但缺少可信点表时，串口参数仅作接线参考。

### UPS

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A8|APC|UPS APC Slink SNMP|Snmp|
|A9|APC|UPS APC SUBS10000 66074卡 SNMP|Snmp|
|A10|APC|UPS APC smart RS232 单相|RS232 2400 8N1|
|A12|APC|UPS APC smart RS232 三相|RS232 2400 8N1|
|A14|APC|UPS APC 先控 CMS Modbus|RS232 2400 8N1|
|A15|APC|UPS APC 先控 DSM40 RS232|RS232 9600 8N1|
|A16|APC|UPS APC 先控 Silcon Modbus|RS232 9600 8N1|
|A17|APC|UPS APC 先控 三相 RS232|RS232 9600 8N1|
|A19|APC|UPS APC Galaxy7000 tcp|Modbus Tcp|
|A20|艾默生|UPS 艾默生 APL 电总|RS232 9600 8N1|
|A23|艾默生|UPS 艾默生 APM150 rs232(V1.0)|RS232 9600 8N1|
|A24|艾默生|UPS 艾默生 Hipulse Local|RS232 9600 8N1|
|A26|艾默生|UPS 艾默生 hipulse U RS232(V1.1)|RS232 9600 8N1|
|A27|艾默生|UPS 艾默生 Hipulse U SNMP|Snmp|
|A28|艾默生|UPS 艾默生 iTrustAdapt 5k 10k ver21 RS232|RS232 9600 8N1|
|A29|艾默生|UPS 艾默生 iTrust Adapt ver10 rs232|RS232 9600 8N1|
|A31|艾默生|UPS 艾默生 NX UPSite SNMP|Snmp|
|A32|艾默生|UPS 艾默生 NX V23|RS232 9600 8N1|
|A33|艾默生|UPS 艾默生 NX V26|RS232 9600 8N1|
|A34|艾默生|UPS 艾默生 NX V33|RS232 9600 8N1|
|A36|艾默生|UPS 艾默生 NXR RS232|RS232 9600 8N1|
|A37|艾默生|UPS 艾默生 NXr V1.0 电总|RS232 9600 8N1|
|A39|艾默生|UPS 艾默生 NXR rtu|Modbus Rtu 9600 8N1|
|A41|艾默生|UPS 艾默生 UH11 单相 RS232|RS232 9600 8N1|
|A42|艾默生|UPS 艾默生 UH11 单相 SNMP|Snmp|
|A43|艾默生|UPS 艾默生 UH31 RS232 V20|RS232 4800 8N1|
|A44|艾默生|UPS 艾默生 UH31 RS232 V21|RS232 4800 8N1|
|A45|艾默生|UPS 艾默生 UH31 三相 SNMP|Snmp|
|A48|艾默生|UPS 艾默生 UHA3R 三相 SNMP|Snmp|
|A49|艾默生|UPS 艾默生 UL33 Modbus rtu|Modbus Rtu 9600 8N1|
|A50|艾默生|UPS 艾默生 UL33 RS232|RS232 9600 8N1|
|A51|艾默生|UPS 艾默生 UL33 电总 两台并机|RS232 9600 8N1|
|A52|艾默生|UPS 艾默生 UL33 电总 V17|RS232 9600 8N1|
|A53|艾默生|UPS 艾默生 UL33 三相 SNMP|Snmp|
|A54|艾默生|UPS 艾默生 UL33 电总 V14单机|RS232 1200 8N1|
|A56|艾默生|UPS 艾默生 UHA1R snmp|Snmp|
|A58|爱维达|UPS 爱维达 RTU|Modbus Rtu 9600 8N1|
|A59|柏克|UPS 柏克 RS232|RS232 2400 8N1|
|A60|柏克|UPS 柏克 RTU|Modbus Rtu 9600 8N1|
|A61|顶尖|UPS 顶尖 overtop SNMP|Snmp|
|A62|顶尖|UPS 顶尖 SNMP 三相|Snmp|
|A63|东芝三菱|UPS 东芝三菱 TMG8000C RS232|RS232 9600 8N1|
|A64|eppc|UPS eppc SNMP|Snmp|
|A65|GA|UPS GA power+ rs232|RS232 9600 8N1|
|A66|GA|UPS GA power+ snmp|Snmp|
|A67|GA|UPS GA RFC SNMP 单相|Snmp|
|A68|GE|UPS GE LP33 30KVA|RS232 9600 8N1|
|A69|冠军|UPS 冠军 UPS新版 rs232|RS232 9600 8N1|
|A70|冠军|UPS 冠军 v4.0a|RS232 2400 8N1|
|A71|华天|UPS 华天 ONL EP RS232|RS232 2400 8N1|
|A72|华为|UPS 华为 三相 rtu|Modbus Rtu 9600 8N1|
|A73|华为|UPS 华为2000 1 3KVA rtu|Modbus Rtu 19200 8N1|
|A74|华为|UPS 华为2000 6 20KVA rtu|Modbus Rtu 9600 8N1|
|A75|华为|UPS 华为 UPS2000 SNMP|Snmp|
|A77|华为|UPS 华为 RMS MODBUS01A rtu|Modbus Rtu 9600 8N1|
|A78|金武士|UPS 金武士 单相 RTU|Modbus Rtu 9600 8N1|
|A79|科华|UPS 科华 Kelong三相UPS RS232|RS232 2400 8N1|
|A80|科华|UPS 科华 SNMP|Snmp|
|A81|科华|UPS 科华 MR33 rtu|Modbus Rtu 9600 8N1|
|A83|科瑞|UPS 科瑞 单相 Modbus TCP|Modbus Tcp|
|A84|科瑞|UPS 科瑞 三相 Modbus TCP|Modbus Tcp|
|A85|科士达|UPS 科士达 HIPOWER modbusrtu|Modbus Rtu 9600 8N1|
|A87|科士达|UPS 科士达 HiPower RS232|RS232 2400 8N1|
|A88|科士达|UPS 科士达 RS232|RS232 2400 8N1|
|A89|科士达|UPS 科士达 YDC RS232|RS232 2400 8N1|
|A91|科士达|UPS 科士达 YDC9315|RS232 2400 8N1|
|A92|科士达|UPS 科士达 ePowerV120 RS232|RS232 9600 8N1|
|A93|科士达|UPS 科士达 V20 RS232|RS232 2400 8N1|
|A94|科士达|UPS 科士达 V31 RS232|RS232 2400 8N1|
|A95|科士达|UPS 科士达 V31c RS232|RS232 2400 8N1|
|A96|科士达|UPS 科士达 DU3180 ModbusAscii|Modbus Ascii 2400 8N1|
|A97|雷迪司LADIS|UPS 雷迪司LADIS G系列 rs232|RS232 2400 8N1|
|A98|雷迪司LADIS|UPS 雷迪司LADIS G系列 三相 rs232|RS232 2400 8N1|
|A99|MGE|UPS MGE 66074卡 SNMP|Snmp|
|A100|MGE|UPS MGE Galaxy 5000 rtu|Modbus Rtu 9600 8N1|
|A101|MGE|UPS MGE U talk 串口|RS232 9600 8N1|
|A102|MGE|UPS MGE Comet DX系统 Q1|RS232 2400 8N1|
|A103|Medes|UPS Medes rs232|RS232 9600 8N1|
|A104|Mega|UPS MEGA 3P11A|RS232 2400 8N1|
|A106|Mega|UPS Mega SNMP 三相|Snmp|
|A107|摩图|UPS 摩图 SNMP 三相|Snmp|
|A108|摩图|UPS 摩图 ZHE三相 SNMP|Snmp|
|A109|凝智|UPS 凝智 Netmate SNMP|Snmp|
|A110|PCW|UPS PCW VGD(P02) rtu|Modbus Rtu 9600 8N1|
|A111|普罗泰克|UPS AHA 单相 RTU|Modbus Rtu 9600 8N1|
|A112|普罗泰克|UPS AHP 三相 rtu|Modbus Rtu 9600 8N1|
|A113|山顿|UPS 山顿 SENTRY rs232|RS232 9600 8N1|
|A115|山特|UPS 山特 (发送Q6 WA) 单相|RS232 2400 8N1|
|A116|山特|UPS 山特 (发送Q6 WA) 三相|RS232 2400 8N1|
|A117|山特|UPS 山特 (发送RS RD)|RS232 2400 8N1|
|A118|山特|UPS 山特 3a3 rs232|RS232 2400 8N1|
|A120|山特|UPS 山特 3A3QA rs232|RS232 2400 8N1|
|A121|山特|UPS 山特 3C3 EX 20 40ks|RS232 2400 8N1|
|A122|山特|UPS 山特 3C3 发RS,RD RS232|RS232 2400 8N1|
|A123|山特|UPS 山特 3C3 rtu|Modbus Rtu 9600 8N1|
|A124|山特|UPS 山特 3G3 发G1G2G3 三进三出|RS232 2400 8N1|
|A126|山特|UPS 山特 维能达通讯卡 SNMP|Snmp|
|A127|山特|UPS 山特 单相 Q1|RS232 2400 8N1|
|A129|索克曼|UPS 索克曼 snmp|Snmp|
|A130|索克曼|UPS 索克曼 NETYS rtu|Modbus Rtu 9600 8N1|
|A131|索克曼|UPS 索克曼 三相 rtu|Modbus Rtu 9600 8N1|
|A132|施耐德|UPS 施耐德 三相 rtu|RS232 2400 8位 停止1 校验码2（待核）|
|A133|施耐德|UPS 施耐德 SP20KL 33 SNMP|Snmp|
|A134|台达|UPS 台达 V1.54 3相 RS232|RS232 2400 8N1|
|A135|台达|UPS 台达 V1.55 3相 RS232|RS232 2400 8N1|
|A137|台达|UPS Delta 三相 V22|RS232 2400 8N1|
|A139|台达|UPS-台达 N13K 单相 RS232|RS232 2400 8N1|
|A140|台达|UPS 台达 HIFT SNMP|Snmp|
|A142|威能|UPS 威能 RS232|RS232 9600 8N1|
|A143|商宇|UPS 商宇 GP33 RS232|RS232 9600 8N1|
|A144|商宇|UPS 商宇 CPY Q3GS|RS232 2400 8N1|
|A145|伊顿|UPS 伊顿 ea6620 rs232|RS232 19200 8N1|
|A146|伊顿|UPS 伊顿 9E2080K 需握手 rs232|RS232 2400 8N1|
|A147|伊顿|UPS 伊顿 EDX rs232|RS232 19200 8N1|
|A148|伊顿|UPS 伊顿 EK810H rs232|RS232 19200 8N1|
|A149|伊顿|UPS 伊顿 pw9155 串口|RS232 19200 8N1|
|A150|伊顿|UPS 伊顿 pw9305 串口|RS232 19200 8N1|
|A151|伊顿|UPS 伊顿 pw9315 串口|RS232 19200 8N1|
|A152|伊顿|UPS 伊顿 pw9355 串口|RS232 19200 8N1|
|A153|伊顿|UPS 伊顿 pw9390 串口|RS232 19200 8N1|
|A154|伊顿|UPS 伊顿 pw9395 串口|RS232 19200 8N1|
|A155|伊顿|UPS 伊顿 pb9395 RS232|RS232 19200 8N1|
|A157|伊顿|UPS 伊顿 单相 RS232|RS232 2400 8N1|
|A159|易事特|UPS 易事特 EA800 单相|RS232 2400 8N1|
|A160|易事特|UPS 易事特 EA800 三进单出|RS232 2400 8N1|
|A161|易事特|UPS 易事特 EA800 三相|RS232 2400 8N1|
|A162|易事特|UPS 易事特 EA89 UUQ版本|RS232 2400 8N1|
|A163|易事特|UPS 易事特 EA89V1|RS232 2400 8N1|
|A164|易事特|UPS 易事特 EA66 RS232|RS232 2400 8N1|
|A165|易事特|UPS 易事特 EA66 rtu|Modbus Rtu 9600 8N1|
|A166|易事特|UPS 易事特 EA990 rtu|Modbus Rtu 9600 8N1|
|A167|易事特|UPS 易事特 EA89II rtu|Modbus Rtu 9600 8N1|
|A168|英威腾|UPS 英威腾 发G1G2G3 三进三出|RS232 2400 8N1|
|A169|英威腾|UPS 英威腾 UMS33 rtu|Modbus Rtu 9600 8N1|
|A170|英威腾|UPS 英威腾 HT11 rtu|Modbus Rtu 9600 8N1|
|A171|中达|UPS 中达 ges nt80k 485(类台达)|RS232 2400 8N1|
|A172|中电博微|UPS 中电博微 BWE|RS232 2400 8N1|
|GEN01|通用|通用UPS|HTTP JSON|

### 电量仪

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A173|ABB|电量仪 ABB PMC916 rtu|Modbus Rtu 9600 8N1|
|A174|爱博精电|电量仪 爱博精电Accuenergy EV390 rtu|Modbus Rtu 9600 8N1|
|A175|爱博精电|电量仪 爱博精电 Acuvim390 rtu|Modbus Rtu 9600 8N1|
|A176|爱博精电|电量仪 爱博精电 EV DV390 rtu|Modbus Rtu 19200 8N1|
|A177|安科瑞|电量仪 安科瑞 rtu|Modbus Rtu 9600 8N1|
|A179|安科瑞|电量仪 Acrel PZ系列 rtu|Modbus Rtu 9600 8N1|
|A180|安科瑞|电量仪 安科瑞 PZ 电压电流表 rtu|Modbus Rtu 9600 8N1|
|A181|安科瑞|电量仪 Acrel ACR320EFK系列 rtu|Modbus Rtu 9600 8N1|
|A183|安科利|电量仪 安科利 rtu|Modbus Rtu 9600 8N1|
|A184|爱可信|电量仪 爱可信 PD1134E RTU|Modbus Rtu 9600 8N1|
|A185|爱森思|电量仪 爱森思 rtu|Modbus Rtu 4800 8N1|
|A186|贝斯特|电量仪 贝斯特elebest YD2020 rtu|Modbus Rtu 9600 8N1|
|A187|晨桥|电量仪 晨桥 PM810CQ rtu|Modbus Rtu 9600 8N1|
|A188|楚达|电量仪 楚达 HD194E rtu|Modbus Rtu 9600 8N1|
|A189|DeySon|电量仪 DeySon P3M96LC RTU|Modbus Rtu 9600 8N1|
|A190|大导电气|电量仪 大导电气 DDKJ rtu|Modbus Rtu 9600 8N1|
|A191|达能|电量仪 达能 SC194UIF 9K4 rtu|Modbus Rtu 9600 8N1|
|A192|东启|电量仪 东启 PK6200 rtu|Modbus Rtu 9600 8N1|
|A193|东方韦博|电量仪 东方韦博 12534 RTU|Modbus Rtu 9600 8N1|
|A194|东崎|电量仪 东崎 DS9L系列 RTU|Modbus Rtu 9600 8N1|
|A195|国彪电气|电量仪 国彪电气 PD194E rtu|Modbus Rtu 9600 8N1|
|A196|格瑞|电量仪 格瑞 GR100 NEW RTU|Modbus Rtu 9600 8N1|
|A198|华健|电量仪 华健 rtu|Modbus Rtu 9600 8N1|
|A199|华伟|电量仪 华伟 A194E RTU|Modbus Rtu 9600 8N1|
|A200|海恩德|电量仪 海恩德 ED仪表 RTU|Modbus Rtu 9600 8N1|
|A201|胡克菲|电量仪 胡克非 CD194U RTU|Modbus Rtu 9600 8N1|
|A202|海盐赛威|电量仪 海盐赛威 SWNE RTU|Modbus Rtu 9600 8N1|
|A203|湖南联洲|电量仪 湖南联洲 LKM rtu|Modbus Rtu 9600 8N1|
|A204|江森智能|电量仪 江森智能 PM963 rtu|Modbus Rtu 9600 8N1|
|A205|凯弦|电量仪 PMC180N RTU|Modbus Rtu 9600 8N1|
|A206|凯弦|电量仪 凯弦 2020 rtu|Modbus Rtu 9600 8N1|
|A209|MPM|电量仪 MPM rtu|Modbus Rtu 9600 8N1|
|A210|麦哥斯|电量仪 麦哥思 PD3194E rtu|Modbus Rtu 9600 8N1|
|A211|麦哥斯|电量仪 麦哥斯 mecstar rtu|Modbus Rtu 9600 8N1|
|A212|麦德瑞|电量仪 麦德瑞 2010 RTU|Modbus Rtu 9600 8N1|
|A213|派诺|电量仪 派诺 600B RTU|Modbus Rtu 9600 8N1|
|A214|派诺|电量仪 派诺 720 RTU|Modbus Rtu 9600 8N1|
|A215|派诺|电量仪 派诺 900 RTU|Modbus Rtu 9600 8N1|
|A216|派诺|电量仪 派诺 PMAC625 rtu|Modbus Rtu 9600 8N1|
|A217|派诺|电量仪 派诺 SPM33 RTU|Modbus Rtu 9600 8N1|
|A218|Remo|电量仪 Remo 8073 RTU|Modbus Rtu 9600 8N1|
|A219|瑞森|电量仪 瑞森 RTU|Modbus Rtu 9600 8N1|
|A220|人民电器|电量仪 人民电器 RM858E rtu|Modbus Rtu 9600 8N1|
|A225|斯达森|电量仪 斯达森 modbus|Modbus Rtu 9600 8N1|
|A227|苏菲尔|电量仪 苏菲尔 rtu|Modbus Rtu 9600 8N1|
|A228|苏菲尔|电量仪 sfere PD194 H系列 rtu|Modbus Rtu 9600 8N1|
|A229|上城|电量仪 上城 PD197EZ RTU|Modbus Rtu 9600 8N1|
|A230|索科曼|电量仪 索科曼 DIRIS AP系列 rtu|Modbus Rtu 9600 8N1|
|A232|时俱|电量仪 时俱 E rtu|Modbus Rtu 9600 8N1|
|A233|威胜|电量仪 威胜 DTSD342 rtu|Modbus Rtu 9600 8位 停止1 校验码1（待核）|
|A234|雅达|电量仪 雅达 2010 RTU|Modbus Rtu 9600 8N1|
|A235|雅达|电量仪 雅达 2020 rtu|Modbus Rtu 9600 8N1|
|A236|雅达|电量仪 雅达 2037 RTU|Modbus Rtu 9600 8N1|
|A237|雅达|电量仪 雅达 2040 RTU|Modbus Rtu 9600 8N1|
|A238|雅达|电量仪 雅达 2040 RS232|RS232 9600 8N1|
|A239|雅达|电量仪 雅达 2060 RTU|Modbus Rtu 9600 8N1|
|A240|雅达|电量仪 雅达 2060 4支路 RTU|Modbus Rtu 9600 8N1|
|A241|雅达|电量仪 雅达 2200 RTU|Modbus Rtu 9600 8N1|
|A242|雅达|电量仪 雅达 DCM3366 RTU|Modbus Rtu 9600 8位 停止1 校验码2（待核）|
|A243|雅达|电量仪 雅达 DCM3366D W1型 RTU|Modbus Rtu 9600 8位 停止1 校验码2（待核）|
|A244|雅达|电量仪 雅达 DDS3366 RTU|Modbus Rtu 9600 8位 停止1 校验码2（待核）|
|A245|雅达|电量仪 雅达 DTSD3366P RTU|Modbus Rtu 9600 8N1|
|A247|雅达|电量仪 雅达 194E RTU|Modbus Rtu 9600 8N2|
|A248|雅达|电量仪 雅达 8000 RTU|Modbus Rtu 9600 8N1|
|A249|雅达|电量仪 雅达 YS889BY RTU|Modbus Rtu 9600 8位 停止1 校验码2（待核）|
|A250|雅达|电量仪 雅达 9x11 RTU|Modbus Rtu 9600 8N1|
|A251|亚特尔|电量仪 亚特尔 EM300 rtu|Modbus Rtu 9600 8N1|
|A252|易艾斯德|电量仪 易艾斯德 EM600LCD rtu|Modbus Rtu 9600 8N1|
|A254|燕赵科技|电量仪 燕赵科技 SPD706E RTU|Modbus Rtu 9600 8N1|
|A255|仪科仪表|电量仪 仪科仪表 rtu|Modbus Rtu 9600 8N1|
|A256|珠海智和|电量仪 珠海智和 ZHM900 rtu|Modbus Rtu 9600 8N1|
|B152|Z_SY|电量仪 Z SY modbus|Modbus Rtu 9600 8N1|
|GEN02|通用|通用电量仪|HTTP JSON|

### 配电开关、断路器

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A260|格锐|配电开关 格锐 GR320 rtu|Modbus Rtu 9600 8N1|
|A261|雅达|配电开关 雅达 YM D16K8 rtu|Modbus Rtu 9600 8N1|
|A262|雅达|配电开关 雅达 YM DA16 rtu|Modbus Rtu 9600 8N1|
|A263|雅达|配电开关 雅达 YM DD32 rtu|Modbus Rtu 9600 8N1|
|A265|雅达|配电开关 雅达 YM IW32 rtu|Modbus Rtu 9600 8N1|
|A266|雅达|配电开关 雅达 YM KK16 rtu|Modbus Rtu 9600 8N1|
|A267|伊顿|配电开关 伊顿 PowerWare Sm60 rs232|RS232 9600 8N1|
|A268|施耐德|断路器 施耐德 通信接口模块 RTU|Modbus Rtu 9600 8N1|
|A269|施耐德|断路器 施耐德 MT RTU|Modbus Rtu 9600 8N1|
|GEN03|通用|通用配电开关、断路器|HTTP JSON|

### 电池检测

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A274|艾默生|电池检测 艾默生 M500F 串口|RS232 9600 8N1|
|A275|ANJ|电池检测 ANJ J03 2V 112节|RS232 9600 8N1|
|A276|H3G|电池检测 H3G|Modbus Rtu 19200 8N1|
|A277|JDDJ|电池检测 JDDJ 2C 12V|Modbus Rtu 9600 8N1|
|A278|瑞雷特|电池检测 瑞雷特 BM3000 32节|RS232 9600 8N1|
|A279|瑞雷特|电池检测 瑞雷特 BM3000 36节|RS232 9600 8N1|
|A280|瑞雷特|电池检测 瑞雷特 BM3000 254节|RS232 9600 8N1|
|A281|瑞雷特|电池检测 瑞雷特 BM3000 250|RS232 9600 8N1|
|A282|瑞雷特|电池检测 瑞雷特 精简版BM00RC 2节|RS232 9600 8N1|
|A283|万慧通|电池检测 万慧通 ADU1000 串口|RS232 9600 8N1|
|A284|万慧通|电池检测 万慧通 ADU2000 串口|RS232 9600 8N1|
|A285|万慧通|电池检测 万慧通 3000 12V 48节|RS232 9600 8N1|
|A286|旺文|电池检测 旺文 DCK rtu|Modbus Rtu 9600 8N1|
|A287|旺文|电池检测 WW DC32 12V|Modbus Rtu 9600 8N1|
|B166|瑞雷特|电池检测 瑞雷特 BM3000 192节|RS232 9600 8N1|
|GEN04|通用|通用电池检测|HTTP JSON|

### 列头柜、配电柜

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A288|APC|配电柜 APC PPM rtu|Modbus Rtu 38400 8位 停止1 校验码2（待核）|
|A289|艾默生|列头柜 艾默生 LTS modbus|Modbus Rtu 9600 8N1|
|A290|艾默生|列头柜 艾默生 SPM M90 modbusrtu|Modbus Rtu 9600 8N1|
|A292|艾默生|列头柜 艾默生 SPM M90 rtu(30支路)|Modbus Rtu 9600 8N1|
|A293|奥力图OLiTu|配电柜 奥力图OLiTu RTU|Modbus Rtu 9600 8N1|
|A294|安科瑞|配电柜 安科瑞 AMC16|Modbus Rtu 9600 8N1|
|A295|CoolRow|列头柜 CoolRow Cypd|RS232 9600 8N1|
|A296|铭伟斯|列头柜 TPM168 RTU|Modbus Rtu 9600 8N1|
|A297|台达|配电柜 DELTA PDC rtu|Modbus Rtu 9600 8N1|
|A298|华晟|配电柜 华晟 rtu|Modbus Rtu 9600 8N1|
|A299|航天二院|配电柜 航天二院 rtu|Modbus Rtu 9600 8N1|
|A300|江门鼎龙|列头柜 江门鼎龙 TCP|Modbus Tcp|
|A301|JPMC|配电柜 PM5N rtu|Modbus Rtu 9600 8N1|
|A302|JPMC|配电柜 JPMC 有市电单UPS(单相开关)|Modbus Rtu 9600 8N1|
|A303|JPMC|配电柜 JPMC 有市电单UPS(三相开关输出)|Modbus Rtu 9600 8N1|
|A304|科华|配电柜 科华 78598HMI rtu|Modbus Rtu 9600 8N1|
|A305|昆仑海岸|列头柜 昆仑海岸 36支路(TCP)|Modbus Tcp|
|A306|隆兴|配电柜 隆兴 MET05|RS232 19200 8N1|
|A308|莫迪康|列头柜 莫迪康 TCP|Modbus Tcp|
|A309|莫迪康|列头柜 莫迪康 RTU|Modbus Rtu 9600 8N1|
|A310|派诺|配电柜 派诺 PMAC201 rtu|Modbus Rtu 9600 8N1|
|A311|施耐德|列头柜 施耐德 FL1105041 modbus|Modbus Rtu 9600 8N1|
|A312|思默特|配电柜 思默特 单32 RTU|Modbus Rtu 9600 8N1|
|A314|铭伟斯|配电柜 铭伟斯 DPF RTU|Modbus Rtu 38400 8N1|
|A315|雅达|列头柜 雅达 DEMS BD2 rtu|RS232 9600 8N1|
|A316|易事特|配电柜 易事特 单路输入单段馈出|Modbus Rtu 9600 8N1|
|A317|易事特|配电柜 易事特 双路输入双段馈出(分)|Modbus Rtu 9600 8N1|
|B176|雅爱达|列头柜 雅爱达 HMI modbusrtu|Modbus Rtu 9600 8N1|
|GEN05|通用|通用列头柜、配电柜|HTTP JSON|

### 直流电源

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A318|艾默生|直流电源 艾默生 psm a rs232|RS232 9600 8N1|
|A319|艾默生|直流电源 艾默生 psm a V20(两组电池组)|RS232 9600 8N1|
|A320|艾默生|直流电源 艾默生 psm a V20(一组电池组)|RS232 9600 8N1|
|A321|艾默生|直流电源 艾默生 M810G V20|RS232 原表 9601 / 9N2 异常，现场确认|
|A323|艾默生|直流电源 艾默生 M500F V20|RS232 原表 9601 / 9N2 异常，现场确认|
|A324|艾默生|直流电源 艾默生 M522S V20|RS232 原表 9601 / 9N2 异常，现场确认|
|A325|ESR|智能电源ES3000ES1500ES750|Modbus Rtu 1200 8N1|
|A326|金威|直流电源 金威 goldpowersystempower rs232|RS232 9600 8N1|
|A327|泊津|直流电源 泊津 RTU|Modbus Rtu 9600 8N1|
|A329|雅达|直流电源 雅达 YD8511 modbusrtu|Modbus Rtu 9600 8N1|
|A330|伊顿|直流电源 伊顿 PowerWare Sm30 rs232|RS232 9600 8N1|
|A331|伊顿|直流电源 伊顿SM45 RS232|RS232 19200 8N1|
|A332|伊顿|直流电源 伊顿SC100 RS232|RS232 19200 8N1|
|GEN06|通用|通用直流电源|HTTP JSON|

### 发电机

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A333|2X100GF|发电机 2X100GF RTU|Modbus Rtu 9600 8N1|
|A334|科迈ComAp|发电机 科迈ComAp 串口|Modbus Rtu 9600 8N1|
|A335|KC200E|发电机 KC200E RTU|Modbus Rtu 9600 8N1|
|A336|康明斯|发电机 康明斯 LY6110 RTU|Modbus Rtu 9600 8N2|
|A337|WeiDian|发电机 WeiDian T2210 RTU|Modbus Rtu 9600 8N1|
|A338|威能|发电机 威能机电 DSE6020 RTU|Modbus Rtu 19200 8N1|
|A339|Z_SY|发电机 Z SY jbus|Modbus Rtu 9600 8N1|
|A340|众智|发电机 众智 HGM6300 RTU|Modbus Rtu 9600 8N2|
|GEN07|通用|通用发电机|HTTP JSON|

### PDU

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A341|金盾Keydak|PDU 金盾Keydak rtu|Modbus Rtu 9600 8N1|
|A342|克莱沃|PDU 克莱沃 CPDU rs232|RS232 9600 8N1.5|
|A343|克莱沃|PDU 克莱沃 PDU rs232|RS232 19200 8N1|
|A344|克莱沃|PDU 克莱沃 MSPDU SNMP|Snmp|
|A345|克莱沃|PDU 克莱沃 MSPDU8 SNMP|Snmp|
|A346|克莱沃|PDU 克莱沃 NPM6000D SNMP|Snmp|
|A347|克莱沃|PDU 克莱沃 NPM SNMP 复杂型|Snmp|
|A348|克莱沃|PDU 克莱沃 NPM SNMP 简单型|Snmp|
|A349|克莱沃|PDU 克莱沃 IPPDU SNMP|Snmp|
|A350|雅达|PDU 雅达 32a RTU|Modbus Rtu 9600 8N1|
|A351|艺朴露|PDU 艺朴露 rs232|RS232 9600 8位 停止1 校验码1（待核）|
|A352|御电|PDU 御电 RS232|RS232 9600 8位 停止1 校验码1（待核）|
|GEN08|通用|通用PDU|HTTP JSON|

### 逆变器、光电

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A353|阳光光伏|逆变器 阳光光伏 modbusrtu|RS232 9600 8N1|
|A354|科华|控制器 科华 SPC38400 RTU|Modbus Rtu 9600 8N1|
|GEN09|通用|通用逆变器、光电|HTTP JSON|

### 温湿度

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A357|百特瑞|温湿度 百特瑞 TH802 串口|Modbus Rtu 9600 8N1|
|A358|建大仁科|温湿度 建大仁科 TH485 rtu|Modbus Rtu 4800 8N1|
|A359|KST|温湿度 kst 单通道|RS232 9600 8N1|
|A360|昆仑海岸|温湿度 昆仑海岸 JH0 rtu|Modbus Rtu 38400 8位 停止1 校验码2（待核）|
|A362|昆仑海岸|温湿度 昆仑海岸 KL N4600 rtu|Modbus Rtu 38400 8位 停止1 校验码2（待核）|
|A363|昆仑海岸|温湿度 昆仑海岸 JWST 20 rtu|Modbus Rtu 9600 8N1|
|A364|镭彩|温湿度 镭彩 RCHTTRB 串口|RS232 9600 8N1|
|A365|镭彩|温湿度 镭彩 RCHTTRBx16 串口|RS232 9600 8N1|
|A366|SBC|温湿度 SBC HT01 rtu|Modbus Rtu 9600 8位 停止1 校验码2（待核）|
|A367|盛斯腾|温湿度 盛斯腾 IPTH SNMP|Snmp|
|A368|万慧通|温湿度 万慧通 TH485 rtu|Modbus Rtu 9600 8N1|
|A369|雅达|温湿度 YD HT型|RS232 9600 8N1|
|A370|雅达|温湿度 雅达 YD8361温湿度 rtu|Modbus Rtu 9600 8N1|
|A371|雅达|温湿度 YD KS型|RS232 9600 8N1|
|A553|建大仁科|采集器 建大仁科 三合一 rtu|Modbus Rtu 4800 8N1|
|GEN10|通用|通用温湿度|HTTP JSON|

### 采集模块

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A361|昆仑海岸|采集器 昆仑海岸 KLM4542B 串口|RS232 9600 8N1|
|A538|万慧通|采集器 万慧通 7052 rtu|Modbus Rtu 9600 8N1|
|A539|万慧通|采集器 万慧通 7053 rtu|Modbus Rtu 9600 8N1|
|A540|万慧通|采集器 万慧通 7060 rtu|Modbus Rtu 9600 8N1|
|A541|万慧通|采集器 万慧通 7017 rtu|Modbus Rtu 9600 8N1|
|A542|万慧通|采集器 万慧通 7086 rtu|Modbus Rtu 9600 8N1|
|A543|博文|采集器 博文7017 串口|RS232 9600 8N1|
|A544|博文|采集器 博文 ADMA 串口|RS232 9600 8N1|
|A545|泓格（原表宏格）|采集器 宏格7052系列 串口|RS232 9600 8N1|
|A546|泓格（原表宏格）|采集器 宏格7053系列 串口|RS232 9600 8N1|
|A547|泓格（原表宏格）|采集器 宏格7055系列 串口|RS232 9600 8N1|
|A548|泓格（原表宏格）|采集器 宏格7060系列 串口|RS232 9600 8N1|
|A549|泓格（原表宏格）|采集器 宏格7063系列 串口|RS232 9600 8N1|
|A550|泓格（原表宏格）|采集器 宏格7065系列 串口|RS232 9600 8N1|
|A551|佰特瑞|采集器 BTR D86 rtu|Modbus Rtu 9600 8N1|
|A552|海盐赛威|采集器 海盐赛威 MH08 rtu|Modbus Rtu 9600 8N1|
|A554|昆仑海岸|采集器 昆仑海岸 KLM4603 串口|RS232 9600 8N1|
|A557|昆仑海岸|采集器 昆仑海岸 DFM206 RTU|Modbus Rtu 19200 8N1|
|A558|聚贤达|采集器 聚贤达DIO 串口|RS232 9600 8N1|
|A559|斯特纽|采集器 斯特纽 stu2000 混合|Modbus Tcp|
|A561|天泰兴业|采集器 天泰兴业 TS420 rtu|Modbus Rtu 9600 8N1|
|A562|盈科互动|采集器 盈科互动 TU901 串口|RS232 9600 8N1|
|A563|盈科互动|采集器 盈科互动GPRS CWT5018|YKHDGprs|
|A564|卓佑|采集器 卓佑rotek RD230 串口|RS232 9600 8N1|
|GEN11|通用|通用采集模块|HTTP JSON|

### 漏水

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A373|瑞侃TraceTek|漏水 瑞侃 TTSIM 1 RTU|Modbus Rtu 9600 8N1|
|A374|瑞侃TraceTek|漏水 瑞侃 TTDM 128 RTU|Modbus Rtu 9600 8N1|
|A375|SBC|漏水 SBC WD01(03) RTU|Modbus Rtu 9600 8位 停止1 校验码2（待核）|
|A376|TTK|漏水 TTK FG ALS RTU|Modbus Rtu 9600 8N1|
|A379|万慧通|漏水 万慧通 LDS ModbusASC|Modbus Ascii 9600 8N1|
|A380|万慧通|漏水 万慧通 LDS RTU|Modbus Rtu 9600 8N1|
|GEN12|通用|通用漏水|HTTP JSON|

### 空调

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A381|APC|空调 APC ACRD101 SNMP|Snmp|
|A382|APC|空调 APC ACRC301S SNMP|Snmp|
|A383|APC|空调 APC ACRC RTU|Modbus Rtu 19200 8N1|
|A384|AirFlow|空调 Airflow AFX 1 A RTU|Modbus Rtu 9600 8N1|
|A385|阿尔西|空调 阿尔西 DATACOOL Pcoxs主板 modbusrtu|Modbus Rtu 9600 8N1|
|A386|阿尔西|空调 阿尔西 DATACOOL UCO S05 RTU|Modbus Rtu 9600 8N1|
|A387|艾默生|空调 艾默生 PEX ACMO3U1|RS232 9600 8N1|
|A388|艾默生|空调 艾默生 PEX ACMO3U1V21|RS232 9600 8N1|
|A389|艾默生|空调 艾默生 CM+ 电总|RS232 1200 8N1|
|A390|艾默生|空调 艾默生 DME3000 电总|RS232 19200 8N1|
|A391|艾默生|空调 艾默生 DME3000(新)|RS232 19200 8N1|
|A392|艾默生|空调 艾默生 SDC 电总rs232|RS232 9600 8N1|
|A394|艾默生|空调 艾默生 LibertCRV+ rtu|Modbus Rtu 9600 8N1|
|A395|艾默生|空调 艾默生 PEX oc485卡 modbus|Modbus Rtu 9600 8N1|
|A396|艾默生|空调 艾默生 PEX SNMP|Snmp|
|A397|艾默生|空调 艾默生 PEXCW 电总2.1|RS232 9600 8N1|
|A398|艾默生|空调 艾默生 ATP07C1 rtu|Modbus Rtu 19200 8N1|
|A399|艾特网能|空调 艾特网能 Smart3000 RTU|Modbus Rtu 9600 8N1|
|A400|艾洛其|空调 艾洛其 RS485 RTU|Modbus Rtu 9600 8N1|
|A401|CTDG|空调 CTDG RS485 RTU|Modbus Rtu 9600 8N1|
|A402|CITEC|空调 CITEC RTU|Modbus Rtu 9600 8N1|
|A403|顿罕布什|空调 顿罕布什 DWCP040 RTU|Modbus Rtu 9600 8N1|
|A406|大金|空调 大金原版 串口|RS232 9600 8N1|
|A410|大金|空调 大金VRV rtu|Modbus Rtu 9600 8N2|
|A411|登高DEGOC|空调 登高DEGOC 卡乐rtu|Modbus Rtu 9600 8N1|
|A412|菲利克斯|空调 菲利克斯 modbus|Modbus Rtu 9600 8N1|
|A413|格力|空调 格力 TS01 RS232|RS232 9600 8N1|
|A414|格力|空调 格力 电总 V21|RS232 4800 8N1|
|A415|格力|空调 格力 恒温恒湿|RS232 9600 8N1|
|A416|国祥|空调 国祥 西门子控制器 modbus|Modbus Rtu 9600 8N1|
|A417|海尔|空调 海尔 QMS RS232|RS232 9600 8位 停止1 校验码2（待核）|
|A418|海洛斯|空调 海洛斯 Hirolink Modbus V 2.90|Modbus Rtu 9600 8N1|
|A419|海洛斯|空调 海洛斯 Hirolink modbus V2.97|Modbus Rtu 9600 8N1|
|A420|海洛斯|空调 海洛斯 Hirsoll 串口|Modbus Rtu 9600 8N1|
|A421|海瑞弗|空调 海瑞弗 rs232|RS232 9600 8N1|
|A422|海瑞弗|空调 海瑞弗 rtu|Modbus Rtu 9600 8N1|
|A424|海瑞弗|空调 海瑞弗 P系列 rtu|Modbus Rtu 9600 8N1|
|A425|华为|空调 华为 RTU|Modbus Rtu 9600 8N1|
|A426|华为|空调 华为 Netcol8000 RTU|Modbus Rtu 9600 8N1|
|A427|海瑞森|空调 海瑞森 SL1600 RTU|Modbus Rtu 9600 8N1|
|A428|海瑞森|空调 海瑞森 SL1600 TH3 RTU|Modbus Rtu 9600 8N1|
|A429|海瑞森|空调 海瑞森 SL1600F TH3 RTU|Modbus Rtu 9600 8N1|
|A430|吉荣|空调 吉荣 RTU|Modbus Rtu 9600 8N1|
|A431|佳力图|空调 佳力图 13系列 modbus|Modbus Rtu 9600 8N1|
|A432|佳力图|空调 佳力图 M816 rtu|Modbus Rtu 9600 8N1|
|A433|佳力图|空调 佳力图 KN10 RTU|Modbus Rtu 9600 8N1|
|A435|佳力图|空调 佳力图 MEAU系列 rs232|RS232 1200 7位 停止1 校验码2（待核）|
|A436|佳力图|空调 佳力图 电总 V21|RS232 9600 8N1|
|A437|金森|空调 金森 RTU|Modbus Rtu 9600 8N1|
|A438|金万众|空调 金万众 HFD40WM RTU|Modbus Rtu 9600 8N1|
|A439|科华|空调 科华 KHNA X25 RTU|Modbus Rtu 9600 8N1|
|A440|卡洛斯|空调 卡洛斯 modbus|Modbus Rtu 9600 8N1|
|A441|卡乐|空调 卡乐 CarelBMS|Modbus Rtu 19200 8N1|
|A442|科士达|空调 科士达 MatrixAir rtu|Modbus Rtu 9600 8N1|
|A443|科士达|空调 科士达 StationAir RTU|Modbus Rtu 9600 8N1|
|A444|克莱门特|空调 克莱门特 RTU|Modbus Rtu 9600 8N1|
|A445|麦克维尔|空调 麦克维尔Mcquar 外机 modbus|Modbus Rtu 9600 8N1|
|A446|雷诺威|空调 雷诺威 SL1600 RTU|Modbus Rtu 9600 8N1|
|A447|联发科|空调 联发科 组装 Modbus TCP|Modbus Tcp|
|A448|美的|空调 美的 卡乐PCOS004850 modbus|Modbus Rtu 19200 8N1|
|A449|美的|空调 美的 3.6 RTU|Modbus Rtu 9600 8N1|
|A450|美的|空调 美的 SAF 电总v21|RS232 9600 8N1|
|A451|RC集团|空调 RC集团 Modicon modbus|Modbus Rtu 9600 8N1|
|A453|思太登高|空调 思太登高 卡尔RTU|Modbus Rtu 9600 8N1|
|A454|斯图斯|空调 斯图斯 C5000 rs232|RS232 9600 8N1|
|A455|斯图斯|空调 斯图斯 C6000 新版 串口|RS232 9600 8N1|
|A456|斯图斯|空调 斯图斯 C6000 新版 串口标准版2|Modbus Rtu 9600 8N1|
|A457|斯图斯|空调 斯图斯 C7000 modbus|Modbus Rtu 9600 8N1|
|A459|申菱|空调 申菱 FLCCU3212 RTU|Modbus Rtu 19200 8N1|
|A460|思迈普|空调 思迈普 SMPA16MCA2CC rs232|RS232 9600 8N1|
|A461|索克曼|空调 索克曼 HF60 ACSII|Modbus Ascii 9600 8N1|
|A462|台达|空调 台达 rtu|Modbus Rtu 9600 8N1|
|A464|信捷|空调 信捷XC RTU|Modbus Rtu 19200 8位 停止1 校验码2（待核）|
|A465|雅力顿|空调 雅力顿 modbus|Modbus Rtu 9600 8N1|
|A466|依米康|空调 依米康 EDA2 modbus|RS232 9600 8N1|
|A467|依米康|空调 依米康 K200 SCA modbusrtu|Modbus Rtu 9600 8N1|
|A468|依米康|空调 依米康 SDA II rs232|RS232 9600 8N1|
|A469|易事特|空调 易事特 RTU|Modbus Rtu 9600 8N1|
|A470|易事特|空调 易事特EC DX RTU|Modbus Rtu 9600 8N1|
|A471|英维克|空调 英维克 07 CyberMate DX|RS232 9600 8N1|
|A472|英维克|空调 英维克 CyberMate DX rs232|RS232 9600 8N1|
|A473|英维克|空调 英维克 CyberMate EVO rs232|RS232 9600 8N1|
|A474|优力|空调 优力 UG40 modbus|Modbus Rtu 19200 8N1|
|A476|优力|空调 优力 UG40 SNMP|Snmp|
|A477|约顿|空调 约顿 Tmaster 电总|RS232 9600 8N1|
|A478|约顿|空调 约顿 new 电总|RS232 9600 8N1|
|A479|约顿|空调 约顿 电总V20|RS232 9600 8N1|
|B211|阿尔西|空调 阿尔西 CYBERCOOL PCO3 modbus|Modbus Rtu 9600 8N1|
|GEN13|通用|通用空调|HTTP JSON|

### 空调自启动

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A480|佰特瑞|空调自启动 佰特瑞 RS816 RTU|RS232 9600 8N1|
|A481|万彗通|空调自启动 万彗通 2501 RTU|Modbus Rtu 9600 8N1|
|A482|万彗通|空调自启动 万彗通 2511双机 RTU|Modbus Rtu 9600 8N1|
|GEN14|通用|通用空调自启动|HTTP JSON|

### 气体检测

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A485|富安达|气体检测 富安达 FAD 8000系列 串口|RS232 9600 8N1|
|A486|安帕尔|气体检测 安帕尔 rtu|Modbus Rtu 9600 8N1|
|A487|博康|气体检测 博康燃气主机 rs232|RS232 57600 8N1|
|A488|国瑞|气体检测 国瑞 GRI 串口|RS232 9600 8N1|
|A489|欧脉|气体检测 欧脉 Y300 sf6 串口|RS232 9600 8N1|
|GEN15|通用|通用气体检测|HTTP JSON|

### 水泵

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A490|科蓝水务|水泵控制器 科蓝水务 FM2013 rtu|Modbus Rtu 9600 8N1|
|GEN16|通用|通用水泵|HTTP JSON|

### 新风机

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A491|DL10027|新风机 DL10027 modbusrtu|Modbus Rtu 9600 8N1|
|A493|海林|新风机 海林 HL8006 RTU|Modbus Rtu 4800 8位 停止1 校验码1（待核）|
|A495|环都拓普|新风机 环都拓普 XHBQ RTU|Modbus Rtu 4800 8位 停止1 校验码1（待核）|
|A496|通用|新风机 modbusrtu|Modbus Rtu 9600 8N1|
|A497|沐风|新风机 沐风 AC808 RS232|RS232 2400 8N1|
|A499|AHK|新风机 AHK RTU|Modbus Rtu 9600 8N1|
|A500|YADU|新风机 YADU|RS232 9600 8N1|
|GEN17|通用|通用新风机|HTTP JSON|

### 温控器

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A494|海林|温控器 海林 HL8001 RTU|Modbus Rtu 4800 8位 停止1 校验码1（待核）|
|GEN18|通用|通用温控器|HTTP JSON|

### 压差

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A501|CATIC|压差表 CATIC DPGT rtu|Modbus Rtu 9600 8N1|
|GEN19|通用|通用压差|HTTP JSON|

### 流量积算仪

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A502|TRD|流量积算仪 TRD420R RTU|Modbus Rtu 9600 8N1|
|GEN20|通用|通用流量积算仪|HTTP JSON|

### 噪音

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A503|阿尔泰|噪音 阿尔泰 rtu|Modbus Rtu 9600 8N1|
|GEN21|通用|通用噪音|HTTP JSON|

### 消防

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A504|松江电子|消防 松江电子 JB1506 串口|RS232 9600 8N1|
|A505|松江电子|消防 松江电子 JB1506a64p 串口|RS232 9600 8N1|
|A506|鼎盛特|火灾报警器|RS232 9600 8N1|
|A507|鼎盛特|消防 鼎盛特 fmst吸气采样火灾报警器 rs232|RS232 9600 8N1|
|A508|icam|消防 iacm IFT-P RTU|Modbus Rtu 9600 8N1|
|A509|利达|消防 利达 LD128E rs232|RS232 9600 8N1|
|GEN22|通用|通用消防|HTTP JSON|

### 网络PING

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A511|通用|IT PING|HTTP JSON|

### 光放

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A525|凌云天博|IT 光放 凌云天博 EDFA1550nm snmp|Snmp|
|A526|凌云天博|IT 光放 凌云天博 LOA3000 snmp|Snmp|
|A527|凌云天博|IT 光放 凌云天博 TBS1102 snmp|Snmp|
|A528|凌云天博|IT 光放 凌云天博 TBS2202 snmp|Snmp|
|A529|凌云天博|IT 光放 凌云天博 U1550Tx snmp|Snmp|
|A530|凌云天博|IT 光传输机 天博|Snmp|
|GEN23|通用|通用光放|HTTP JSON|

### 中继网关

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A531|鼎和|IT 中继网关|Snmp|
|GEN24|通用|通用中继网关|HTTP JSON|

### 数据库

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A532|SQL|数据库监控|HTTP JSON|

### 监控主机

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A533|AKCP|采集器 AKCP SP SNMP|Snmp|
|A534|AKCP|采集器 AKCP SP Trap|Snmp|
|A535|APC|采集器 APC NetBotz SNMP|Snmp|
|A536|Sensaphone|采集器 IMS1000 SNMP|Snmp|
|A537|Sensaphone|采集器 IMS4000 SNMP|Snmp|
|GEN25|通用|通用监控主机|HTTP JSON|

### 液位

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A560|通用|采集器 超声波液位变送器 串口|RS232 9600 8N1|
|GEN26|通用|通用液位|HTTP JSON|

### 虚拟变量

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A565|通用|其他 虚拟变量|HTTP JSON|
|A566|温湿度|虚拟变量 温湿度 二级报警|HTTP JSON|

### 能效

|键|品牌或系列|模板|通信参考|
|---|---|---|---|
|A567|PUE|机房 PUE|HTTP JSON|

## 剔除和合并记录

### 个人修改或测试副本（6）

A6、A38、A128、A253、A322、A328。

### 同型号协议重复（33）

按“原行 → 保留行”查找。

A11 → A10、A22 → A23、A46 → A45、A47 → A45、A57 → A56、A82 → A81、A86 → A85、A90 → A89、A119 → A118、A141 → A140、A158 → A155、A182 → A181。

A197 → A196、A207 → A206、A226 → A225、A264 → A263、A291 → A290、A307 → A296、A313 → A297、A407 → A406、A409 → A406、A423 → A422、A434 → A433、A458 → A457。

A463 → A462、A475 → A474、A483 → A481、A484 → A482、A492 → A491、A514 → A513、A515 → A513、A555 → A361、A556 → A362。

### 标注停用或删除（19）

A25、A55、A105、A114、A136、A138、A208、A273、B17、B71、B77、B81、B82、B83、B89、B90、B91、B122、B163。

### 杂牌、山寨、未知或测试（17）

A178、A224、A246、A257、A258、A259、A356、A372、A404、A405、A408、A498、B148、B223、B224、B227、B283。

### 空行或只有分类（5）

A270、A271、A272、A510、B286。

### 跨表重复（300）

按“原行 → 保留行”查找。

B2 → A2、B3 → A3、B4 → A4、B5 → A5、B6 → A10、B7 → A10、B8 → A12、B9 → A13、B10 → A14、B11 → A15、B12 → A16、B13 → A20。

B14 → A21、B15 → A23、B16 → A24、B18 → A26、B19 → A27、B20 → A28、B21 → A29、B22 → A30、B23 → A35、B24 → A36、B25 → A39、B26 → A40。

B27 → A41、B28 → A42、B29 → A44、B30 → A45、B31 → A48、B32 → A49、B33 → A50、B34 → A51、B35 → A53、B36 → A56、B37 → A58、B38 → A59。

B39 → A60、B40 → A61、B41 → A62、B42 → A63、B43 → A64、B44 → A65、B45 → A66、B46 → A69、B47 → A70、B48 → A71、B49 → A72、B50 → A75。

B51 → A79、B52 → A80、B53 → A83、B54 → A84、B55 → A85、B56 → A87、B57 → A88、B58 → A89、B59 → A92、B60 → A93、B61 → A94、B62 → A97。

B63 → A98、B64 → A99、B65 → A100、B66 → A101、B67 → A104、B69 → A109、B70 → A113、B72 → A115、B73 → A116、B74 → A117、B75 → A118、B76 → A118。

B78 → A122、B79 → A124、B80 → A125、B84 → A129、B85 → A130、B86 → A131、B87 → A134、B88 → A135、B92 → A142、B93 → A145、B94 → A147、B95 → A148。

B96 → A149、B97 → A150、B98 → A151、B99 → A152、B100 → A153、B101 → A154、B102 → A155、B103 → A156、B104 → A159、B105 → A160、B106 → A161、B107 → A162。

B108 → A163、B109 → A171、B110 → A174、B111 → A177、B112 → A179、B113 → A186、B114 → A187、B115 → A191、B116 → A192、B117 → A193、B118 → A196、B119 → A196。

B120 → A200、B121 → A205、B123 → A209、B124 → A210、B125 → A211、B126 → A213、B127 → A214、B128 → A215、B129 → A216、B130 → A218、B131 → A221、B132 → A222。

B133 → A223、B134 → A225、B135 → A227、B136 → A228、B137 → A229、B138 → A230、B139 → A231、B140 → A234、B141 → A235、B142 → A236、B143 → A237、B144 → A238。

B145 → A239、B146 → A241、B147 → A245、B149 → A242、B150 → A251、B151 → A252、B153 → A260、B154 → A261、B155 → A262、B156 → A263、B157 → A263、B158 → A265。

B159 → A266、B160 → A267、B161 → A268、B162 → A269、B164 → A274、B165 → A278、B167 → A283、B168 → A284、B169 → A286、B170 → A288、B171 → A289、B172 → A290。

B173 → A290、B174 → A296、B175 → A311、B177 → A316、B178 → A317、B179 → A318、B180 → A325、B181 → A326、B182 → A329、B183 → A330、B184 → A333、B185 → A334。

B186 → A335、B187 → A339、B188 → A341、B189 → A342、B190 → A347、B191 → A348、B192 → A350、B193 → A351、B194 → A353、B195 → A355、B196 → A357、B197 → A359。

B198 → A364、B199 → A366、B200 → A368、B201 → A369、B202 → A370、B203 → A373、B204 → A375、B205 → A376、B206 → A377、B207 → A379、B208 → A380、B209 → A381。

B210 → A384、B212 → A385、B213 → A387、B214 → A389、B215 → A390、B216 → A391、B217 → A392、B218 → A393、B219 → A395、B220 → A396、B221 → A398、B222 → A401。

B225 → A406、B226 → A406、B228 → A406、B229 → A412、B230 → A413、B231 → A416、B232 → A425、B233 → A418、B234 → A419、B235 → A420、B236 → A421、B237 → A427。

B238 → A430、B239 → A431、B240 → A432、B241 → A435、B242 → A438、B243 → A440、B244 → A441、B245 → A442、B246 → A443、B247 → A444、B248 → A445、B249 → A448。

B250 → A449、B251 → A451、B252 → A452、B253 → A453、B254 → A454、B255 → A455、B256 → A456、B257 → A457、B258 → A460、B259 → A462、B260 → A462、B261 → A465。

B262 → A466、B263 → A467、B264 → A468、B265 → A471、B266 → A472、B267 → A473、B268 → A474、B269 → A476、B270 → A477、B271 → A478、B272 → A480、B273 → A481。

B274 → A482、B275 → A481、B276 → A482、B277 → A485、B278 → A488、B279 → A489、B280 → A486、B281 → A491、B282 → A496、B284 → A504、B285 → A505、B287 → A511。

B288 → A513、B289 → A513、B290 → A517、B291 → A518、B292 → A519、B293 → A520、B294 → A525、B295 → A526、B296 → A527、B297 → A528、B298 → A529、B299 → A531。

B300 → A532、B301 → A533、B302 → A536、B303 → A537、B304 → A538、B305 → A539、B306 → A540、B307 → A541、B308 → A542、B309 → A543、B310 → A545、B311 → A546。

B312 → A547、B313 → A548、B314 → A549、B315 → A550、B316 → A554、B317 → A362、B318 → A559、B319 → A558、B320 → A564、B321 → A565、B322 → A566、B323 → A567。

### 前表已剔除的副本（1）

B68。

A 表第 121 行和 B 表第 77 行型号相近，旧表标为停用，新表另有独立记录，保留新表的品类属性，未复用旧协议。
