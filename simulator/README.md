# AdSync Device Simulator

Simulator chạy trên trình duyệt và nhận lệnh MQTT `PLAY` và `PUBLISH_SCHEDULE` như một thiết bị AdSync.

## Chuẩn bị

1. Bật [Mosquitto Dynamic Security và worker cấp tài khoản](../README.md#run-mosquitto-with-dynamic-security-for-development), rồi khởi động Spring Boot. Địa chỉ mặc định là `ws://127.0.0.1:9002/mqtt`. Nếu đã đổi `MQTT_WS_PORT`, mở mục **Địa chỉ broker** để sửa cổng.
2. Trong AdSync, ADMIN mở **Thiết bị**, thêm thiết bị, bấm **Gán thiết bị** và nhập email của một tài khoản USER đang hoạt động. Bấm **Cấp token** và sao chép token trước khi đóng hộp thoại.
3. USER được gán thiết bị tải một ảnh hoặc video MP4 mã hóa H.264 lên thư viện của mình và đợi media chuyển sang `READY`.

## Chạy demo

1. Trong AdSync, vào **Thiết bị → Mở Simulator** hoặc truy cập `http://localhost:8083/simulator/index.html`. Dán token thiết bị và bấm **Kết nối**. Simulator chờ cấu hình MQTT tối đa hai phút. Nếu hết thời gian, kiểm tra thiết bị đã được gán và xem trạng thái cấp tài khoản MQTT trong danh mục thiết bị, rồi bấm **Kết nối** lại.
2. Simulator tự kết nối sau khi nhận cấu hình, gửi heartbeat ngay và lặp lại mỗi 10 giây. Token được lưu theo tab sau khi kết nối thành công để tự kết nối khi tải lại. Bấm **Ngắt kết nối** để xóa token của tab. Mật khẩu MQTT chỉ được dùng trong bộ nhớ.
3. USER mở **Thiết bị của tôi**, đợi thiết bị hiện **Trực tuyến**, rồi bấm **Phát**, chọn media và bấm **Gửi lệnh phát**. Kiểm tra media xuất hiện trên Simulator và AdSync báo **Thiết bị đã xác nhận phát**. Simulator xác minh SHA-256 trước khi hiển thị. Video bắt đầu ở chế độ tắt tiếng và có thể bật tiếng trên trình phát.

## Phát theo lịch

1. Mở Simulator qua localhost hoặc HTTPS bằng trình duyệt hỗ trợ Origin Private File System (OPFS). Kết nối thiết bị và dùng API trong [README của dự án](../README.md#optimize-and-save-a-schedule-draft) để tạo, duyệt và phát hành lịch có lượt phát sắp tới.
2. Kiểm tra mục **Hoạt động** và trạng thái lệnh. Simulator gửi ACK `SUCCEEDED` sau khi xác minh SHA-256, lưu media và áp dụng lịch. Thiết bị giữ lịch trước đó nếu tải, xác minh hoặc lưu lịch mới thất bại.
3. Giữ tab mở và ngắt kết nối mạng để thử offline. Simulator phát từ cache trong khung giờ của từng lượt. Khi mở lại trang và xác thực thiết bị thành công, Simulator đọc lịch đã lưu. Video và âm thanh theo lịch bắt đầu ở chế độ tắt tiếng. Có thể bật tiếng trên trình phát.

Mỗi thiết bị có một thư mục OPFS riêng cho lịch đang áp dụng và media đã xác minh. URL tải tạm thời chỉ dùng trong quá trình nhận lịch. Lệnh `PLAY` thủ công vẫn tải media trực tiếp và có thể chạy đến khi lượt phát theo lịch tiếp theo bắt đầu.

## Đồng bộ nhật ký phát

Simulator lưu từng lượt phát và `eventId` của lượt đó trong OPFS của thiết bị. Nhật ký có thời điểm bắt đầu, kết thúc và kết quả `COMPLETED`, `FAILED` hoặc `INTERRUPTED`. Media theo lịch hoàn tất khi phát hết hoặc chạy đến cuối khung giờ. Ảnh phát tay hoàn tất khi chuyển sang nội dung khác. Nếu khôi phục một lượt đang dở sau khi trình duyệt đóng đột ngột, Simulator ghi `INTERRUPTED` với thời điểm cuối cùng đã lưu.

Simulator gửi tối đa 100 lượt mỗi lô đến `POST /api/v1/devices/{deviceId}/playback-events` bằng token của thiết bị. Nó giữ lại tệp khi gửi lỗi hoặc chưa có xác nhận đầy đủ, rồi gửi lại với cùng `eventId`. Nếu API trả về lỗi token, hãy kết nối lại bằng token hợp lệ để tiếp tục đồng bộ.

Để thử offline, áp dụng lịch có hai lượt sắp tới, ngắt mạng trong khi tab đang mở, rồi đợi các lượt kết thúc. Kết nối lại và kiểm tra thông báo **Đã đồng bộ … lượt phát** trong mục **Hoạt động**. Có thể xem thư mục `playback-events` của thiết bị trong OPFS trước khi kết nối lại.

Thư viện Eclipse Paho JavaScript 1.1.0 và giấy phép đi kèm nằm trong `vendor/`. Chạy unit test bằng `node --test simulator/*.test.js` từ thư mục gốc.
