# AdSync Device Simulator

Simulator chạy trên trình duyệt và nhận lệnh MQTT `PLAY` như một thiết bị AdSync. Màn hình phát hỗ trợ ảnh hoặc video mà trình duyệt giải mã được.

## Chuẩn bị

1. Bật [Mosquitto Dynamic Security và worker cấp tài khoản](../README.md#run-mosquitto-with-dynamic-security-for-development), rồi khởi động Spring Boot. Địa chỉ mặc định là `ws://127.0.0.1:9002/mqtt`. Nếu đã đổi `MQTT_WS_PORT`, mở mục **Địa chỉ broker** để sửa cổng.
2. Trong AdSync, ADMIN vào **Thiết bị → Danh mục thiết bị**, thêm thiết bị và bấm **Cấp token**. Sao chép token trước khi đóng hộp thoại.
3. ADMIN tải một ảnh hoặc video MP4 mã hóa H.264 lên thư viện và đợi media chuyển sang `READY`.

## Chạy demo

1. Trong AdSync, vào **Thiết bị → Mở Simulator** hoặc truy cập `http://localhost:8083/simulator/index.html`. Dán token thiết bị và bấm **Kết nối**. Simulator chờ cấu hình MQTT tối đa hai phút. Nếu hết thời gian, kiểm tra trạng thái duyệt và cấp tài khoản trong danh mục thiết bị, rồi bấm **Kết nối** lại.
2. Trong AdSync, USER chọn **Thiết bị → Thiết bị còn trống → Đăng ký**. ADMIN mở **Yêu cầu chờ duyệt**, chọn yêu cầu và bấm **Duyệt**.
3. Simulator tự kết nối sau khi nhận cấu hình, gửi heartbeat ngay và lặp lại mỗi 10 giây. Token được lưu theo tab sau khi kết nối thành công để tự kết nối khi tải lại. Bấm **Ngắt kết nối** để xóa token của tab. Mật khẩu MQTT chỉ được dùng trong bộ nhớ.
4. USER mở **Thiết bị của tôi**, đợi thiết bị hiện **Trực tuyến**, rồi bấm **Phát**, chọn media và bấm **Gửi lệnh phát**. Kiểm tra media xuất hiện trên Simulator và AdSync báo **Thiết bị đã xác nhận phát**. Simulator xác minh SHA-256 trước khi hiển thị. Video bắt đầu ở chế độ tắt tiếng và có thể bật tiếng trên trình phát.

Media được tải bằng URL MinIO do backend cấp và giữ trong bộ nhớ của tab. Thư viện Eclipse Paho JavaScript 1.1.0 và giấy phép đi kèm nằm trong `vendor/`. Chạy unit test bằng `node --test simulator/*.test.js` từ root.
