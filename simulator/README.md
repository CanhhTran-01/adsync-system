# AdSync Device Simulator

Simulator chạy trên trình duyệt và nhận lệnh MQTT `PLAY` và `PUBLISH_SCHEDULE` như một thiết bị AdSync.

## Chuẩn bị

1. Bật [Mosquitto Dynamic Security và worker cấp tài khoản](../README.md#run-mosquitto-with-dynamic-security-for-development), rồi khởi động Spring Boot. Địa chỉ mặc định là `ws://127.0.0.1:9002/mqtt`. Nếu đã đổi `MQTT_WS_PORT`, mở mục **Địa chỉ broker** để sửa cổng.
2. Trong AdSync, ADMIN mở **Thiết bị**, thêm thiết bị, bấm **Gán thiết bị** và nhập email của một tài khoản USER đang hoạt động. Bấm **Cấp token** và sao chép token trước khi đóng hộp thoại.
3. USER được gán thiết bị tải một ảnh hoặc video MP4 mã hóa H.264 lên thư viện của mình và đợi media chuyển sang `READY`.

## Chạy demo

1. Trong AdSync, vào **Thiết bị** và mở **Simulator 1** hoặc **Simulator 2**. Bạn cũng có thể mở trang chọn tại `http://localhost:8083/simulator/index.html`, hoặc truy cập trực tiếp `/simulator/simulator_1/index.html` và `/simulator/simulator_2/index.html`. Để thử hai thiết bị song song, mở hai tab và dán token của một thiết bị khác nhau vào mỗi tab. Bấm **Kết nối**. Simulator chờ cấu hình MQTT tối đa hai phút. Nếu hết thời gian, kiểm tra trạng thái cấp tài khoản MQTT trong danh mục thiết bị.
2. Simulator tự kết nối sau khi nhận cấu hình, gửi heartbeat ngay và lặp lại mỗi 10 giây. Phiên kết nối được lưu riêng theo tab và theo bản Simulator sau khi kết nối thành công. Bấm **Ngắt kết nối** để xóa phiên đang dùng. Mật khẩu MQTT chỉ được dùng trong bộ nhớ.
3. USER mở **Thiết bị của tôi**, đợi thiết bị hiện **Trực tuyến**, rồi bấm **Phát**, chọn media và bấm **Gửi lệnh phát**. Kiểm tra media xuất hiện trên Simulator và AdSync báo **Thiết bị đã xác nhận phát**. Simulator xác minh SHA-256 trước khi hiển thị. Simulator mặc định thử phát có tiếng ngay từ lượt đầu tiên. Khi bạn bật, tắt tiếng hoặc chỉnh âm lượng trên trình phát, Simulator áp dụng lựa chọn đó cho các lượt sau trong cùng phiên trang, kể cả lượt phát theo lịch. Nếu trình duyệt chặn tự phát có tiếng, lượt đó phát im lặng và bạn có thể bật tiếng trên trình phát.

## Phát theo lịch

1. Mở Simulator qua localhost hoặc HTTPS bằng trình duyệt hỗ trợ Origin Private File System (OPFS). Kết nối thiết bị và dùng API trong [README của dự án](../README.md#optimize-and-save-a-schedule-draft) để tạo, duyệt và phát hành lịch có lượt phát sắp tới.
2. Kiểm tra mục **Hoạt động** và trạng thái lệnh. Simulator gửi ACK `SUCCEEDED` sau khi xác minh SHA-256, lưu media và áp dụng lịch. Thiết bị giữ lịch trước đó nếu tải, xác minh hoặc lưu lịch mới thất bại.
3. Giữ tab mở và ngắt kết nối mạng để thử offline. Simulator phát từ cache trong khung giờ của từng lượt. Khi mở lại trang và xác thực thiết bị thành công, Simulator đọc lịch đã lưu và thử phát có tiếng theo mặc định.

Mỗi thiết bị có một thư mục OPFS riêng cho lịch đang áp dụng và media đã xác minh. URL tải tạm thời chỉ dùng trong quá trình nhận lịch.

Khi nhận lệnh `PLAY` thủ công, Simulator tải và kiểm tra video một lần rồi tự phát lại từ đầu sau mỗi lượt. Âm lượng và trạng thái tắt tiếng được giữ nguyên. Mỗi lượt có `eventId` riêng và dùng chung lệnh ban đầu. Ảnh vẫn hiển thị cố định. Nội dung thủ công nhường chỗ cho lệnh phát khác hoặc lượt theo lịch tiếp theo và dừng khi bạn ngắt kết nối. Nếu phát lại gặp lỗi, Simulator ghi `FAILED` và dừng lặp. Video theo lịch chỉ phát một lần trong khung giờ của từng mục.

Khi admin bỏ gán, Simulator dừng nội dung cũ sau lần kiểm tra AdSync kế tiếp và hiện **Đang chờ gán thiết bị**. Khi admin gán lại, Simulator dùng token đang lưu và chỉ khôi phục lịch của lần gán mới. Nếu Simulator đang offline, thay đổi có hiệu lực khi nó kết nối lại với AdSync.

## Đồng bộ nhật ký phát

Simulator lưu từng lượt phát và `eventId` của lượt đó trong OPFS của thiết bị. Nhật ký có thời điểm bắt đầu, kết thúc và kết quả `COMPLETED`, `FAILED` hoặc `INTERRUPTED`. Media theo lịch hoàn tất khi phát hết hoặc chạy đến cuối khung giờ. Ảnh phát tay hoàn tất khi chuyển sang nội dung khác. Nếu khôi phục một lượt đang dở sau khi trình duyệt đóng đột ngột, Simulator ghi `INTERRUPTED` với thời điểm cuối cùng đã lưu.

Simulator gửi tối đa 100 lượt mỗi lô đến `POST /api/v1/devices/{deviceId}/playback-events` bằng token của thiết bị. Nó giữ lại tệp khi gửi lỗi hoặc chưa có xác nhận đầy đủ, rồi gửi lại với cùng `eventId`. Nếu API trả về lỗi token, hãy kết nối lại bằng token hợp lệ để tiếp tục đồng bộ.

Để thử offline, áp dụng lịch có hai lượt sắp tới, ngắt mạng trong khi tab đang mở, rồi đợi các lượt kết thúc. Kết nối lại và kiểm tra thông báo **Đã đồng bộ … lượt phát** trong mục **Hoạt động**. Có thể xem thư mục `playback-events` của thiết bị trong OPFS trước khi kết nối lại.

Hai trang Simulator dùng chung mã phát, CSS và thư viện Eclipse Paho trong `simulator/shared/`. Chạy unit test bằng `node --test simulator/tests/*.test.js` từ thư mục gốc.
