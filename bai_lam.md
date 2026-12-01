# Bài làm CinemaBox – Database + Backend

Họ tên: Nguyễn Đăng Quang    
Mã sinh viên: B24DTCN149
Lớp: CNTT1

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [ ] I1  - [ ] I2  - [ ] I3  - [ ] Endpoint GET /api/rooms/{id}
- [ ] F1  - [ ] F2  - [ ] F3  - [ ] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có):

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Tôi chọn dùng khóa bi quan ở tầng cơ sở dữ liệu (`@Lock(LockModeType.PESSIMISTIC_WRITE)` trong `ShowtimeRepository.findByIdForUpdate`, tương ứng `SELECT ... FOR UPDATE` trên H2) kết hợp với ràng buộc `CHECK (available_seats >= 0)` trong `schema.sql`. Khi nhiều request cùng đặt vào một suất chiếu, các giao dịch được tuần tự hóa ngay trên đúng dòng `showtime` đó nên chỉ đọc và trừ ghế sau khi giao dịch trước đã commit hoặc rollback, đồng thời hai suất chiếu khác nhau vẫn chạy song song nhờ khóa mức dòng (row-level lock) và không xảy ra deadlock. Tôi đã kiểm chứng bằng 2 test đồng thời trong `BookingApiTest`: `datVeDongThoiNhieuLuong_khongBanVuotGhe` (20 luồng tranh 8 ghế) và `datVeDongThoiLanThanhToanLoi_maTraVeVaDuLieuDung` (12 luồng gồm cả request hợp lệ lẫn request vượt hạn mức thanh toán).

### Cách bạn hoàn tác khi thanh toán lỗi

Toàn bộ luồng đặt vé trong `BookingService.create` chạy trong một giao dịch `@Transactional`. Sau khi khóa suất chiếu, kiểm tra đủ ghế và trừ `available_seats`, service gọi `PaymentGateway.charge(customerId, totalAmount)`. Khi cổng thanh toán từ chối, `PaymentFailedException` (là `RuntimeException`) được ném ra khiến Spring tự động rollback toàn bộ giao dịch: số ghế `available_seats` trở về đúng giá trị ban đầu, không có bản ghi `Booking` nào được lưu và khóa dòng `showtime` được giải phóng ngay; đồng thời `GlobalExceptionHandler` bắt `PaymentFailedException` và trả về HTTP `402 PAYMENT_FAILED` theo đúng định dạng `ApiError`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

Lớp test: `vn.rikkei.cinemabox.BookingApiTest` (`src/test/java/vn/rikkei/cinemabox/BookingApiTest.java`)

