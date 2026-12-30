# 高校教材选用与征订管理系统

> 课程项目：基于 Spring Boot + MyBatis + Vue3 的高校教材选用与征订管理系统（含旧书回收）
> 4 人小组协作，选题 14。

## 技术栈

- 后端：Spring Boot 3.3.5 + MyBatis + MySQL 8.0
- 前端：Vue3 + Vite + Element Plus + axios + vue-router
- 版本控制：Git + GitHub（main 分支 + feature 分支）

## 文档目录

- 需求分析与系统设计：[docs/需求分析与系统设计.md](docs/需求分析与系统设计.md)
- 用例图：[docs/usecase_diagram.html](docs/usecase_diagram.html)（图片：[usecase_diagram.png](docs/usecase_diagram.png)）
- 功能结构图：[docs/function_structure.html](docs/function_structure.html)（图片：[function_structure.png](docs/function_structure.png)）
- ER 图：[docs/er_diagram.html](docs/er_diagram.html)（图片：[er_diagram.png](docs/er_diagram.png)）
- 模块说明：[A 模块](docs/A模块说明.md)｜[B 模块](docs/B模块说明.md)｜[C 模块](docs/C模块说明.md)｜[D 模块](docs/D模块说明.md)
- 测试报告：[docs/测试报告.md](docs/测试报告.md)
- 第二阶段回归记录：[docs/第二阶段回归记录.md](docs/第二阶段回归记录.md)
- 部署与操作手册：[docs/部署与操作手册.md](docs/部署与操作手册.md)

## 目录结构

```
textbook-system/
├─ sql/                     11 张基础表，D 模块升级后共 13 张
├─ docs/                    ER 关系图等文档
├─ textbook-server/         Spring Boot 后端（JDK 21）
└─ textbook-web/            Vue3 前端
```

## 角色与流程

- 身份：学生 STUDENT / 教师 TEACHER / 教务管理员 ADMIN
- 主流程：教师申报选用 → 教务审核 → 生成征订批次（预占库存）→ 学生选新书/旧书并缴费 → 入库发放
- 旧书流程：学生交书 → 教务验收（对版 / 正版非盗版 / 成色达标）→ 合格按新书价 50% 回收入库 → 只供选旧书的学生
- 规则：新书只发选新书的同学、旧书只发选旧书的同学，两套库存分开记

## 数据库

- 库名：`textbook_db`，字符集 utf8mb4
- 新库执行 `sql/14_textbook_selection.sql`（已包含 B 的教材性质、旧版要求和最晚用书日字段）；需要演示数据时依次执行 `15`、`16_selection_unique_guard`、`16_order_demo_data`。
- 使用 D 模块前在同一库执行 [17_inventory_recycle.sql](sql/17_inventory_recycle.sql)。该脚本可重复执行，保留原数据。
- **已有库先备份，暂停写入，核对目标库及已执行的脚本。** 19、20 号各有两个文件，按文件名区分。不要按编号批量重跑。
- [19_selection_teaching_fields.sql](sql/19_selection_teaching_fields.sql) 补充教学字段。**选中目标库后**运行 [19_order_item_chosen_count.sql](sql/19_order_item_chosen_count.sql)，补齐并核对选书总人数和旧书人数。若旧版应用在计数列建好后仍写入过选书记录，也应执行本脚本并检查末尾的对账查询。新版 14 全新建库可跳过。
- 使用教师反馈须执行 [20_teacher_feedback.sql](sql/20_teacher_feedback.sql)。同号的 [20_phase1_demo_selfcheck.sql](sql/20_phase1_demo_selfcheck.sql) 仅用于演示库只读自检。
- 接着核对 [21 号采购与名单](sql/21_phase2_flow.sql) 和 [22 号校园书市](sql/22_campus_market.sql)。旧批次仍按整笔到货履约，新批次按实际支付份额结算。回收查询和预约到期任务也会读取 22 号表。
- 16 号演示数据脚本只用于演示库初始化，新建申报时写入示例要求，不覆盖已有教师设置。只读检查见 [库存对账](sql/18_inventory_check.sql) 和 [演示名单与版本自检](sql/20_phase1_demo_selfcheck.sql)。`18` 已兼容两套流程，但只做诊断，不自动修复旧数据。不要在真实日常库运行演示或测试脚本。

## 第一阶段主流程与回归验证

