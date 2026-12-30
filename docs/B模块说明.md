# B 模块说明（成员 B）

负责表：`textbook_selection` 教材选用申请表、`selection_review` 选用审核记录表。

对应功能：教师教材选用申报、教师个人申报统计、教务审核、审核历史、审核统计、单条审核与批量审核。

## 一、代码结构

后端（`textbook-server`）：

| 层 | 文件 |
|---|---|
| 实体 | `entity/TextbookSelection.java`、`entity/SelectionReview.java` |
| Mapper | `mapper/TextbookSelectionMapper.java`（申报分页、详情、统计、新增、重新提交、撤回、条件更新状态）、`mapper/SelectionReviewMapper.java`（审核写入与历史查询）、`mapper/SelectionReferenceMapper.java`（教师课程、在用教材选项） |
| Service | `service/TextbookSelectionService.java`（教师申报业务、统计、重复申报与归属校验）、`service/SelectionReviewService.java`（单条审核、批量审核、事务回滚、审核历史） |
| Controller | `controller/TeacherSelectionController.java`（`/api/teacher/selections`）、`controller/AdminSelectionController.java`（`/api/admin/selections`）、`controller/TeacherPortalController.java`（`/api/teacher/portal`） |
| 教师门户 | `service/TeacherPortalService.java`、`mapper/TeacherPortalMapper.java`：班级征订只读汇总、审核历史分页、教材反馈提交与查询 |
| DTO | `dto/SelectionDTO.java`、`dto/ReviewDTO.java`、`dto/BatchReviewDTO.java`、`dto/TextbookFeedbackDTO.java`、`dto/ChangePasswordDTO.java` |
| VO | `vo/SelectionVO.java`、`vo/ReviewVO.java`、`vo/CourseOptionVO.java`、`vo/TextbookOptionVO.java`、`vo/SelectionStatsVO.java`、`vo/BatchReviewResultVO.java`、`vo/TeacherCourseOverviewVO.java`、`vo/TeacherFulfillmentVO.java`、`vo/TeacherHistoryVO.java`、`vo/TextbookFeedbackVO.java` |

前端（`textbook-web`）：

- `src/views/teacher/SelectionManage.vue`：教师申报页面
  - 顶部显示本人全部、待审核、已通过、已驳回、已撤回数量，点击数字可直接按状态筛选
  - “我的授课课程”卡片展示课程编号、学院、学分、授课班级、班级人数、当前申报状态和选用教材
  - 可从课程卡片直接立即申报、编辑申报、重新申报；已通过课程可查看申报
  - 详情弹窗展示“提交申报 → 教务审核 → 审核结果”进度步骤条
  - 支持状态、课程学期下拉、关键字查询和分页
  - 新增申报、编辑待审核申报、驳回或撤回后重新提交、撤回、查看详情与审核意见
- `src/views/admin/SelectionReview.vue`：教务审核页面
  - 顶部显示全局审核统计
  - 支持状态、学期、关键字筛选和分页
  - 查看详情与审核历史
  - 单条通过/驳回
  - 勾选多条待审核申报后批量通过/驳回
- `src/views/teacher/Fulfillment.vue`：班级征订情况，只读查看本人已通过课程对应的批次、需求、已缴费新旧书人数、已领取和待补缺口
- `src/views/teacher/History.vue`：本人跨申报的审核历史，支持审核结果与关键字筛选
- `src/views/teacher/Feedback.vue`：选择教材、反馈类型并提交教材反馈，查看自己的处理状态和教务回复
- `src/views/teacher/Profile.vue`：查看个人资料，验证原密码后修改登录密码
- 路由与菜单：`src/router/index.js`、`src/layouts/MainLayout.vue`
- 请求封装：复用 A 模块的 `src/utils/request.js`，自动携带 JWT

数据库脚本：

- `sql/14_textbook_selection.sql`：创建基础表，并在 `textbook_selection` 上建立唯一索引 `uk_selection_course_class_sem(course_id, class_id, semester)`
- `sql/15_selection_demo_data.sql`：B 模块演示教师、班级、课程、教材数据，脚本可重复执行
- `sql/16_selection_unique_guard.sql`：旧库补唯一索引的升级脚本，可重复执行
- `sql/19_selection_teaching_fields.sql`：旧库补充教材性质、是否接受旧版、最晚用书日字段，可重复执行
- `sql/20_teacher_feedback.sql`：新增 `textbook_feedback` 教师教材反馈表

