# Sable SafeNBT · 测试版

Minecraft 1.21.1 / NeoForge，针对 Sable Photomancy 1.0.1、1.0.2、1.0.3 与 Create 6.0.10。编译环境 Java 21、NeoForge 21.1.248、Sable 2.0.7。需要上游模组和它们自己的前置；不替换上游 JAR，不新增客户端物品、界面或网络协议。

## 使用

先在独立测试服备份存档、结束正在打印的任务，再将构建生成的 `sable-safenbt-<版本号>.jar`（版本号来自 `gradle.properties` 的 `mod_version`）放到服务端 mods 目录并重启。单机需装在运行内置服务器的一端。目标为服务端单装；尚未完成真实联机测试。首次加载世界后，在世界的 `serverconfig/sable_safenbt-server.toml` 中调整：

```toml
[entities]
allowDynamicStructures = false
allowOtherEntities = false
```

两项独立控制保存和打印，遇到禁用类别整张拒绝，不删掉实体继续打印。动态结构按 Photomancy 的 Create Contraption 类型判定，普通 Sable 船体不属于这一类。保存只检查实际导出的实体，沿用原版 Mapper 对临时实体的排除。其他实体开关不是实体 NBT 净化器；建议两项保持关闭。

排查预检失败时，可在同一配置文件中临时开启诊断日志（默认关闭）：

```toml
[diagnostics]
logPreflightFailures = true
```

开启后，打印前预检中出现的非预期内部异常（不是已识别的策略拒绝）会连同堆栈写入服务端日志，便于区分上游行为变化与本模组问题。保存方向的实体检查目前仍只返回统一提示，不记录堆栈。第三方异常的文本可能包含玩家提供的名称或数据，请只在排障时开启，不要直接公开日志。

打印前检查实际使用的方块和支持的 Contraption 内部方块。没有物品形式时提示“禁止打印：蓝图包含没有物品形式的方块”；动力曲轴例外，报价每个一根传动杆。预检拒绝不会启动新的打印任务，也不对已经运行的任务做撤销或退款。请勿在打印过程中修改策略。

## 处理范围

- 服务端相机、蓝图工具、蓝图桌、手稿上传、胶片报价、投影仪、普通放置、旧加农炮与增量建造；1.0.2/1.0.3 的预制胶片也经过放置检查。存档/导入不重写蓝图文件；打印时使用净化副本。直接调用上游导出 API 的其他模组不属于已测保存入口。
- 复用 Photomancy 的 `BlueprintNbtSanitizers`、原有 fallback 和 `BlueprintBuildPayloads`。不把 FULL 当成自动放行。通过方块自身工厂构造不挂入世界的临时方块实体，调用 Create 的 `BlockHelper.prepareBlockEntityData`，包括其已注册写入器和后处理。没有上游写入器的普通容器不继承蓝图库存。信任安装的模组、写入器和数据包；临时实例不是隔离沙箱，不能保证不可信模组代码安全。
- Mapper 没有通用字段查询接口。仅对已确认的弹簧、万向节、Create 链接等蓝图内引用做类型、规范编码及必要的互指检查，保留上游 Mapper 回调与事件。对 1.0.3 的显示链接、工厂面板和注册了 `CreateLinkMapper` 的链接类方块，只接受带规范 `sable_schematic_api:link_target` 的拓扑，并由上游 Mapper 重写为新位置；未带规范本地引用的旧坐标会被丢弃，避免把蓝图里的绝对位置带到新世界。未知 Mapper 不自动获得额外字段，个别机器可能重置或缺少连接。全局附加事件数据、实体运行态及所有第三方存储没有全面验证。
- 对声明了 Create 特殊需求且有有效方块实体数据的第三方方块，调用 `ItemRequirement.of`，保持物品组件匹配。已注册的优先级更高的上游规则优先。无法表达的耐久消耗或自定义匹配、带特殊材料需求的动态内部方块实体等情况会拒绝，不能承诺所有第三方机制都能打印。预制胶片沿用原模组免材料语义。
- 预检以解码后的蓝图对象为缓存单位，首次遍历实际方块，按调色板去重，按需复制。结果随对象回收；开关、维度或标签版本变化会重新判定。预检不做每 tick 全图扫描；首次同步扫描仍可能在大量方块实体时产生开销，尚无真实 TPS 数据。

## 验证与构建

源码包不包含第三方游戏 JAR。Windows 下使用 JDK 21，传入官方版本的本地路径（不是放到正式服中执行）：

```powershell
.\prepare-libs.ps1 -Create '...\create-1.21.1-6.0.10.jar' -Sable '...\sable-neoforge-1.21.1-2.0.7.jar' -Photomancy101 '...\sable-photomancy-1.0.1.jar' -Photomancy102 '...\sable-photomancy-1.0.2.jar' -Photomancy103 '...\sable-photomancy-1.0.3.jar'
.\gradlew.bat build test102 test103 sourceBundle
```

`prepare-libs.ps1` 会按固定 SHA-256 校验传入的上游 JAR（传入 `-Photomancy102`、`-Photomancy103` 时分别包括 1.0.2、1.0.3），以及从 Create、Sable 中解出的 Flywheel、Ponder、Registrate、Sable Companion；已有文件内容不一致时会直接失败。省略 `-Photomancy102` 或 `-Photomancy103` 时仍会复核 `libs/verification/` 中已有的对应验证文件。

使用 `-Pmod_version=<版本号>` 覆盖版本时，模组元数据、产物文件名和源码包内的 `gradle.properties` 都会使用生效版本。

如果本机禁止运行 PowerShell 脚本，也可手动将 Create 6.0.10、Sable 2.0.7、Photomancy 1.0.1 以及 Create 的 META-INF/jarjar 内的 Flywheel、Ponder、Registrate 和 Sable 的 sable-companion JAR 放进 `libs/`。将 `sable-photomancy-1.0.2.jar`、`sable-photomancy-1.0.3.jar` 单独放进 `libs/verification/`。

`test` 使用 1.0.1；`test102`、`test103` 分别使用独立 JVM 和 1.0.2、1.0.3。测试包括开关、消息、缓存键、Mapper 引用与字段删除、1.0.3 Create 链接拓扑重建；通过真实 Mixin 和 MixinExtras 在离线环境变换上游发行类，再做 ASM 验证。测试宿主只在 test 源集，不随模组发布。并未启动游戏或实测其他模组同时注入的情况。

Windows 下如果仓库位于含中文的路径，而 Gradle 9.2.1 的测试进程提示找不到测试类，可临时用 `subst S: <项目路径>` 映射一个纯 ASCII 盘符，再从 `S:\` 运行同一 Gradle 命令；测试完成后用 `subst S: /D` 取消映射。

实机验收：空船、带库存容器、带配置的 Create 设备、双向弹簧、单独/混合实体、无物品形式方块、动力曲轴数量、CBC 不同引信及缺料、1.0.3 Create 显示链接与工厂面板跨位置迁移、标签重载、旧蓝图、两种打印机和投影仪。分别核对提示、材料列表、实际扣费、放置结果；对千/万/十万方块蓝图分别测首次报价和后续 tick 时间。
