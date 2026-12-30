# C 模块说明（成员 C）

负责表：`order_batch` 征订批次、`order_item` 征订明细、`student_textbook` 学生教材领用。
对应功能：征订测算、学生选新书 / 旧书、缴费领书。

## 一、代码结构

后端（`textbook-server`）：

| 层 | 文件 |
|---|---|
| 实体 | `entity/OrderBatch.java`、`entity/OrderItem.java`、`entity/StudentTextbook.java` |
| Mapper | `mapper/OrderBatchMapper.java`、`mapper/OrderItemMapper.java`、`mapper/StudentTextbookMapper.java`、`mapper/OrderReferenceMapper.java`（只读选用申请）、`mapper/OrderTextbookStockMapper.java`（库存预占/释放/扣减）、`mapper/OrderInventoryRecordMapper.java`（写库存流水） |
| Service | `service/OrderBatchService.java`（批次、测算、状态流转、发放）、`service/StudentTextbookService.java`（选书、改选、取消、缴费） |
| Controller | `controller/AdminOrderBatchController.java`（`/api/admin/order-batches`）、`controller/StudentOrderController.java`（`/api/student/orders`） |
| VO / DTO | `vo/OrderBatchVO`、`vo/OrderItemVO`、`vo/StudentTextbookVO`、`vo/TextbookStockVO`、`vo/SelectionCandidateVO`；`dto/OrderBatchDTO`、`dto/OrderItemCreateDTO`、`dto/OrderItemQuantityDTO`、`dto/StudentOrderDTO` |

前端（`textbook-web`）：

- `src/views/admin/OrderBatchManage.vue`：征订批次管理（新建、测算、发布、截止、完成、发放）
- `src/views/student/MyTextbooks.vue`：我的教材（选新书 / 旧书、缴费、改选、取消）
- 路由与菜单：在 `src/router/index.js`、`src/layouts/MainLayout.vue` 中各追加了 C 模块的两项

演示数据：`sql/16_order_demo_data.sql`（学生账号、已通过审核的选用申请、旧书库存），需在 `14_`、`15_` 之后执行。

## 二、业务流程与状态

批次状态：`0 草稿 → 1 征订中 → 2 已截止 → 3 已完成`
明细状态：`0 待确认 → 1 已确认 → 2 已入库 → 3 已发放`

1. **新建批次（草稿）**：教务选择学期，勾选该学期"已通过审核且未被其他批次收录"的选用申请，
   自动生成征订明细，需求数量默认取选用申请的预计用书人数，单价取教材价格快照。
2. **征订测算**：按当前库存自动计算
   - 旧书满足 `use_old_qty = min(需求, 旧书可用量)`，旧书可用量 = `used_stock - used_locked_stock`
   - 新书库存满足 `use_stock_qty = min(剩余需求, 新书可用量)`，新书可用量 = `new_stock - new_locked_stock`
   - 需采购 `purchase_qty = quantity - use_old_qty - use_stock_qty`（数据库生成列）
   - 草稿阶段可调整需求数量、增删明细、重新测算；同一教材被多条明细引用时按明细顺序依次分配库存。
3. **发布征订**：明细置为"已确认"，并按测算结果预占库存（新书 `new_locked_stock`、旧书 `used_locked_stock`），同时写库存流水。库存不足时整批回滚。
4. **学生选书**：只能选本班级、且批次处于"征订中"并没过截止时间的明细；每个学生对每条明细只能有一条记录；
   选旧书的人数不能超过该明细的 `use_old_qty`（旧书只发选旧书的同学）。
5. **缴费**：新书按明细单价快照全价，旧书按 50% 计价；已缴费的记录不能改选或取消。
6. **发放**：教务单个或批量发放。发放时扣减对应库存（新书扣 `new_stock`、旧书扣 `used_stock`）、释放相应预占、写库存流水；
   未缴费不能发放，库存不足会提示先入库。
7. **截止**：学生不能再选书和缴费。
8. **完成批次**：释放未用完的预占，明细推进为"已发放"。仍有已缴费未领书的学生时不允许完成。

## 三、接口一览