## 二、状态流转与业务规则

申报状态：

| 状态值 | 含义 | 可执行操作 |
|---|---|---|
| 0 | 待审核 | 教师编辑、教师撤回、教务通过、教务驳回、批量审核 |
| 1 | 已通过 | 只读；供 C 模块创建征订批次 |
| 2 | 已驳回 | 教师修改后重新提交；查看驳回意见 |
| 3 | 已撤回 | 教师可重新申报或保留记录 |

状态流转：

```text
新增申报 → 0 待审核
待审核 → 教务通过 → 1 已通过
待审核 → 教务驳回 → 2 已驳回
待审核 → 教师撤回 → 3 已撤回
已驳回 / 已撤回 → 教师修改重新提交 → 0 待审核
已通过 → 不允许修改、撤回或重新提交
```

核心规则：

1. 教师编号从 JWT 中的 `UserContext.getUserId()` 获取，不接受前端传入教师编号。
2. 教师分页、详情、统计、修改、撤回均限制为本人申报，越权返回 403。
3. 课程选项只返回当前教师且状态为正常的课程；教材选项只返回在用教材。
4. 申报学期必须与课程学期一致；课程已绑定授课班级时，申报班级必须与其一致。
5. 同一课程、班级、学期不能重复申报。Service 先检查，数据库唯一索引兜底并发重复；捕获 `DuplicateKeyException` 后返回明确提示。
6. 重新提交会更新 `submit_time` 并把状态改回 0，同时保留旧审核记录作为历史。
7. 只有待审核申报可以审核或撤回；驳回时审核意见不能为空。
8. 审核状态更新使用带 `status = 0` 条件的 SQL，避免两个管理员同时审核同一条记录。
9. 审核记录表采用一对多：一条申报可以经历驳回、重新提交、再次审核，因此 `selection_review` 保留多轮记录。
10. 教师申报需填写教材性质（1 必备、2 参考）、是否接受旧版（1 接受、0 不接受）和最晚用书日，便于后续征订与发放安排。

## 三、事务与统计设计

### 3.1 单条审核事务

`SelectionReviewService.review` 使用 `@Transactional(rollbackFor = Exception.class)`：

1. 检查申报存在。
2. 校验驳回意见。
3. 执行 `UPDATE textbook_selection SET status=? WHERE id=? AND status=0`。
4. 受影响行数为 0 时说明已审核或已撤回，直接报错。
5. 更新成功后向 `selection_review` 写入审核人、结果、意见和时间。

状态更新和审核历史写入在同一事务中，任何一步失败都会回滚。

### 3.2 批量审核事务

`SelectionReviewService.batchReview`：

1. 校验 id 列表非空且一次最多 100 条，自动去重。
2. 批量驳回必须填写审核意见。
3. 外层事务中逐条调用审核逻辑。
4. 任意一条不存在、已审核或已撤回，整批回滚，不产生“只审核一部分”的数据。

### 3.3 审核统计

`TextbookSelectionMapper.selectStats(teacherId)` 使用条件聚合一次返回 total、pending、approved、rejected、withdrawn：

```sql
SUM(CASE WHEN status = 0 THEN 1 ELSE 0 END) AS pending
```

- 教务调用时 `teacherId=null`，统计全部申报。
- 教师调用时传入当前登录教师 id，只统计本人申报。

## 四、接口一览

