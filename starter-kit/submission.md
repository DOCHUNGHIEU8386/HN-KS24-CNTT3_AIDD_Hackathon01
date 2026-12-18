# PHIẾU NỘP BÀI – HACKATHON 01

- **Mã đề:** 12
- **Họ và tên:**
- **Lớp:**
- **Link repository GitHub:**
- **Hệ điều hành:** Windows
- **Phiên bản Java, Node.js:** Java 17.0.18 (Temurin), Node.js v26.15.0, npm 11.21.3

---

## 1. Tài liệu chuẩn bị trước khi giao việc cho agent (mục 4.5)

Ghi đường dẫn các tệp quy ước dự án, đặc tả và kế hoạch trong repository (giảng viên chấm trực tiếp trên các tệp này). Ghi rõ tệp và mục chứa quyết định của bạn về trường hợp đồ giặt bị thất lạc một phần (mục 4.3):

```text
- Quy ước dự án: `laundrygo-orders/AGENTS.md`
- Đặc tả nghiệp vụ: `laundrygo-orders/SPEC.md`
- Kế hoạch triển khai: `laundrygo-orders/PLAN.md`
- Quyết định tự chọn về đồ giặt thất lạc một phần (mục 4.3): Ghi tại `laundrygo-orders/SPEC.md` — Mục "3.2. Quy tắc tự quyết về đồ giặt bị thất lạc một phần (Partial Loss)" (khi `lostWeightKg > 0`: miễn `storageFee = 0`, `pointsEarned = 0`, bồi thường `200% * pricePerKg * lostWeightKg` trừ vào tổng tiền thanh toán, tối thiểu 0).
```

---

## 2. Bằng chứng chạy thật – mục 4.1 (Lọc đơn, lọc theo dịch vụ, giặt xong)

Ghi đầu vào và kết quả chạy thật: ca thành công và ca lỗi (VD: trạng thái sai, ngày giặt sai, lọc dịch vụ kết hợp trạng thái, dịch vụ sai, giặt xong đơn chưa tới ngày giặt, giặt xong đơn không tồn tại).

```shell
cd starter-kit\laundrygo-orders\backend
.\gradlew.bat test --rerun-tasks
```

```text
Kiểm thử bằng JUnit 5 + Mockito (`OrderServiceTest`, với `LAUNDRYGO_TODAY = 2026-12-22`):
- `listOrders_invalidFilters_throw400()`: PASSED (trạng thái sai `"BAD"`, dịch vụ sai `"BAD_SVC"`, ngày giặt sai `"2026-02-30"` đều trả `HttpStatus.BAD_REQUEST` 400).
- `listOrders_combinedFilters_work()`: PASSED (lọc kết hợp `status="RECEIVED"`, `serviceType="WASH_FOLD"`, `washDate="2026-12-22"` trả đúng 1 đơn `#1`).
- `markReady_pastOrToday_succeedsAndSetsDeadline()`: PASSED (đơn `#3` `washDate=2026-12-21 <= 2026-12-22` chuyển `READY`, đặt `pickupDeadline=2026-12-24`).
- `markReady_futureWashDate_throws409()`: PASSED (đơn `#2` `washDate=2026-12-24 > 2026-12-22` bị chặn `HttpStatus.CONFLICT` 409).
- `markReady_notFound_throws404_andWrongStatus_throws409()`: PASSED (đơn `#999` không tồn tại trả 404; đơn `#12` đã `READY` trả 409).

Lưu ý: Chưa chạy curl/API trực tiếp với MySQL do `.env` đang dùng mật khẩu mẫu (`DB_PASSWORD=change_to_your_mysql_password`) và chưa có `mysql` CLI trong PATH.
```

---

## 3. Bằng chứng chạy thật – mục 4.2 (Dời lịch và lịch sử)

Ghi các ca: dời 1–2 ngày, dời từ 3 ngày, ngày mới vượt sức chứa, dời lần 3, ngày mới sai, đơn có ngày giặt là hôm nay, đơn đã huỷ, xem lịch sử.

```shell
cd starter-kit\laundrygo-orders\backend
.\gradlew.bat test --rerun-tasks
```

```text
Kiểm thử bằng JUnit 5 + Mockito (`OrderServiceTest`, với `LAUNDRYGO_TODAY = 2026-12-22`):
- `reschedule_2daysAnd3days_feeCalculatedCorrectly_andGetDetailReturnsHistory()`: PASSED
  - Dời 2 ngày (`2026-12-23` -> `2026-12-25`): phí `15.000 VND` (`6.000 + 1 * 9.000`).
  - Dời tiếp 3 ngày (`2026-12-25` -> `2026-12-28`): phí `24.000 VND` (`6.000 + 2 * 9.000`), tổng `rescheduleFee = 39.000 VND`.
  - `getOrderDetail(4L)`: trả về `order` kèm `history` (`RescheduleLog` sắp xếp tăng dần theo `id`).
