# MacRow

Một hàng Mac trên màn kết nối: tên Mac, dòng phụ, và một nhãn trạng thái luôn có chữ.

**Cần cung cấp:** tên Mac, dòng phụ (địa chỉ, phiên bản Sill), và trạng thái.

| Trạng thái | Chip | Glyph |
|---|---|---|
| Paired | `secondary-container` | `link` |
| Not paired | viền `outline` | `link_off` |
| Open | `secondary-container` | `public` |
| Update Sill on the Mac | `tertiary-container` | `system_update` |
| Remote | viền `outline` | `vpn_lock` |

- Hàng là list item Material 3 cao tối thiểu 72 dp trong thẻ `surface-container-low`; Mac đang kết nối dùng `primary-container`. Icon dẫn là glyph `mac` trong vòng `secondary-container`.
- Chip xuống dòng (tối đa hai dòng) cho bản tiếng Việt, không cắt chữ.
- Dưới danh sách: dòng trạng thái `body-medium` ("Looking for Macs on this network…" kèm vòng chờ, "Connecting to ‹Mac›…", lỗi), rồi "Add a Mac…" (Tonal) và "Connect by address" (Text).
- Ở tư thế laptop, danh sách ở nửa trên; các hành động lớn ở đế.