- `datVeHopLeKhachStandard_tra201VaTruGhe`: kiểm tra đặt vé hợp lệ cho khách `STANDARD` trả 201, đúng `totalAmount`, `status = CONFIRMED`, có `paymentRef` và trừ đúng `available_seats`.
- `datVeHopLeKhachGold_giam20PhanTramLamTronXuong`: kiểm tra khách `GOLD` được giảm 20% và làm tròn xuống tới đồng (ví dụ `100.001đ` còn `80.000đ`).
- `duLieuSaiHoacKhongTonTai_tra400Va404`: kiểm tra `quantity` ngoài `[1..6]` trả `400 VALIDATION_FAILED` kèm `details`, khách hoặc suất chiếu không tồn tại trả `404 NOT_FOUND` và không đổi ghế.
- `khongDuGhe_tra409VaKhongDoiDuLieu`: kiểm tra đặt quá số ghế còn trống trả `409 NOT_ENOUGH_SEATS`, giữ nguyên `available_seats` và không tạo bản ghi mới.
- `thanhToanBiTuChoi_tra402VaHoanTacDuLieu`: kiểm tra đơn có tổng tiền vượt hạn mức 1.000.000đ bị `FakePaymentGateway` từ chối trả `402 PAYMENT_FAILED`, hoàn tác `available_seats` và không lưu vé `CONFIRMED`.
- `huyVeConfirmed_tra200VaTraLaiGhe_huyLanHaiTra409`: kiểm tra `POST /api/bookings/{id}/cancel` chuyển trạng thái sang `CANCELLED` và trả lại ghế (200), huỷ lần 2 trả `409 INVALID_STATE`, id không tồn tại trả `404 NOT_FOUND`.
- `rangBuocCoSoDuLieu_chanSoGheAm`: kiểm tra ràng buộc `CHECK (available_seats >= 0)` trong `schema.sql` chặn cập nhật số ghế âm trực tiếp xuống DB (`DataIntegrityViolationException`).
- `datVeDongThoiNhieuLuong_khongBanVuotGhe`: chạy 20 luồng đồng thời (dùng `ExecutorService` + `CountDownLatch`) đặt mỗi luồng 2 vé vào suất có 8 ghế; kiểm chứng có đúng 4 request thành công (201), 16 request trả 409, `available_seats = 0`, mọi vé `CONFIRMED` đều có `paymentRef`.
- `datVeDongThoiLanThanhToanLoi_maTraVeVaDuLieuDung`: chạy đồng thời 8 request hợp lệ (2 vé) lẫn 4 request vượt hạn mức thanh toán (5 vé = 1.250.000đ) vào suất 10 ghế; kiểm chứng mã trả về đúng (201/409/402), bán đủ đúng 10 ghế và giữ bất biến `ghế ban đầu = ghế còn lại + tổng vé CONFIRMED mới`.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Cách thiết kế API `POST /api/bookings` và chống overselling khi nhiều luồng đặt vé cùng lúc trên H2 | Dùng `@Lock(LockModeType.PESSIMISTIC_WRITE)` trên `ShowtimeRepository.findByIdForUpdate` trong `@Transactional`, cộng thêm `CHECK (available_seats >= 0)` ở `schema.sql` | **Giữ**: khóa dòng trên H2 đơn giản, tránh bán vượt ghế và tránh từ chối nhầm do xung đột optimistic lock. Đã kiểm chứng bằng test đồng thời 20 luồng (`datVeDongThoiNhieuLuong_khongBanVuotGhe`) và kiểm tra ràng buộc DB (`rangBuocCoSoDuLieu_chanSoGheAm`). |
| 2 | Cách tính giảm giá 20% làm tròn xuống cho khách `GOLD` và hoàn tác khi `FakePaymentGateway` ném `PaymentFailedException` | Dùng phép tính nguyên `(baseAmount * 80L) / 100L` và để `BookingService.create` chạy trong `@Transactional` để tự rollback khi `PaymentFailedException` xảy ra | **Giữ**: công thức `(baseAmount * 80L) / 100L` tránh sai số làm tròn của `baseAmount - (baseAmount * 20L) / 100L` với số lẻ đồng. Đã kiểm chứng bằng 2 test `datVeHopLeKhachGold_giam20PhanTramLamTronXuong` (giá 100.001đ -> 80.000đ) và `thanhToanBiTuChoi_tra402VaHoanTacDuLieu`. |
| 3 | Cách viết API huỷ vé `POST /api/bookings/{id}/cancel` an toàn khi gọi đồng thời và viết bộ test JUnit 5 cho Pha 2 | Khoá dòng `Booking` bằng `findByIdForUpdate` trước, kiểm tra `CONFIRMED`, sau đó khoá `Showtime` để cộng lại ghế; tạo lớp `BookingApiTest` với 9 test bao phủ cả phần nâng cao | **Giữ & kiểm chứng**: khoá `Booking` trước rồi mới khoá `Showtime` giúp tránh hoàn ghế 2 lần khi huỷ trùng và không tạo vòng tròn deadlock với luồng tạo vé. Đã chạy `.\gradlew.bat test` xác nhận toàn bộ 11 test (`BookingApiTest` + `TuKiemTraTest`) đều xanh. |