- `reschedule_thirdTime_andCapacityExceeded_throw409()`: PASSED
  - Đơn `#6` đã dời 2 lần (`rescheduleCount = 2`): dời lần 3 trả `HttpStatus.CONFLICT` 409.
  - Đơn `#5` (`4kg`) dời sang `2026-12-27` (đã có `12kg + 15kg = 27kg`, sức chứa `WASH_FOLD = 30kg`, tổng `31kg > 30kg`): trả 409.
- `reschedule_todayOrder_throws409_andInvalidDates_throw400()`: PASSED
  - Đơn `#1` có `washDate = 2026-12-22` (hôm nay): trả 409.
  - Ngày mới sai (`2026-02-30`), ngày mới `<=` ngày cũ (`2026-12-23`), hoặc dời `> 5` ngày (`2026-12-29`): trả `HttpStatus.BAD_REQUEST` 400.
- `reschedule_cancelledOrder_throws409()`: PASSED (đơn `#10` `CANCELLED` trả 409).
```

---

## 4. Bằng chứng chạy thật – mục 4.3 (Lấy đồ và báo cáo)

Ghi các ca: lấy đúng hạn có điểm thưởng, lấy trễ 1–2 ngày, lấy trễ từ 3 ngày, phí lưu kho chạm trần, lấy đơn chưa giặt xong, đồ thất lạc một phần (theo quyết định của bạn), báo cáo một khoảng ngày, báo cáo sai tham số.

```shell
cd starter-kit\laundrygo-orders\backend
.\gradlew.bat test --rerun-tasks
```

```text
Kiểm thử bằng JUnit 5 + Mockito (`OrderServiceTest`, với `LAUNDRYGO_TODAY = 2026-12-22`):
- `pickup_onTime_addsPoints_late_capsAtWashFee()`: PASSED
  - Đúng hạn (`#12`, `pickupDeadline=2026-12-22`, `washFee=140.000`): `storageFee=0`, `pointsEarned=14`, điểm khách tăng `40 -> 54`.
  - Trễ 2 ngày (`#13`, `pickupDeadline=2026-12-20`): `storageFee=15.000` (`6.000 + 9.000`), `pointsEarned=0`.
  - Trễ 4 ngày (`#14`, `pickupDeadline=2026-12-18`): `storageFee=33.000` (`6.000 + 3 * 9.000`).
  - Trễ 7 ngày chạm trần (`#15`, `pickupDeadline=2026-12-15`, `washFee=40.000`): `rawStorageFee=60.000` bị chặn trần bằng `washFee = 40.000`, `pointsEarned=0`.
- `pickup_notReady_throws409_andPartialLoss_appliesCompensation()`: PASSED
  - Lấy đơn `#1` đang `RECEIVED`: trả 409.
  - Thất lạc một phần (`lostWeightKg = 2`, `pricePerKg = 20.000`, `washFee = 100.000`): `storageFee = 0`, `pointsEarned = 0`, `compensationAmount = 80.000` (`2 * 20.000 * 2`), `totalPayable = 20.000`.
- `customerReport_validRangeAndInvalidParams()`: PASSED
  - Khoảng `2026-12-01`..`2026-12-31`: tổng hợp `totalOrders = 2`, `lateOrders = 1`, `totalAmount = 293.000`.
  - Tham số sai (`from > to` hoặc sai định dạng `"bad"`): trả `HttpStatus.BAD_REQUEST` 400.

