# AdSync Device Simulator

Simulator chạy trên trình duyệt và nhận lệnh MQTT `PLAY` như một thiết bị AdSync. Màn hình phát hỗ trợ ảnh hoặc video mà trình duyệt giải mã được.

## Chuẩn bị

1. Từ root, chạy `docker compose up -d --wait` và khởi động Spring Boot. Mosquitto cung cấp WebSocket tại `ws://127.0.0.1:9002/mqtt` theo mặc định. Có thể đổi cổng qua `MQTT_WS_PORT` và nhập lại địa chỉ tương ứng trong Simulator.
2. Dùng một thiết bị `APPROVED` đã gán cho tài khoản `USER` và cấp mật khẩu MQTT theo [hướng dẫn tích hợp thiết bị](../README.md#register-a-device-and-send-a-playback-command). Lưu lại UUID thiết bị và mật khẩu MQTT riêng của nó.
3. Tải một ảnh hoặc video MP4 mã hóa H.264 lên thư viện để có media ở trạng thái `READY`.

## Chạy demo

1. Mở `http://localhost:8083/simulator/index.html` khi Spring Boot đang chạy. Trang dùng HTML, JavaScript và CSS tĩnh. Spring Boot phục vụ các file từ `simulator/` đã được đưa vào Maven build.
2. Nhập UUID và mật khẩu MQTT của thiết bị rồi bấm **Kết nối**. Simulator gửi heartbeat ngay khi kết nối và mỗi 10 giây sau đó.
3. Dùng access token của `USER` được gán thiết bị để gửi `PLAY`. Trong PowerShell, điền các biến `$deviceId`, `$mediaId` và `$userAccessToken` từ bước chuẩn bị rồi chạy:

   ```powershell
   $headers = @{ Authorization = "Bearer $userAccessToken" }
   $commands = "http://localhost:8083/api/v1/devices/$deviceId/commands"
   $body = @{ type = 'PLAY'; mediaId = $mediaId } | ConvertTo-Json
   $command = Invoke-RestMethod $commands -Method Post -Headers $headers `
       -ContentType 'application/json' -Body $body
   Invoke-RestMethod "$commands/$($command.commandId)" -Headers $headers
   ```

4. Kiểm tra ảnh hoặc video xuất hiện trên Simulator và gọi lại GET cho đến khi thấy `ACKNOWLEDGED`. Simulator kiểm tra SHA-256 trước khi phát. Video bắt đầu ở chế độ tắt tiếng, có thể bật tiếng trên trình phát.

Media được tải bằng URL MinIO do backend cấp và giữ trong bộ nhớ của tab. Thư viện Eclipse Paho JavaScript 1.1.0 và giấy phép đi kèm nằm trong `vendor/`. Nếu muốn chạy unit test cho JavaScript, dùng `node --test simulator/play-command.test.js` từ root.
