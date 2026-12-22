# D 模块 · 教材与库存、旧书回收、库存流水

## 数据库升级

使用 JDK 21、MySQL 8 和仓库原有前端依赖。新库先执行 [14 建表](../sql/14_textbook_selection.sql)，需要演示数据时可依次导入 15 和 C 的 16_order_demo_data.sql。已有基础表的库直接执行 [17 回收升级](../sql/17_inventory_recycle.sql)，不要重复建库。

17 号脚本增加回收主表、回收明细表，给旧书验收记录增加可空的明细关联和唯一索引。升级后共 13 张表。脚本可重复执行，保留旧记录。开发机上的申请和付款数据不会随 Git 提交同步。

## 演示流程

1. 教务在「教材与库存管理」查看教材在库、预占及可用量。新旧书分别计算，编辑教材信息不会覆盖库存。停用后教师无法新选用该书，学生仍可回收。
2. 学生在「我的旧书回收」添加两本《数据库系统概论》和一本《基础会计》。按脚本 15 的价格，预计 2 × 21 + 24.50 = 66.50 元。待验收期间可修改、撤销。
3. 教务在「旧书回收管理」为同一学生重复登记同种教材，系统应显示已有待验收单号。学生自助和教务代办共用这一限制。
4. 现场实交数量必须与申请相符。第一种书填 1 本合格、1 本成色不达标，第二种书填 1 本合格。每行四种结果共用申请数量，分满后须先减再加。确认后两种旧书各增加 1 本，待付款 45.50 元。全部不合格时不入库、不付款。
5. 教务确认模拟付款后，学生可查付款时间、方式、经办人和累计收益。付款只登记一次，不发生实际转账。
6. 在「库存流水管理」按教材、类型、日期筛选，点击回收单号查看明细。在选中的业务库中运行 [18 只读对账](../sql/18_inventory_check.sql)，最后三组查询用于排查数量、回收入库及采购差异。

## 模块对接和数据一致性

- A 的登录拦截器校验角色。学生数据按登录用户隔离，教务代办通过用户管理接口选择学生。菜单和路由定义见 [inventory.js](../textbook-web/src/router/inventory.js)。
- B 的教师申报负责课程用书审批。旧书验收合格后直接入库，不再产生一条教师申报。
- C 的征订明细「确认到货」调用 D 的 [InventoryService](../textbook-server/src/main/java/com/example/textbook/service/InventoryService.java)。只处理征订中或已截止批次的已确认明细。按生成列 purchase_qty 整单入库，数量为零时只推进状态。已确认到货的明细不能再次入库。预占、释放和发放仍由 C 完成。
- [RecycleService](../textbook-server/src/main/java/com/example/textbook/service/RecycleService.java) 以学生和教材限制重复申请，验收或撤销时释放待验收唯一索引占用。验收时锁定申请，逐项核对数量，按验收结果拆分记录。合格部分按新书半价计入应付金额，写类型 8 流水。失败时整单回滚。
- 流水 1、4 计新书入库，2、3、5 计新书出库，8 计旧书入库，9、12 计旧书出库。6、7、10、11 只改变可用量，不计入实物出入统计。当前库存直接读取教材表，包含初始库存。

## 运行测试

在独立的本机 MySQL 测试库 textbook_d_test 中执行 14、17 号脚本的副本，先将副本中所有 textbook_db 替换为 textbook_d_test。设置 DB_USERNAME、DB_PASSWORD 和 INVENTORY_TEST_PORT（测试库实例的端口）。在 textbook-server 中运行 `mvn test`，检查 [InventoryIntegrationTest](../textbook-server/src/test/java/com/example/textbook/InventoryIntegrationTest.java) 的 Skipped 为 0。未设置测试端口时会跳过这些用例。前端在 textbook-web 中运行 `npm run build`。