Tổng kết suite: 12 tests, 0 failures, 0 errors, 0 skipped (`BUILD SUCCESSFUL`).
```

---

## 5. Phản biện mã agent – mục 4.4 (`sample-agent.diff`)

| STT | Đoạn mã lỗi | Hậu quả khi chạy thật (ví dụ bằng dữ liệu mẫu) | Cách sửa đúng |
|---|---|---|---|
| 1 | `OrderService.java` (`markReady`, dòng 260–263): `long daysUntilWash = ChronoUnit.DAYS.between(order.getWashDate(), today); if (daysUntilWash > 0) throw ...` | Đảo ngược điều kiện ngày giặt (`today - washDate > 0`). Với `TODAY = 2026-12-22`: đơn `#3` (`wash_date = 2026-12-21`, đã qua ngày giặt) có `daysUntilWash = 1 > 0` nên bị chặn HTTP 409; ngược lại đơn `#2` (`wash_date = 2026-12-24`, chưa tới ngày giặt) có `daysUntilWash = -2 <= 0` nên lại cho phép đánh dấu `READY` trước hạn. | Kiểm tra trực tiếp `if (order.getWashDate().isAfter(today))` thì ném `ApiException(HttpStatus.CONFLICT, "Order cannot be marked ready before its wash date")`. |
| 2 | `OrderService.java` (`rescheduleOrder`, dòng 270–290): Thiếu kiểm tra `order.getStatus() != OrderStatus.RECEIVED` | Cho phép dời lịch các đơn không ở trạng thái `RECEIVED` (ví dụ đơn đã huỷ hoặc đã giặt xong). Với dữ liệu mẫu: đơn `#10` (`status = CANCELLED`, `wash_date = 2026-12-25`) vẫn dời được sang `2026-12-26`, làm tăng `reschedule_count = 1`, cộng `reschedule_fee` và ghi bản ghi vào `reschedule_logs`. | Thêm kiểm tra ngay sau khi lấy đơn: `if (order.getStatus() != OrderStatus.RECEIVED) throw new ApiException(HttpStatus.CONFLICT, "Only RECEIVED orders can be rescheduled");` |
| 3 | `OrderService.java` (`rescheduleOrder`, dòng 292–295): `int fee = LOW_DAILY_HOLDING_FEE * movedDays; if (movedDays > LOW_FEE_DAYS) fee += HIGH_DAILY_HOLDING_FEE * (movedDays - LOW_FEE_DAYS);` (với `LOW_FEE_DAYS = 1`) | Công thức `+=` cộng chồng `9.000` lên `6.000` đã nhân sẵn cho toàn bộ `movedDays`, khiến từ ngày thứ 2 trở đi bị tính `15.000 VND/ngày` thay vì `9.000 VND/ngày`. Ví dụ đơn `#2` (`wash_date = 2026-12-24`) dời 2 ngày sang `2026-12-26`: đúng là `15.000 VND`, nhưng mã lỗi tính `21.000 VND`; dời 3 ngày sang `2026-12-27`: đúng là `24.000 VND`, nhưng mã lỗi tính `36.000 VND`. | Giữ `LOW_FEE_DAYS = 1;` và tính tách hai phần: `int lowDays = Math.min(movedDays, LOW_FEE_DAYS); int highDays = Math.max(0, movedDays - LOW_FEE_DAYS); int fee = lowDays * LOW_DAILY_HOLDING_FEE + highDays * HIGH_DAILY_HOLDING_FEE;` |

---

## 6. Git, phạm vi sửa và build (mục 4.5)

Dán kết quả `git log --oneline`, `git diff --stat <commit đầu> HEAD`, `git status` và `npm run build` (trong `frontend/`). Ghi 1–2 câu nhận xét: có tệp nào bị sửa ngoài phạm vi không.

```text
Frontend build (`cd starter-kit\laundrygo-orders\frontend; npm.cmd run build`):
- vite v5.4.21 building for production...
- 32 modules transformed.
- dist/index.html                   0.42 kB | gzip:  0.29 kB
- dist/assets/index-BaZZCflJ.css    1.63 kB | gzip:  0.72 kB
- dist/assets/index-5wKyTYBr.js   153.69 kB | gzip: 48.99 kB
- built in 998ms (Exit code 0).

Git status (`cd starter-kit\laundrygo-orders; git status --ignored --short`):
- Đã khởi tạo Git repository tại `starter-kit\laundrygo-orders\.git` (chưa có commit nào, chưa push lên remote).
- Lưu ý: Không thể tái tạo commit đầu tiên từ starter-kit nguyên bản do gói starter-kit ban đầu không kèm thư mục `.git`; không tạo commit giả.
- Untracked: `.env.example`, `.gitignore`, `AGENTS.md`, `PLAN.md`, `SPEC.md`, `backend/`, `database/`, `frontend/`.
- Ignored (`!!`): `.env`, `backend/.gradle/`, `backend/build/`, `frontend/dist/`, `frontend/node_modules/`.
- Không sửa `sample-agent.diff`, không thay đổi `LAUNDRYGO_TODAY=2026-12-22`.
```
