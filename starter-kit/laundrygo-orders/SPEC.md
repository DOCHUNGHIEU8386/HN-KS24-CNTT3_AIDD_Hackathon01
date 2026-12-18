# SPEC.md – Đặc tả nghiệp vụ LaundryGo Orders (Đề 12)

## 0. Tham số hệ thống & Dữ liệu nền
- Ngày hệ thống (`TODAY`): Lấy từ cấu hình `laundrygo.today` (`LAUNDRYGO_TODAY`, mặc định `2026-12-22`).
- Bảng `service_types`: Lưu `code` (`WASH_FOLD`, `DRY_CLEAN`, `BEDDING`), `price_per_kg`, `daily_capacity_kg`.
- Bảng `customers`: Lưu `id`, `name`, `points`.
- Bảng `laundry_orders`: Lưu thông tin đơn giặt, trạng thái (`RECEIVED`, `READY`, `PICKED_UP`, `CANCELLED`), `reschedule_count`, `reschedule_fee`, `pickup_deadline`, `storage_fee`, `points_earned`, `picked_up_date`, `payment_method`, `lost_weight_kg`, `compensation_amount`.

---

## 1. Mục 4.1 – Lọc đơn hàng & Đánh dấu giặt xong

### 1.1. Lọc đơn (`GET /api/orders`)
- Tham số tùy chọn: `status`, `serviceType`, `washDate`. Hỗ trợ kết hợp nhiều bộ lọc (AND).
- Validate đầu vào:
  - `status` không rỗng nhưng không thuộc `OrderStatus` → **HTTP 400**.
  - `serviceType` không rỗng nhưng không thuộc `ServiceCode` → **HTTP 400**.
  - `washDate` không rỗng nhưng sai định dạng `YYYY-MM-DD` hoặc ngày không tồn tại (VD: `2026-02-30`) → **HTTP 400**.

### 1.2. Đánh dấu giặt xong (`POST /api/orders/{id}/ready`)
- Không tìm thấy đơn → **HTTP 404**.
- Trạng thái đơn khác `RECEIVED` → **HTTP 409**.
- Ngày giặt chưa tới (`washDate > TODAY`) → **HTTP 409**.
- Hợp lệ (`status == RECEIVED` và `washDate <= TODAY`):
  - Chuyển `status = READY`.
  - Đặt `pickupDeadline = TODAY + 2 ngày`.

---

## 2. Mục 4.2 – Dời lịch giặt & Lịch sử dời lịch

### 2.1. Dời lịch (`POST /api/orders/{id}/reschedule`)
- Body: `{ "newWashDate": "YYYY-MM-DD" }`.
- Validate:
  - `newWashDate` thiếu hoặc sai định dạng/ngày không hợp lệ → **HTTP 400**.
  - Không tìm thấy đơn → **HTTP 404**.
  - Đơn không ở trạng thái `RECEIVED` (VD: `CANCELLED`, `READY`, `PICKED_UP`) → **HTTP 409**.
  - Ngày giặt hiện tại đã tới hoặc đã qua (`washDate <= TODAY`) → **HTTP 409**.
  - `newWashDate <= oldWashDate` → **HTTP 400**.
  - Số ngày dời `movedDays = newWashDate - oldWashDate > 5` → **HTTP 400**.
  - `rescheduleCount >= 2` → **HTTP 409**.
  - Tổng kg các đơn khác `CANCELLED` cùng `serviceType` trên `newWashDate` + `order.weightKg` > `dailyCapacityKg` → **HTTP 409**.
- Tính phí giữ đồ (`fee`):
  - Ngày đầu tiên: `6.000 VND`.
  - Mỗi ngày tiếp theo: `9.000 VND/ngày` (2 ngày = `15.000 VND`, 3 ngày = `24.000 VND`).
  - Công thức: `fee = min(movedDays, 1) * 6000 + max(0, movedDays - 1) * 9000`.
