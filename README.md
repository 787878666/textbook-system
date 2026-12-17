# 高校教材选用与征订管理系统

> 课程项目：基于 Spring Boot + MyBatis + Vue3 的高校教材选用与征订管理系统（含旧书回收）
> 4 人小组协作，选题 14。

## 技术栈

- 后端：Spring Boot 3.3.5 + MyBatis + MySQL 8.0
- 前端：Vue3 + Vite + Element Plus + axios + vue-router
- 版本控制：Git + GitHub（main 分支 + feature 分支）

## 目录结构

```
Java-train-demo/
├─ sql/                     建表脚本（textbook_db，11 张表）
├─ docs/                    ER 关系图等文档
├─ textbook-server/         Spring Boot 后端（待创建）
└─ textbook-web/            Vue3 前端（待创建）
```

## 角色与流程

- 身份：学生 STUDENT / 教师 TEACHER / 教务管理员 ADMIN
- 主流程：教师申报选用 → 教务审核 → 生成征订批次（预占库存）→ 学生选新书/旧书并缴费 → 入库发放
- 旧书流程：学生交书 → 教务验收（对版 / 正版非盗版 / 成色达标）→ 合格按新书价 50% 回收入库 → 只供选旧书的学生
- 规则：新书只发选新书的同学、旧书只发选旧书的同学，两套库存分开记

## 数据库

- 库名：`textbook_db`，字符集 utf8mb4
- 建表脚本：`sql/14_textbook_selection.sql`（11 张表）
- 在 Navicat / MySQL 命令行中执行该脚本即可

## 四人分工

| 成员 | 模块 |
|---|---|
| A | 登录认证、sys_user / sys_class、前端脚手架与路由权限 |
| B | textbook_selection / selection_review（教师申报 + 教务审核） |
| C | order_batch / order_item / student_textbook（征订测算、学生选新/旧、缴费领书） |
| D | textbook / inventory_record / used_book_recycle（教材库存、旧书验收、流水统计） |

## 协作规范

1. `main` 分支保持随时可运行，不直接改；每人建自己的 `feature/xxx` 分支开发。
2. 提交信息格式：`feat(模块): 说明` / `fix(模块): 说明` / `docs: 说明`。
3. 合并前先拉取 `main` 并解决冲突，功能完成后合并回 `main`。
4. 不要提交 `target/`、`node_modules/`、`.idea/`、数据库密码等本地内容（见 `.gitignore`）。