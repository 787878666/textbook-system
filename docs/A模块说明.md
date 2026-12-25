# A 模块说明（成员 A）

负责表：`sys_user` 用户表、`sys_class` 班级表。
对应功能：项目初始化、登录认证、JWT 鉴权、用户管理、班级管理、前端脚手架与路由权限。

## 一、代码结构

后端（`textbook-server`）：

| 层 | 文件 |
|---|---|
| 实体 | `entity/SysUser.java`、`entity/SysClass.java` |
| Mapper | `mapper/SysUserMapper.java`、`mapper/SysClassMapper.java` |
| Service | `service/AuthService.java`、`service/SysUserService.java`、`service/SysClassService.java` |
| Controller | `controller/AuthController.java`（`/api/auth`）、`controller/AdminUserController.java`（`/api/admin/users`）、`controller/AdminClassController.java`（`/api/admin/classes`） |
| 认证与权限 | `auth/JwtUtil.java`、`auth/LoginInterceptor.java`、`auth/LoginUser.java`、`auth/UserContext.java` |
| 配置与公共 | `config/WebConfig.java`、`config/PasswordConfig.java`、`common/Result.java`、`common/PageResult.java`、`common/BizException.java`、`common/GlobalExceptionHandler.java`、`init/DataInitializer.java` |
| DTO / VO | `dto/LoginDTO.java`、`dto/UserDTO.java`、`dto/PasswordDTO.java`、`dto/ClassDTO.java`、`vo/LoginVO.java`、`vo/UserVO.java` |

前端（`textbook-web`）：

- `src/utils/request.js`：Axios 拦截器，自动携带 `Authorization: Bearer <token>`，401 时清理登录态并跳转登录页
- `src/utils/auth.js`：角色名称、角色标签、登录后默认首页
- `src/stores/user.js`：保存 Token 与当前用户信息
- `src/router/index.js`：路由配置与全局前置守卫，根据 `meta.roles` 校验角色
- `src/layouts/MainLayout.vue`：后台整体布局与按角色显示的菜单
- `src/views/Login.vue`、`Home.vue`、`Forbidden.vue`
- `src/views/admin/UserManage.vue`：用户分页、新增、编辑、重置密码
- `src/views/admin/ClassManage.vue`：班级新增、修改、删除

## 二、登录认证与权限流程

1. 用户提交账号密码到 `POST /api/auth/login`，后端用 BCrypt 校验密码。
2. 校验通过后签发 JWT（HS256，默认有效期 7 天），返回 Token、用户 ID、角色和姓名。
3. 后续请求在请求头携带 `Authorization: Bearer <token>`，`LoginInterceptor` 解析 Token 并写入 `UserContext`。
4. 拦截器按路径校验角色：
   - `/api/admin/**` 仅 `ADMIN`（`/api/admin/classes/options` 登录即可访问，供教师申报下拉使用）
   - `/api/teacher/**` 仅 `TEACHER`
   - `/api/student/**` 仅 `STUDENT`
   - 未登录返回 HTTP 401，已登录但角色不符返回 HTTP 403
5. 首次启动时 `DataInitializer` 自动检查并创建默认管理员 `admin / 123456`（BCrypt 加密存储）。

## 三、接口一览

认证接口：

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/auth/login` | 账号密码登录，返回 Token 和用户信息 |
| GET | `/api/auth/me` | 获取当前登录用户 |
| POST | `/api/auth/logout` | 退出登录（前端清理 Token） |

用户管理（ADMIN）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/admin/users` | 用户分页查询，支持关键字、角色、状态筛选 |
| POST | `/api/admin/users` | 新增用户（学生必须选择班级） |
| PUT | `/api/admin/users/{id}` | 修改用户信息 |
| PUT | `/api/admin/users/{id}/password` | 重置用户密码 |

班级管理（ADMIN）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/admin/classes` | 班级分页查询 |
| POST | `/api/admin/classes` | 新增班级 |
| PUT | `/api/admin/classes/{id}` | 修改班级 |
| DELETE | `/api/admin/classes/{id}` | 删除班级 |
| GET | `/api/admin/classes/options` | 班级下拉选项（登录用户可访问） |

## 四、业务校验规则

- 账号/用户名不能重复；学生必须绑定班级，教师记录所属院系，教务不绑定班级。
- 不能禁用当前正在登录的管理员账号。
- 班级编号不能重复；班级下仍有学生时不能删除。
- 分页参数设置上限，避免一次查询过大。
- 密码使用 BCrypt 加密，数据库不保存明文密码。

## 五、验证情况

- 后端 `mvn package` 通过，前端 `npm run build` 通过。
- 实测覆盖：错误密码 400、未登录 401、学生访问管理员接口 403、重复学号/班级编号 400、学生未选班级 400、删除有学生的班级被拒、重置密码后新密码可登录、分页及班级名称展示正常。
- 默认管理员由启动初始化创建；本地演示账号密码均为 `123456`。