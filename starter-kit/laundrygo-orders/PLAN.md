# PLAN.md – Kế hoạch triển khai & Kiểm chứng

## Bước 1: Chuẩn bị tài liệu & Cơ sở dữ liệu
- Tạo `AGENTS.md`, `SPEC.md`, `PLAN.md`.
- Cập nhật `database/init.sql`: thêm cột `payment_method`, `lost_weight_kg`, `compensation_amount` vào `laundry_orders` và tạo bảng `reschedule_logs`.
- Kiểm chứng: Đọc lại file SQL đảm bảo tương thích với JPA Entities và dữ liệu mẫu cũ.

## Bước 2: Triển khai Backend (Spring Boot)
- Tạo Enum `PaymentMethod` (`CASH`, `CARD`).
- Cập nhật `LaundryOrder` thêm `paymentMethod`, `lostWeightKg`, `compensationAmount`.
- Tạo Entity `RescheduleLog` và `RescheduleLogRepository`.
- Tạo DTOs: `RescheduleOrderRequest`, `PickupOrderRequest`, `CustomerReportRow`.
- Cập nhật `LaundryOrderRepository` thêm query báo cáo theo khoảng `pickedUpDate`.
- Cập nhật `OrderService`:
  - Sửa `listOrders` (validate `status`, `serviceType`, `washDate` trả HTTP 400).
  - Thêm `getOrderDetail(id)`.
  - Thêm `markReady(id)` (kiểm tra `RECEIVED`, `washDate <= today`, đặt `pickupDeadline = today + 2`).
  - Thêm `rescheduleOrder(id, newWashDate)` (kiểm tra `RECEIVED`, `washDate > today`, `1 <= movedDays <= 5`, `rescheduleCount < 2`, sức chứa, tính phí 6000/9000, lưu `reschedule_logs`).
  - Thêm `pickupOrder(id, request)` (kiểm tra `READY`, `CASH/CARD`, phí lưu kho chạm trần `washFee`, điểm thưởng khi đúng hạn, xử lý thất lạc một phần).
  - Thêm `getCustomerReport(from, to)`.
- Cập nhật `OrderController` và tạo `ReportController`.
- Kiểm chứng: Compile & chạy `./gradlew test` / `bootRun`.

## Bước 3: Triển khai Frontend (React + Vite)
- Cập nhật `frontend/src/api/ordersApi.js`: thêm `serviceType` vào `fetchOrders`, thêm `fetchOrderDetail`, `markOrderReady`, `rescheduleOrder`, `pickupOrder`, `fetchCustomerReport`.
- Cập nhật `frontend/src/App.jsx` & `styles.css`:
  - Bộ lọc kết hợp: Dịch vụ, Trạng thái, Ngày giặt.
  - Cột thao tác trên từng đơn: nút `Giặt xong` (cho `RECEIVED`), nút `Dời lịch` + `Lịch sử` (cho `RECEIVED` / đã dời), nút `Khách lấy đồ` (cho `READY`, chọn `CASH`/`CARD` và tùy chọn kg thất lạc).
  - Khu vực Báo cáo theo khách hàng với bộ lọc `from` / `to`.
  - Banner thông báo thành công / lỗi rõ ràng.
- Kiểm chứng: Chạy `npm run build` không lỗi.

## Bước 4: Phản biện `sample-agent.diff` & Kiểm thử thực tế
- Đọc kỹ `sample-agent.diff`, xác định 3 lỗi nghiệp vụ và ghi vào mục 5 `submission.md`.
- Khởi động MySQL, Backend, Frontend; chạy curl/API tests cho toàn bộ ca thành công & lỗi của 4.1, 4.2, 4.3.
- Kiểm tra dữ liệu thực tế trong MySQL.

## Bước 5: Git & Bàn giao
- Tạo ít nhất 3 commit theo tiến độ, không commit file bị ignore.
- Hoàn thiện `submission.md` với bằng chứng chạy thật.
