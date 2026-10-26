# WindowThumbnail

Thumbnail một cửa sổ của Mac trong thanh Sill: hình chụp thật của cửa sổ, Mac cập nhật vài giây một lần.

**Cần cung cấp:** ảnh chụp cửa sổ (16:10, thu cho vừa), icon app, tên app và tiêu đề cửa sổ cho TalkBack.

- 45 × `size-thumb-height`, bo `radius-xs`, khe `space-2`. Huy hiệu icon app 14 dp ở góc dưới phải, viền 1,5 dp màu `deck-bar`.
- Đang xem: viền 2 dp `thumb-active` cách 1 dp, và vạch 2 dp dưới thumbnail.
- Nhấc lên (giữ rồi kéo): dịch lên 4 dp, `elevation-2`, `duration-thumb-lift`, rung `haptic-drag`; thả vào chỗ mới để đổi thứ tự (thứ tự là của thiết bị, nhớ theo từng Mac).
- Chạm: chuyển sang xem cửa sổ đó.
