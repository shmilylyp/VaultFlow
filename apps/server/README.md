# notes-server（Spring Boot 3 同步网关）

Java 21 + Spring Boot 3.3 + MyBatis-Plus + H2(开发) / MySQL(生产)。

## 启动

```bash
mvn spring-boot:run
# 或
java -jar target/notes-server-0.1.0.jar
```

默认端口 8080，H2 内存库自动执行 `db/schema.sql`。生产用 `application-local.yml` 覆盖数据源与 `JWT_SECRET`。

## 接口（第 1 周）
- `POST /api/auth/register` 注册
- `POST /api/auth/login` 登录，返回 JWT
- `GET/POST/PUT/DELETE /api/notes` 笔记 CRUD（需 Bearer Token）

## 后续
第 3 周：`SyncStorageAdapter` + S3/GitHub 同步；第 6 周：AI 适配器；第 11 周：MCP Server。