教师端（需 TEACHER）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/teacher/selections` | 分页查询本人申报，支持 status、semester、keyword |
| GET | `/api/teacher/selections/stats` | 本人申报状态统计 |
| GET | `/api/teacher/selections/overview/courses` | 本人授课课程概览，含班级、人数、学分和当前申报状态 |
| GET | `/api/teacher/selections/{id}` | 查看本人申报详情与最新审核意见 |
| POST | `/api/teacher/selections` | 新增选用申报 |
| PUT | `/api/teacher/selections/{id}` | 修改待审核申报，或驳回/撤回后重新提交 |
| PUT | `/api/teacher/selections/{id}/withdraw` | 撤回待审核申报 |
| GET | `/api/teacher/selections/options/courses` | 当前教师的授课课程选项 |
| GET | `/api/teacher/selections/options/textbooks` | 在用教材选项 |
| GET | `/api/teacher/portal/fulfillment` | 本人已通过课程的征订批次、缴费、领取与缺口只读汇总 |
| GET | `/api/teacher/portal/history` | 本人审核历史分页，支持 result、keyword |
| GET | `/api/teacher/portal/feedbacks` | 本人教材反馈分页 |
| POST | `/api/teacher/portal/feedbacks` | 提交教材反馈 |

班级下拉复用 A 模块 `GET /api/admin/classes/options`，登录用户均可访问。

个人中心复用 `GET /api/auth/me` 获取当前用户资料，并通过 `PUT /api/auth/password` 校验原密码后修改登录密码。

教务端（需 ADMIN）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/admin/selections` | 分页查询全部申报，支持状态、学期、关键字筛选 |
| GET | `/api/admin/selections/stats` | 全部申报状态统计 |
| GET | `/api/admin/selections/{id}` | 查看申报详情与最新审核信息 |
| GET | `/api/admin/selections/{id}/reviews` | 查看该申报的多轮审核历史 |
| POST | `/api/admin/selections/{id}/review` | 单条通过或驳回 |
| POST | `/api/admin/selections/batch-review` | 批量通过或驳回，整批事务回滚 |

## 五、前端交互说明

### 5.1 教师端

- 页面加载时并行查询课程、教材、班级选项、申报列表和个人统计。
- “我的授课课程”区域按当前教师返回课程卡片；未申报显示“立即申报”，待审核显示“编辑申报”，已驳回或已撤回显示“重新申报”，已通过显示“查看申报”。
- 课程概览标题显示“待处理 N 门”；已申报卡片展示教材性质、旧版要求和最晚用书日，已驳回卡片直接显示最新驳回意见。
- 新增或编辑时选择课程后自动带出学期和课程绑定班级，并根据班级人数给出预计人数初始值。
- 申报表单包含教材性质、是否接受旧版和最晚用书日；详情中同步展示这些信息和申报进度。
- 状态按钮可点击快捷筛选；新增、重新提交、撤回后刷新列表与统计。
- 课程卡片状态随新增、撤回、驳回或通过同步刷新；详情弹窗用步骤条展示申报进度。
- 已通过状态不显示编辑和撤回按钮。

### 5.2 教务端

- 顶部统计栏展示全部、待审核、已通过、已驳回、已撤回数量。
- 表格多选列只有待审核记录可勾选；工具栏显示已选数量，并提供“批量通过”“批量驳回”。
- 教材列与详情弹窗同步展示教材性质、旧版要求和最晚用书日，教务审核时可据此判断是否通过。
- 单条审核与批量审核共用相同的审核结果和意见校验；驳回时前端先校验非空，后端再次校验。
- 审核成功后清空选择，并同时刷新列表与统计栏。
- 审核意见列显示最新审核意见，详情弹窗可查看最近审核信息，审核记录弹窗按时间倒序展示历史。

### 5.3 教师门户

- 班级征订情况只读取 `textbook_selection` 中本人已通过的申报，并关联 `order_batch`、`order_item`、`student_textbook` 做汇总，不修改 C 模块数据。
- 历史记录从 `selection_review` 查询本人所有申报的多轮审核记录，按审核时间倒序排列。
- 教材反馈保存到独立表 `textbook_feedback`，教师只能查看自己提交的反馈；新反馈状态为待处理，教务回复后展示回复内容。
- 个人中心只展示当前登录用户资料；修改密码必须原密码校验通过，新密码使用 BCrypt 重新加密保存。

## 六、与其他模块的衔接

