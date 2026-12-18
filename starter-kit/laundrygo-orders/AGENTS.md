# AGENTS.md – Quy ước dự án LaundryGo Orders

## 1. Kiến trúc & Cấu trúc thư mục
- **Backend**: Spring Boot 3.3.5 (Java 17), Gradle, Spring Data JPA + MySQL (`laundrygo_db`).
  - `controller/`: REST endpoints (`/api/...`), chỉ parse/validate request cơ bản và gọi Service.
  - `service/`: Chứa toàn bộ business logic, transaction (`@Transactional`), và kiểm tra quy tắc nghiệp vụ.
  - `repository/`: Spring Data JPA repositories, không hardcode dữ liệu.
  - `model/`: JPA Entities (`Customer`, `ServiceType`, `LaundryOrder`, `RescheduleLog`) và Enums (`OrderStatus`, `ServiceCode`, `PaymentMethod`).
  - `dto/`: Request/Response DTOs.
  - `exception/`: `ApiException` và `GlobalExceptionHandler` trả JSON `{ "error": "..." }` với HTTP status chuẩn.
- **Frontend**: React 18 + Vite (`frontend/src/`).
  - `api/ordersApi.js`: Gọi `/api/**` thông qua Vite proxy, ném `Error(data.error)` khi `!res.ok`.
  - `App.jsx`: Giao diện quản lý đơn, bộ lọc, thao tác (Giặt xong, Dời lịch, Lịch sử, Lấy đồ), và báo cáo khách hàng.
- **Database**: `database/init.sql` chứa schema và dữ liệu mẫu ban đầu.

## 2. Quy ước Coding
- **Không hardcode**: Mọi ID, giá/kg, sức chứa ngày, ngày hệ thống (`laundrygo.today`), điểm thưởng đều đọc từ DB hoặc cấu hình (`LAUNDRYGO_TODAY`).
- **Xử lý lỗi HTTP chuẩn**:
  - `400 Bad Request`: Tham số sai định dạng, enum không hợp lệ, ngày không hợp lệ, dữ liệu đầu vào vi phạm ràng buộc tĩnh (VD: `movedDays > 5`, `from > to`).
  - `404 Not Found`: Không tìm thấy đơn hàng, khách hàng hoặc loại dịch vụ.
  - `409 Conflict`: Vi phạm trạng thái nghiệp vụ hoặc ràng buộc động (VD: đánh dấu `READY` trước `washDate`, dời lịch đơn không phải `RECEIVED`, quá 2 lần dời, vượt sức chứa máy, lấy đơn chưa `READY`).
- **Transaction**: Các thao tác cập nhật nhiều bảng (dời lịch + ghi `reschedule_logs`, lấy đồ + cộng điểm `customers`) phải bọc trong `@Transactional`.

## 3. Quy ước Kiểm thử
- Mọi tính năng mới/sửa đổi phải được kiểm chứng bằng cách chạy thực tế:
  - Backend khởi động qua `./gradlew bootRun` (hoặc `gradlew.bat bootRun`).
  - Frontend build qua `npm run build`.
  - Kiểm thử API cả trường hợp thành công (200/201) và thất bại (400/404/409).
  - Đối chiếu dữ liệu thực tế trong MySQL (`laundrygo_db`).

## 4. Quy ước Bảo mật & Git
- Không commit `.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/`.
- Không sửa `sample-agent.diff`.
- Luôn dùng parameterized queries (JPA/JPQL), không nối chuỗi SQL.
