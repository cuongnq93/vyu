# StatusPill

Viên thuốc trạng thái đè lên hình ở giữa phía dưới nửa trên: kết nối lại, Mac không trả lời, đường truyền không theo kịp.

**Cần cung cấp:** câu trạng thái (từ `strings.xml`), và loại: đang chờ (kèm vòng chờ) hay cần chú ý (kèm glyph `warning` màu `tertiary`).

- Nền `pill`, chữ `on-pill`, `body-medium`, cao tối thiểu `size-pill`, bo `radius-full`, `elevation-2`, cách dải nếp gập `space-4`. Vòng chờ `inverse-primary`.
- Khi đang kết nối lại: hình giữ khung cuối, phủ `stream-dim`; đế mờ tới `opacity-disabled`.
- Vào và ra với `duration-panel-in` / `duration-panel-out`. TalkBack đọc câu khi nó hiện (live region lịch sự).
- Câu dài xuống dòng, tối đa rộng 520 dp; không cắt chữ.

Câu mẫu: "Reconnecting to ‹Mac›…", "‹Mac› isn’t answering. It may be asleep. Sill keeps trying.", "The link can’t keep up with Pro. Lower it in Settings."