- 发布按明细预占，确认到货仍为整笔入库；采购未到不会因提前发出已有现货而关闭到货入口，未到货明细不能标记完成。零采购不产生采购入库流水。
- 发放只消费本明细剩余预占，超过发布预占的部分只能来自本明细已到货的采购副本，不占用其他班级批次的锁定；完成批次只释放本明细未消耗的发布预占。批量发放任一项失败整批回滚并显示成功 0。
- 学生选书、改选、取消、缴费统一校验身份、班级、批次和截止时间；截止后历史记录只读。并发写采用数据库行锁和当前读，旧书名额不超卖，付款金额按服务端十进制 HALF_UP 计算。
- 回收申请编辑保留原有教材行的报价和版本快照，只有新增行按当前报价；页面若发现服务端合计与提交前预计不同会明确提示。
- 演示名单把班级计划人数、实际在册启用学生、教师申报预计用书人数分开核对；“不接受旧版”只限制旧版次，不禁止同版次二手教材。

实施与复测命令、测试结果见 [第一阶段回归记录](docs/第一阶段回归记录.md)。

## 第二阶段：完整购书交付、教师工作台与采购分次验收

- **教务**：开课维护与 CSV 导入预览、首次名单快照与转班/补录例外留痕；学生需求受理与增补；教师新增/换版审核；按已付新旧份额冻结结算；供应商采购单、同教材版次交期合单、多班来源、分次收货、拒收/欠交/取消余量与模拟退款；领书时段。
- **教师**：仅本人课程进度（应确认/已确认/已付/自备/未付/未响应、到货/缺口/已领），不返回个人金额；提醒催办、版本问题答复、复用书单、教材新增及换版申请。
- **学生**：原 `/student/textbooks` 整合按学期课程卡片（版次、用书日、新旧价与名额）、服务端金额逐行确认、失败重试、自备、旧书候补、领书预约与进度；“我的需求”统一需求单；站内消息已读。
- **兼容**：新建批次走 `flow_mode=1` 的分次履约与来源归属预占；旧批次仍走第一阶段整笔到货，不允许两路重复收货。

新批次先发布，再按实付份额截止结算。新流程发书需等到截止，未到齐时可以逐笔发放。补订按指定教材单独分配。已有数据库升级前先备份并核对 19、21 号脚本，避免重跑初始化数据。

[第二阶段回归记录](docs/第二阶段回归记录.md) 包含接口和复测步骤。本轮返修后，后端 88 项、前端 59 项全部通过。

## 第三阶段 · 校园二手书市

- 学生从「我的教材」按 ISBN 查同版二手，或打开「校园二手书市」管理个人书架。普通与增补订单领取后按册带入，自购教材可手填。上架、回收都须选定实物。
- 同学预约后锁价 24 小时，交付前任一方可取消。卖家确认交付后由买家确认收到，系统只记录面交结果。个人交易不影响学校订单、收支、库存和预占。
- 教务在「书市异常处理」处理举报和交易争议，记录原因后恢复或下架。见[操作与回归记录](docs/第三阶段回归记录.md)。

## 四人分工

| 成员 | 模块 |
|---|---|
| A | 登录认证、sys_user / sys_class、前端脚手架与路由权限 |
| B | textbook_selection / selection_review（教师申报 + 教务审核） |
| C | order_batch / order_item / student_textbook（征订测算、学生选新/旧、缴费领书） |
| D | textbook / inventory_record / recycle_order / recycle_order_item / used_book_recycle（教材库存、旧书验收、流水统计） |

## D 模块 · 教材库存与旧书回收

教务通过「教材与库存管理」「旧书回收管理」「库存流水管理」维护书目、验收、登记模拟付款和查账。学生通过「我的旧书回收」提交多种教材、修改或撤销待验收申请、查询到账记录。

详见 [D 模块说明](docs/D模块说明.md)。旧整笔批次采购入库沿用「确认到货」，由 `InventoryService.confirmArrival` 在一个事务内确认；第二阶段新批次只能从采购与验收页按收货单分次登记，仅合格数入库并按来源锁定，旧入口会拒绝以免重复入账。

## B 模块：教材选用申报与教务审核

### 功能范围