教务端（需 ADMIN）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/admin/order-batches` | 分页查询批次（status / semester / keyword） |
| POST | `/api/admin/order-batches` | 新建草稿批次并测算 |
| GET | `/api/admin/order-batches/{id}` | 批次详情（含汇总统计） |
| PUT | `/api/admin/order-batches/{id}` | 修改草稿基本信息 |
| DELETE | `/api/admin/order-batches/{id}` | 删除草稿批次 |
| GET | `/api/admin/order-batches/{id}/items` | 明细列表（含库存快照与选书统计） |
| POST | `/api/admin/order-batches/{id}/items` | 草稿追加明细 |
| PUT | `/api/admin/order-batches/{id}/items/{itemId}` | 草稿调整需求数量（自动重新测算） |
| DELETE | `/api/admin/order-batches/{id}/items/{itemId}` | 草稿删除明细 |
| POST | `/api/admin/order-batches/{id}/recalculate` | 按当前库存重新测算 |
| POST | `/api/admin/order-batches/{id}/publish` | 发布并预占库存 |
| POST | `/api/admin/order-batches/{id}/close` | 截止征订 |
| POST | `/api/admin/order-batches/{id}/finish` | 完成批次并释放剩余预占 |
| POST | `/api/admin/order-batches/{id}/items/{itemId}/stock-in` | 明细确认到货入库 |
| GET | `/api/admin/order-batches/{id}/students` | 批次内学生选书 / 缴费 / 领书名单 |
| POST | `/api/admin/order-batches/students/{recordId}/deliver` | 单个发放 |
| POST | `/api/admin/order-batches/{id}/deliver` | 批量发放已缴费未领书 |
| GET | `/api/admin/order-batches/options/selections?semester=` | 候选选用申请 |

学生端（需 STUDENT）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/student/orders` | 我的选书 / 缴费 / 领书记录 |
| GET | `/api/student/orders/pending-items` | 本班级当前可选择的征订明细 |
| POST | `/api/student/orders` | 选书（`orderItemId` + `bookType` 1新书 2旧书） |
| PUT | `/api/student/orders/{id}/book-type` | 改选（未缴费） |
| DELETE | `/api/student/orders/{id}` | 取消选书（未缴费） |
| POST | `/api/student/orders/{id}/pay` | 缴费时传入确认书种和金额，服务端复核后计价 |

## 四、与其他模块的衔接

- **依赖 B 模块**：只读 `textbook_selection`（`status = 1` 已通过的申请）生成征订明细。
- **涉及 D 模块的表**：C 模块需要联动 `textbook` 的库存字段（预占 / 释放 / 扣减）并写 `inventory_record` 流水。
  为了让 C 模块可以独立运行，这两个表的读写放在 C 自己的 Mapper 里（`OrderTextbookStockMapper`、`OrderInventoryRecordMapper`），
  不与 D 模块的教材维护、库存流水统计冲突；D 模块合并后如需统一入口，可再抽公共方法。

### 库存流水类型约定（重要）

建表脚本已定义：`2 新书发放出库`、`6 新书预占`、`7 新书预占释放`。
旧书的预占 / 释放 / 发放在建表脚本中没有对应类型，C 模块约定扩展：

| change_type | 含义 | before/after 口径 |
|---|---|---|
| 10 | 旧书预占 | 旧书可用量 `used_stock - used_locked_stock` |
| 11 | 旧书预占释放 | 同上 |
| 12 | 旧书发放出库 | `used_stock` |

D 模块做流水统计时需要一并识别 10 / 11 / 12（建表脚本 `inventory_record.change_type` 的注释建议同步补充）。
流水统一使用 `ref_type = 'ORDER_ITEM'`、`ref_id = order_item.id`。

## 五、演示账号

执行完 `14_`、`15_`、`16_` 三个脚本后（密码均为 `123456`）：

- 教务：`admin`
- 教师：`T2026001`、`T2026002`
- 学生：`S2024001` ~ `S2024006`（2024软件工程1班）、`S2024101` ~ `S2024104`（2024软件工程2班）、`S2024201` ~ `S2024204`（2024会计学1班）

## 六、第一阶段履约与选购约束

- 发布按明细预占；到货仍为整笔确认，`purchase_qty>0` 的明细未到货前不能标为已发放/完成，采购入库不重复增加发布预占。后续批次测算时扣除未结案明细尚未发出的到货。发放新书只消耗本明细发布预占或本明细已到货副本，旧书只消耗本明细旧书预占；完成批次只释放本明细未消耗的发布预占。流水类型仍为 1/2/6/7/10/11/12，不重复写。
- 批量发放任一项失败整批回滚并返回成功 0；单笔/批量共用同一事务实现。对账与实时校验见 `sql/18_inventory_check.sql`。
- 学生写操作仅限启用且绑定班级的 STUDENT，批次须征订中且 `deadline` 严格晚于服务器当前时间。写事务按批次共享锁→明细排他锁→领取记录排他锁，`READ_COMMITTED` 当前读；总名额≤`quantity`、旧书≤`use_old_qty`、新书≤`use_stock_qty+purchase_qty`。截止后历史只读、过期未关闭批次不在待选列表。
- 服务端十进制 `HALF_UP`：新书全价、旧书 50%，实缴金额由锁定记录的当前书种决定。`GET /api/student/orders/pending-summary` 返回可选明细及状态，`myOrders` 增加服务端报价与 `actionable` 供前端只读控制。
- 更完整的改动、红绿证据、复测命令及遗留风险见 [第一阶段回归记录](第一阶段回归记录.md)。

### 学生缴费确认

付款请求可携带 `bookType` 与 `amountDue`。现有页面会同时发送两项，服务器在事务内比对锁定的订单，报价变化时拒绝付款、要求重新确认。未携带这两项的旧客户端仍按锁内最新书种和价格快照结算。
