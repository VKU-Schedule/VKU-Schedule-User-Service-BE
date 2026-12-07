# VKU Schedule – User Service

Spring Boot 3.5 / Java 21. Port `8081`. MySQL cho người dùng, admin, danh mục môn và thời khoá biểu;
Meilisearch cho tìm môn (trước đây là Search Service riêng, nay nằm trong service này).

Mọi request đi qua API Gateway: gateway kiểm JWT, phân quyền theo path rồi gắn `X-User-Id` / `X-User-Role`.

## Endpoint

| Path | Mô tả |
|---|---|
| `POST /api/auth/login`, `POST /api/admin/auth/login` | Đăng nhập, trả JWT RS256 |
| `/api/student/**` | Lịch đã lưu của sinh viên (theo `X-User-Id`) |
| `/api/admin/**` | Quản trị; `POST /api/admin/schedules/import`, `POST /api/admin/courses/import` nhận Excel |
| `GET /api/courses/search?query=` | Tìm môn trên `courseName`, `subtopic` và bản không dấu (`lap trinh` ra `Lập trình`) |
| `GET /api/courses/search/by-name?courseName=` | Chỉ tìm trên `courseName` |
| `GET /api/courses/search/by-subtopic?subtopic=` | Chỉ tìm trên `subtopic` |
| `/.well-known/jwks.json` | Public key cho gateway (nội bộ với Spring gateway local) |
| `/.well-known/openid-configuration` | OpenID discovery (`issuer`, `jwks_uri`, RS256) cho JWT authorizer của AWS API Gateway |

Tìm môn trả mảng JSON tối đa 100 phần tử `{id, courseName, subtopic, searchText}`. Chỉ có GET: index
Meilisearch `courses` được nạp lại trong tiến trình khi admin import danh mục môn (xoá hết rồi thêm theo
lô 1000, sau khi MySQL commit). Meilisearch lỗi thì import vẫn thành công, chỉ ghi log cảnh báo.
Các route ghi cũ của Search Service (`/api/courses/index`, `/all`, `/clear`) không còn.

## Cấu hình

Không commit `application.yml`; xem `src/main/resources/application-example.yml`. Trong docker compose
mọi thứ đến từ biến môi trường:

| Biến | Thuộc tính | Mặc định |
|---|---|---|
| `SPRING_DATASOURCE_*` | `spring.datasource.*` | |
| `JWT_PRIVATE_KEY` | | tự sinh lúc khởi động khi để trống |
| `JWT_ISSUER` | | `vku-user-service` (claim `iss`, và `issuer` trong discovery). Trên AWS: `https://scheduler-api.graduation.io.vn` (URL công khai) |
| `JWT_AUDIENCE` | | `vku-smart-scheduler` |
| `JWT_TTL` | | `PT8H` |
| `JWT_JWKS_URI` | | `${JWT_ISSUER}/.well-known/jwks.json` (giá trị `jwks_uri` trong discovery) |
| `SCHEDULER_SERVICE_URL` | `scheduler.service.url` | trống = bỏ qua đồng bộ lớp sang Scheduling Service |
| `MEILI_URL` | `meili.url` | `http://localhost:7700` |
| `MEILI_MASTER_KEY` | `meili.master-key` | trống (gửi `Authorization: Bearer <key>` khi có) |
| `MEILI_INIT_ENABLED` | `meili.init.enabled` | `true`: tạo index `courses` + searchableAttributes lúc khởi động, thử lại khi Meilisearch chưa sẵn sàng |

## JWT trên AWS (API Gateway HTTP API + JWT authorizer)

Token mang `iss`, `aud`, `sub`, `role`, `scope` (= `role`: `ADMIN` / `STUDENT`), `email` (sinh viên).
Authorizer của AWS đọc `{JWT_ISSUER}/.well-known/openid-configuration` (API mở công khai route này và chuyển
xuống User Service) để lấy `jwks_uri`, rồi kiểm role theo route bằng `authorization_scopes` so với claim
`scope`. Vì vậy trên AWS đặt `JWT_ISSUER=https://scheduler-api.graduation.io.vn` (đúng issuer của authorizer,
audience `vku-smart-scheduler`). Spring gateway local bỏ qua `scope` và giữ issuer mặc định.

## Chạy và test

```bash
./mvnw spring-boot:run
# Không cần Java local; bỏ contextLoads vì cần MySQL
docker run --rm -v "$PWD":/build -v vku-m2:/root/.m2 -w /build maven:3.9-eclipse-temurin-21 \
  mvn -B test -Dtest='!UserServiceApplicationTests' -Dsurefire.failIfNoSpecifiedTests=false
```