- **A 模块**：提供 JWT 登录、角色拦截、当前用户上下文、用户与班级选项。教师只能访问 `/api/teacher/**`，教务只能访问 `/api/admin/**`。
- **C 模块**：C 创建征订批次时只读取 `textbook_selection.status = 1` 且未被其他批次收录的已通过申报。B 不直接操作征订表。
- **D 模块**：D 维护 `textbook` 的启停状态；教材停用后，B 的教师教材选项不再返回该书，但历史申报仍可查询。
- **基础数据**：`course` 提供教师、学期、班级信息，`sys_class` 提供班级人数，B 通过只读查询进行选项展示和服务层校验。

## 七、演示步骤

数据库初始化：

1. 新库执行 `sql/14_textbook_selection.sql`。
2. 执行 `sql/15_selection_demo_data.sql`。
3. 旧库补唯一索引时执行 `sql/16_selection_unique_guard.sql`。
4. 旧库补充用书要求字段时执行 `sql/19_selection_teaching_fields.sql`。
5. 使用教师教材反馈前执行 `sql/20_teacher_feedback.sql`。

演示账号：

- 教务管理员：`admin / 123456`
- 教师：`T2026001 / 123456`
- 教师：`T2026002 / 123456`

教师端流程：

1. 使用 `T2026001` 登录，进入“教材选用申报”。
2. 查看个人统计，点击“新增申报”，选择课程、教材和班级，填写预计人数及理由后提交。
3. 列表中新增记录状态为“待审核”，统计栏待审核数量加一。
4. 对待审核记录可编辑或撤回；撤回后状态为“已撤回”，可重新提交。
5. 退出后使用管理员账号审核驳回，再回到教师账号查看驳回意见并修改重新提交。

教务端流程：

1. 使用 `admin` 登录，进入“教材选用审核”。
2. 按状态、学期或关键字查询，查看详情与审核历史。
3. 对待审核记录点击“审核”，选择通过/驳回并填写意见。
4. 勾选多条待审核记录，点击“批量通过”或“批量驳回”，确认后列表和统计同步更新。
5. 已通过申报不可再次审核；批量中包含已审核记录时整批失败且不修改任何数据。

## 八、测试与验证

测试报告中的 B 模块用例见 [测试报告](测试报告.md)：

- B-01 教师新增申报成功，状态待审核
- B-02 同课程/班级/学期重复申报返回 400
- B-03 其他教师查看或撤回申报返回 403
- B-04 撤回后重新提交，状态 0 → 3 → 0
- B-05 驳回不填写意见返回 400
- B-06 审核通过，状态变为 1 并写入审核记录
- B-07 已审核申报再次审核返回 400
- B-08 批量审核包含已审核记录时整批回滚
- B-09 教务统计与教师个人统计数量一致

补充验证：

- 数据库唯一索引升级脚本可重复执行且不报错。
- 教师个人统计按当前登录教师隔离，另一教师查询统计不包含前者数据。
- 批量审核对重复 id 自动去重。
- 前端构建通过；审核页统计栏、单条审核、批量审核及教师快捷筛选均已通过浏览器检查。
- 教师课程概览按教师隔离，新增、撤回、通过后卡片状态能同步更新；卡片快捷申报和进度步骤条已通过浏览器检查。
- 教材性质、旧版要求、最晚用书日已从数据库贯通到课程卡片、申报详情和重新申报回填；升级脚本可重复执行。
- 教师个人中心改密、班级征订汇总、审核历史筛选和教材反馈提交/查询均已通过接口与浏览器测试。
- 当前后端 Maven 打包与前端 `npm run build` 均通过。
- 已有旧库先用 `sql/19_selection_teaching_fields.sql` 补齐结构。新演示库仅在插入演示申报时设置教学要求。`sql/20_phase1_demo_selfcheck.sql` 只读核对演示名单、教师课程、班级人数、教材版次和申报样例。已有库中教师自定义值与样例不同需要核实，不能据此覆盖。
- 口径说明：班级表 `student_count` 是计划人数，`sys_user` 已启用学生是实际在册账号，`textbook_selection.student_count` 是教师申报预计用书人数，三者不能混用。`accept_old_edition=0` 只表示不接受旧版次，不等于禁止同版次二手教材；C 模块的旧书供给不因该字段被禁用。