- Cập nhật bền vững:
  - `order.washDate = newWashDate`, `rescheduleCount += 1`, `rescheduleFee += fee`.
  - Ghi 1 bản ghi vào bảng `reschedule_logs` (`order_id`, `old_wash_date`, `new_wash_date`, `moved_days`, `fee`, `created_at = TODAY`).

### 2.2. Xem chi tiết & lịch sử dời lịch (`GET /api/orders/{id}`)
- Không tìm thấy đơn → **HTTP 404**.
- Trả về `{ "order": ..., "history": [...] }` với danh sách `reschedule_logs` sắp xếp tăng dần theo `id`.

---

## 3. Mục 4.3 – Lấy đồ, Điểm thưởng, Thất lạc một phần & Báo cáo

### 3.1. Khách lấy đồ (`POST /api/orders/{id}/pickup`)
- Body: `{ "paymentMethod": "CASH" | "CARD", "lostWeightKg": 0 (tùy chọn) }`.
- Validate:
  - `paymentMethod` thiếu hoặc khác `CASH`/`CARD` → **HTTP 400**.
  - `lostWeightKg` (nếu có) < 0 hoặc > `order.weightKg` → **HTTP 400**.
  - Không tìm thấy đơn → **HTTP 404**.
  - Trạng thái đơn khác `READY` → **HTTP 409**.
- Tính phí lưu kho & điểm thưởng (khi không thất lạc):
  - `lateDays = max(0, TODAY - pickupDeadline)`.
  - Nếu `lateDays == 0` (đúng hạn):
    - `storageFee = 0`.
    - `pointsEarned = washFee / 10000` (chia nguyên).
    - Cộng `pointsEarned` vào `customer.points`.
  - Nếu `lateDays > 0` (trễ hạn):
    - `rawStorageFee = 6000 + (lateDays - 1) * 9000` (khớp dữ liệu mẫu trong `init.sql`: trễ 1 ngày = 6.000, trễ 2 ngày = 15.000, trễ 4 ngày = 33.000).
    - `storageFee = min(rawStorageFee, washFee)` (trần phí lưu kho bằng `washFee`).
    - `pointsEarned = 0`.

### 3.2. Quy tắc tự quyết về đồ giặt bị thất lạc một phần (Partial Loss)
- Khi nhân viên ghi nhận `lostWeightKg > 0` (với `0 < lostWeightKg <= weightKg`) lúc khách lấy đồ:
  1. **Miễn phí lưu kho**: `storageFee = 0` (do lỗi vận hành của tiệm).
  2. **Không cộng điểm thưởng**: `pointsEarned = 0`.
  3. **Bồi thường khách hàng**: `compensationAmount = lostWeightKg * serviceType.pricePerKg * 2` (bồi thường 200% đơn giá/kg phần đồ thất lạc).
  4. Tổng tiền khách cần thanh toán: `totalPayable = max(0, washFee + rescheduleFee - compensationAmount)`.
  5. Lưu `lost_weight_kg` và `compensation_amount` vào bảng `laundry_orders` để đối soát.

### 3.3. Báo cáo khách hàng (`GET /api/reports/customers?from=YYYY-MM-DD&to=YYYY-MM-DD`)
- Validate: `from`, `to` bắt buộc đúng chuẩn `YYYY-MM-DD` và `from <= to`, nếu sai → **HTTP 400**.
- Thống kê các đơn `PICKED_UP` có `picked_up_date` trong khoảng `[from, to]`:
  - `totalOrders`: Tổng số đơn đã lấy trong kỳ.
  - `lateOrders`: Số đơn lấy trễ (`picked_up_date > pickup_deadline`).
  - `totalAmount`: Tổng tiền (`wash_fee + reschedule_fee + storage_fee - compensation_amount`, tối thiểu 0 cho mỗi đơn).

---

## 4. Phạm vi không làm (Out of Scope)
- Không triển khai đăng nhập/phân quyền (Auth/JWT).
- Không tích hợp cổng thanh toán trực tuyến thực tế (chỉ ghi nhận `CASH`/`CARD`).
- Không thay đổi/xóa dữ liệu mẫu gốc hoặc sửa tệp `sample-agent.diff`.
