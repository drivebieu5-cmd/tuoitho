# Ký Ức Tuổi Thơ (Android Native – Kotlin + Jetpack Compose)

Ứng dụng Android native hoàn toàn offline dành cho gia đình có hai bé (**Bé A** và **Bé B**): khi bé xem lại những video kỷ niệm lúc nhỏ, ứng dụng đồng thời ghi lại **biểu cảm camera trước** và **tiếng nói/tiếng cười từ micro**, sau đó trộn âm thanh độc lập và ghép thành video MP4 hoàn chỉnh (`A1.mp4`, `A2.mp4`, `B1.mp4`...).

---

## 1. Công nghệ sử dụng

- **Ngôn ngữ & UI**: Kotlin + Jetpack Compose + Material 3 (tiếng Việt 100%, font `Be Vietnam Pro` & `Quicksand`).
- **Phát video**: AndroidX **Media3 ExoPlayer** (1.5.1).
- **Quay camera trước + micro**: **CameraX `VideoCapture` / `Recorder`** (1.5.0) — không hiển thị khung camera trên màn hình xem.
- **Ghi màn hình (tùy chọn song song)**: **MediaProjection** + Foreground Service (`ScreenCaptureService`).
- **Đồng bộ thời gian thực**: `SyncTimelineBuilder` dùng đồng hồ đơn điệu chung (`SystemClock.elapsedRealtime()`).
- **Trộn âm thanh 2 nguồn**: `DualAudioMixer` (streaming PCM trên đĩa -> AAC LC `.m4a`, **không** phụ thuộc ghi âm thanh nội bộ Android).
- **Ghép video PiP**: AndroidX **Media3 `Transformer`** (`Composition` + `StaticOverlaySettings` giữ đúng tỷ lệ khuôn mặt).
- **Ghép nền & phục hồi**: **WorkManager** (`VideoMergeWorker`) kèm thông báo phần trăm.
- **Lưu trữ local**: **Room Database** + **DataStore Preferences** + **Android Photo Picker** (không yêu cầu quyền đọc bộ nhớ rộng).
- **Bảo mật**: Khóa mã PIN 4 số (SHA-256 + salt ngẫu nhiên).

Không quảng cáo • Không yêu cầu đăng nhập • Không cần Internet • Không tải video lên máy chủ.

---

## 2. Cách build APK

### Chạy bằng dòng lệnh
```bash
chmod +x gradlew
./gradlew assembleDebug
```
APK đầu ra:
```
app/build/outputs/apk/debug/app-debug.apk
```

### Build tự động qua GitHub Actions
Workflow đã được cấu hình sẵn tại `.github/workflows/build-apk.yml`. Mỗi lần push lên nhánh `main` hoặc chạy thủ công (Actions → Run workflow), GitHub sẽ build và đính kèm artifact `ky-uc-tuoi-tho-debug-apk`.

---

## 3. Lưu ý cài đặt trên Xiaomi Mi 8 SE (MIUI / ARM64)

1. Vào **Cài đặt → Ứng dụng → Quản lý ứng dụng → Ký Ức Tuổi Thơ**:
   - Bật **Tự khởi chạy (Autostart)**.
   - Mục **Tiết kiệm pin (Battery saver)**: chọn **Không hạn chế (No restrictions)**.
   - Kiểm tra đã cấp quyền **Camera**, **Micro**, **Thông báo**.
2. Nếu video gốc có độ phân giải thấp hơn (ví dụ 720p), chọn xuất 1080p **không** tự tạo thêm chi tiết thực so với gốc.
3. Trong mục **Cài đặt → Kiểm tra tương thích thiết bị**, ứng dụng tự đọc thông tin thực từ điện thoại (phiên bản Android, MIUI, ABI `arm64-v8a`, Camera2 hardware level, hỗ trợ H.264 720p/1080p/4K).
4. **Quy tắc âm thanh**: Ứng dụng **không** dùng `AudioPlaybackCapture` vì hạn chế trên Android 8.1 / 9 và MIUI. Thay vào đó, âm thanh video gốc được đọc trực tiếp từ tệp gốc theo đúng mốc tạm dừng/tua rồi trộn với micro thu từ camera trước.

---

## 4. Checklist kiểm thử thực tế trên Xiaomi Mi 8 SE

> **Minh bạch kiểm chứng**: Mã nguồn Kotlin, Gradle, quyền Android, Room, CameraX, MediaProjection service, DualAudioMixer, Media3 Transformer, WorkManager và unit test logic đồng bộ đã được kiểm tra và biên dịch tại môi trường build cloud. **Chưa có thiết bị Xiaomi Mi 8 SE vật lý** trong môi trường build để chạy kiểm thử trực tiếp — vui lòng thực hiện checklist bên dưới trên máy thật:

- [ ] Cài đặt `app-debug.apk` lên Xiaomi Mi 8 SE (Android 8.1 / 9 / 10).
- [ ] Vào **Cài đặt → Kiểm tra tương thích thiết bị** để xác nhận ABI `arm64-v8a`, mức phần cứng Camera trước (`LIMITED`/`FULL`/`LEVEL_3`) và encoder H.264 `1080p`.
- [ ] Thêm video kỷ niệm cho Bé A (A1) và Bé B (B1) qua Photo Picker; thử đổi tên/số thứ tự.
- [ ] Bấm **Xem & Ghi hình**: xác nhận popup xin quyền Camera, Micro, và Ghi màn hình (MediaProjection).
- [ ] Kiểm tra thông báo đỏ `"Đang ghi màn hình, camera & micro"` luôn hiển thị rõ và **không** có khung camera trước che video.
- [ ] Thực hiện đủ các thao tác đồng bộ:
  - [ ] Phát liên tục 10 giây.
  - [ ] Tạm dừng 5 giây (đứng hình, nói vào micro để kiểm chứng camera & mic vẫn ghi).
  - [ ] Tua nhanh +10s và tua lùi -10s.
  - [ ] Xem hết video / thoát giữa chừng.
- [ ] Kiểm tra bản ghi dưới 10 giây **không** được lưu; bản ghi ≥ 10 giây chuyển sang màn **Xem trước & Chỉnh sửa**.
- [ ] Ở màn Xem trước: chuyển giữa **Ghép thử / Video chính / Camera bé**, kéo thanh cắt đầu/cuối, kéo 2 thanh âm lượng video gốc & micro nghe thử.
- [ ] Nhấn **Ghép video**, chuyển qua tab khác và kiểm tra tiến trình nền %.
- [ ] Mở `A1.mp4` trong mục **Đã ghép**: kiểm tra không bị méo mặt, tiếng bé rõ ràng, không lệch tiếng/hình, chia sẻ và lưu ra thư mục ngoài hoạt động tốt.
- [ ] Thử từ chối quyền MediaProjection → xác nhận ứng dụng vẫn ghi camera trước + đồng bộ thời gian thực bình thường (chế độ dự phòng).
- [ ] Thử bật **mã PIN 4 số** trong Cài đặt, đóng hẳn app và mở lại xác nhận màn khóa PIN hoạt động.
- [ ] Thử quay video dài (3–5 phút) để kiểm tra bộ nhớ RAM & nhiệt độ trên Snapdragon 710.