- 教师端：查看个人申报统计和“我的授课课程”待办卡片，可从课程卡片快捷新增、编辑或重新申报；申报时填写教材性质（必备/参考）、是否接受旧版和最晚用书日；另提供班级征订情况、审核历史记录、教材反馈和个人中心（资料查看、修改密码）。
- 教务端：查看全部/待审核/通过/驳回/撤回数量统计，按状态/学期/关键字筛选全部申报、查看申报详情、单条或批量通过/驳回、查看每条申报的历史审核记录。
- 数据规则：教师只能操作自己的申报；同一课程、班级、学期不可重复申报，数据库唯一索引兜底防并发重复；只有待审核记录可以审核或撤回；驳回必须填写意见。
- 审核事务：更新申报状态和写入审核记录在同一个事务内，并通过“仅当状态为待审核才更新”的条件防止重复审核。

### 演示数据与账号

在已执行 `sql/14_textbook_selection.sql` 的前提下，再执行：

```sql
source sql/15_selection_demo_data.sql;
```

如果 `textbook_db` 是升级前已经建好的旧库，再执行一次补索引脚本（可重复执行）：

```sql
source sql/16_selection_unique_guard.sql;
source sql/19_selection_teaching_fields.sql;
source sql/20_teacher_feedback.sql;
```

演示账号：

| 角色 | 账号 | 密码 |
|---|---|---|
| 教务管理员 | `admin` | `123456` |
| 教师（计算机学院） | `T2026001` | `123456` |
| 教师（经济管理学院） | `T2026002` | `123456` |

### B 模块接口

- 教师端 `/api/teacher/selections`
  - `GET` 分页查询本人申报，`GET /{id}` 详情
  - `GET /stats` 本人全部/待审核/通过/驳回/撤回数量统计
  - `GET /overview/courses` 我的授课课程概览（班级、人数、学分、当前申报状态及教材）
  - `POST` 新增申报，`PUT /{id}` 修改并重新提交，`PUT /{id}/withdraw` 撤回
  - `GET /options/courses` 本人课程，`GET /options/textbooks` 在用教材
- 教师门户 `/api/teacher/portal`
  - `GET /fulfillment` 本人已通过课程的征订批次、缴费、领取和缺口只读汇总
  - `GET /history` 本人跨申报的审核历史分页，支持结果和关键字筛选
  - `GET /feedbacks` 本人教材反馈分页，`POST /feedbacks` 提交教材反馈
- 个人中心：`GET /api/auth/me` 查看本人资料，`PUT /api/auth/password` 验证原密码后修改登录密码
- 教务端 `/api/admin/selections`
  - `GET` 分页查询全部申报，`GET /{id}` 详情
  - `GET /stats` 全部/待审核/通过/驳回/撤回数量统计
  - `GET /{id}/reviews` 审核历史，`POST /{id}/review` 单条审核
  - `POST /batch-review` 批量审核，事务内全部成功或全部回滚

详见 [B 模块说明](docs/B模块说明.md)。

## 协作规范

1. `main` 分支保持随时可运行，不直接改；每人建自己的 `feature/xxx` 分支开发。
2. 提交信息格式：`feat(模块): 说明` / `fix(模块): 说明` / `docs: 说明`。
3. 合并前先拉取 `main` 并解决冲突，功能完成后合并回 `main`。
4. 不要提交 `target/`、`node_modules/`、`.idea/`、数据库密码等本地内容（见 `.gitignore`）。

## 启动方式（成员 A 已搭建）

### 1. 数据库
用 Navicat 或命令行按上方「数据库」步骤初始化并升级 `textbook_db`。默认连接 `localhost:3306`、用户 `root`、空密码；
如果本机 MySQL 有密码，启动后端前设置环境变量：

```powershell
$env:DB_PASSWORD = "你的MySQL密码"
```

### 2. 后端 textbook-server（端口 8080）
```powershell
cd textbook-server
mvn spring-boot:run
# 或已打包时：java -jar target/textbook-server-1.0.0.jar
```
首次启动会自动创建默认教务管理员账号：`admin / 123456`（密码 BCrypt 加密存储）。

### 3. 前端 textbook-web（端口 5173）
```powershell
cd textbook-web
npm install
npm run dev
```
浏览器打开 `http://localhost:5173`，Vite 已配置把 `/api` 代理到 `http://localhost:8080`。

### A 模块接口与权限
- `POST /api/auth/login` 登录，`GET /api/auth/me` 当前用户，`POST /api/auth/logout` 退出
- `/api/admin/**` 仅 ADMIN（教务管理员）：用户管理、班级管理
- `/api/teacher/**` 仅 TEACHER、`/api/student/**` 仅 STUDENT，供后续成员追加 Controller
- 登录后请求头携带 `Authorization: Bearer <token>`，token 有效期 7 天
