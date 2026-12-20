function escapeHtml(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

function formatCurrency(val) {
  if (val === null || val === undefined || isNaN(val)) return '0 đ'
  return new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(val)
}

function formatDateTime(val) {
  if (!val) return '-'
  try {
    const s = String(val).replace('T', ' ')
    return s.substring(0, 19)
  } catch (e) {
    return String(val)
  }
}

function calculateExpected(s) {
  if (!s) return 0
  const start = Number(s.tienMatDauCa || 0)
  const thu = Number(s.tongTienTrongCa || s.tienMatThuTrongCa || 0)
  const chi = Number(s.tienChiTrongCa || 0)
  return Math.max(0, start + thu - chi)
}

export function printShiftReceipt(shift) {
  if (!shift) return

  const maGiaoCa = shift.maGiaoCa || ('GC-' + (shift.id ?? ''))
  const tenCa = shift.caLamViec?.tenCa || '-'
  const nguoiGiao = shift.nhanVien?.tenNhanVien
    ? `${shift.nhanVien.tenNhanVien}${shift.nhanVien?.maNhanVien ? ` (${shift.nhanVien.maNhanVien})` : ''}`
    : '-'
  const nguoiNhan = shift.nhanVienNhan?.tenNhanVien
    ? `${shift.nhanVienNhan.tenNhanVien}${shift.nhanVienNhan?.maNhanVien ? ` (${shift.nhanVienNhan.maNhanVien})` : ''}`
    : 'Quản lý / Cuối ngày'
  const thoiGianMo = formatDateTime(shift.thoiGianMoCa)
  const thoiGianKet = shift.thoiGianDongCa ? formatDateTime(shift.thoiGianDongCa) : 'Đang trực'
  const trangThaiText = shift.trangThai === 1 ? 'Đang mở (Đang trực)' : 'Đã kết thúc / Đã đóng ca'

  const dauCa = Number(shift.tienMatDauCa || 0)
  const thuCa = Number(shift.tongTienTrongCa || shift.tienMatThuTrongCa || 0)
  const chuyenKhoan = Number(shift.tienChuyenKhoan || 0)
  const chiCa = Number(shift.tienChiTrongCa || 0)
  const duKien = calculateExpected(shift)
  const hasCuoiCa = shift.tienMatCuoiCa !== null && shift.tienMatCuoiCa !== undefined
  const cuoiCaText = hasCuoiCa ? formatCurrency(shift.tienMatCuoiCa) : 'Chưa chốt'
  const chenhLech = Number(shift.chenhLech || 0)
  const chenhLechClass = chenhLech === 0 ? 'row-balanced' : 'row-diff'
  const chenhLechText = `${chenhLech > 0 ? '+' : ''}${formatCurrency(chenhLech)}`

  const invoices = Array.isArray(shift.danhSachHoaDon) ? shift.danhSachHoaDon : []
  const invoiceRowsHtml = invoices.length === 0
    ? '<tr><td colspan="5" class="receipt-empty-row">Không có hóa đơn phát sinh trong ca này.</td></tr>'
    : invoices.map((hd, idx) => `
        <tr>
          <td style="text-align: center" class="text-muted">${idx + 1}</td>
          <td class="font-bold">${escapeHtml(hd.maHoaDon || '')}</td>
          <td>${escapeHtml(hd.tenKhachHang || 'Khách lẻ')}</td>
          <td style="text-align: center"><span class="badge-mini-pay">${escapeHtml(hd.hinhThucThanhToan || 'Tiền mặt')}</span></td>
          <td style="text-align: right" class="font-bold">${escapeHtml(formatCurrency(hd.tongTien))}</td>
        </tr>
      `).join('')

  const reasonHtml = shift.lyDoChenhLech
    ? `<div class="receipt-reason-box"><strong>Lý do giải trình chênh lệch:</strong><p>${escapeHtml(shift.lyDoChenhLech)}</p></div>`
    : ''
  const noteHtml = shift.ghiChu
    ? `<div class="receipt-note-box"><strong>Ghi chú:</strong><p>${escapeHtml(shift.ghiChu)}</p></div>`
    : ''

  const html = `<!DOCTYPE html>
<html lang="vi">
<head>
  <meta charset="UTF-8" />
  <title></title>
  <style>
    @page {
      size: A4 portrait;
      margin: 0;
    }
    * {
      box-sizing: border-box;
      -webkit-print-color-adjust: exact !important;
      print-color-adjust: exact !important;
    }
    html {
      margin: 0;
      padding: 0;
    }
    body {
      margin: 0;
      padding: 12mm;
      background: #ffffff;
      color: #111827;
      font-family: 'Be Vietnam Pro', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Arial, sans-serif;
      font-size: 10.5pt;
      line-height: 1.45;
    }
    .receipt-container {
      width: 100%;
      max-width: 760px;
      margin: 0 auto;
    }
    .receipt-header {
      text-align: center;
      margin-bottom: 10px;
    }
    .receipt-brand {
      font-size: 18px;
      font-weight: 900;
      letter-spacing: 1.5px;
      margin: 0 0 2px 0;
      color: #333333;
    }
    .receipt-subtitle {
      font-size: 13px;
      font-weight: 700;
      margin: 0 0 4px 0;
      color: #555555;
    }
    .receipt-code {
      font-size: 12px;
      color: #444444;
    }
    .receipt-divider {
      border-bottom: 1px dashed #bbbbbb;
      margin: 10px 0 12px 0;
    }
    .receipt-meta-grid {
      display: flex;
      flex-direction: column;
      gap: 4px;
      break-inside: avoid;
      page-break-inside: avoid;
    }
    .receipt-meta-row {
      display: flex;
      justify-content: space-between;
      gap: 12px;
    }
    .meta-label {
      color: #555555;
    }
    .meta-val {
      color: #111827;
      text-align: right;
    }
    .receipt-table {
      width: 100%;
      border-collapse: collapse;
      font-size: 10pt;
      margin: 10px 0;
      break-inside: avoid;
      page-break-inside: avoid;
    }
    .receipt-table th {
      padding: 6px 4px;
      border-bottom: 1.5px solid #d1c8bd;
      font-weight: 700;
      color: #4b5563;
      text-align: left;
    }
    .receipt-table td {
      padding: 6px 4px;
      border-bottom: 1px solid #f3f0ea;
    }
    .row-highlight td {
      background: #faf8f5;
      color: #111827;
      font-weight: 600;
    }
    .row-highlight-accent td {
      background: #fdfbf7;
      color: #496883;
      font-weight: 700;
    }
    .row-balanced td {
      color: #16a34a;
      background: #f0fdf4;
    }
    .row-diff td {
      color: #dc2626;
      background: #fef2f2;
    }
    .receipt-reason-box,
    .receipt-note-box {
      margin-top: 8px;
      padding: 8px 12px;
      border-radius: 6px;
      font-size: 9.5pt;
      break-inside: avoid;
      page-break-inside: avoid;
    }
    .receipt-reason-box {
      background: #fffbeb;
      border: 1px solid #fef3c7;
      color: #92400e;
    }
    .receipt-note-box {
      background: #f9fafb;
      border: 1px solid #e5e7eb;
      color: #4b5563;
    }
    .receipt-reason-box p,
    .receipt-note-box p {
      margin: 4px 0 0;
    }
    .receipt-invoices-wrap {
      margin: 14px 0 12px;
      background: #faf8f5;
      border: 1px solid #e7ded4;
      border-radius: 8px;
      padding: 10px 12px;
    }
    .receipt-section-subtitle {
      font-size: 9.5pt;
      font-weight: 700;
      color: #496883;
      margin-bottom: 8px;
      text-transform: uppercase;
      letter-spacing: 0.5px;
    }
    .receipt-inner-table {
      width: 100%;
      border-collapse: collapse;
      font-size: 9.5pt;
    }
    .receipt-inner-table thead {
      display: table-header-group;
    }
    .receipt-inner-table tr {
      break-inside: avoid;
      page-break-inside: avoid;
    }
    .receipt-inner-table th {
      background: #efe8df;
      color: #493b2f;
      padding: 6px 8px;
      text-align: left;
      font-size: 8.5pt;
      font-weight: 700;
    }
    .receipt-inner-table td {
      padding: 6px 8px;
      border-bottom: 1px solid #eee8e0;
    }
    .receipt-empty-row {
      text-align: center;
      color: #8c979d;
      padding: 12px !important;
    }
    .text-muted {
      color: #64748b;
    }
    .font-bold {
      font-weight: 700;
    }
    .badge-mini-pay {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      padding: 2px 6px;
      border-radius: 4px;
      background: #e0f2fe;
      color: #0369a1;
      font-size: 8.5pt;
      font-weight: 600;
      white-space: nowrap;
    }
    .receipt-signatures {
      display: flex;
      justify-content: space-between;
      margin-top: 14mm;
      padding-top: 8px;
      break-inside: avoid;
      page-break-inside: avoid;
    }
    .sig-col {
      text-align: center;
      display: flex;
      flex-direction: column;
      align-items: center;
      width: 45%;
      font-size: 9.5pt;
    }
    .sig-col strong {
      color: #111827;
      font-weight: 700;
    }
    .sig-col span {
      font-size: 8.5pt;
      color: #6b7280;
    }
    .sig-col em {
      font-style: normal;
      font-weight: 600;
      color: #374151;
    }
    .sig-space {
      height: 18mm;
    }
  </style>
</head>
<body>
  <div class="receipt-container">
    <div class="receipt-header">
      <h2 class="receipt-brand">FF T-SHIRT</h2>
      <p class="receipt-subtitle">BIÊN BẢN BÀN GIAO CA LÀM VIỆC</p>
      <div class="receipt-code">Mã giao ca: <strong>${escapeHtml(maGiaoCa)}</strong></div>
    </div>

    <div class="receipt-divider"></div>

    <div class="receipt-meta-grid">
      <div class="receipt-meta-row">
        <span class="meta-label">Ca làm việc:</span>
        <strong class="meta-val">${escapeHtml(tenCa)}</strong>
      </div>
      <div class="receipt-meta-row">
        <span class="meta-label">Người giao ca:</span>
        <strong class="meta-val">${escapeHtml(nguoiGiao)}</strong>
      </div>
      <div class="receipt-meta-row">
        <span class="meta-label">Người nhận ca:</span>
        <strong class="meta-val">${escapeHtml(nguoiNhan)}</strong>
      </div>
      <div class="receipt-meta-row">
        <span class="meta-label">Thời gian mở ca:</span>
        <span class="meta-val">${escapeHtml(thoiGianMo)}</span>
      </div>
      <div class="receipt-meta-row">
        <span class="meta-label">Thời gian kết ca:</span>
        <span class="meta-val">${escapeHtml(thoiGianKet)}</span>
      </div>
      <div class="receipt-meta-row">
        <span class="meta-label">Trạng thái:</span>
        <span class="meta-val">${escapeHtml(trangThaiText)}</span>
      </div>
    </div>

    <div class="receipt-divider"></div>

    <table class="receipt-table">
      <thead>
        <tr>
          <th>KHOẢN MỤC</th>
          <th style="text-align: right">SỐ TIỀN</th>
        </tr>
      </thead>
      <tbody>
        <tr><td>1. Tiền mặt đầu ca</td><td style="text-align: right">${escapeHtml(formatCurrency(dauCa))}</td></tr>
        <tr><td>2. Tiền mặt thu bán trong ca</td><td style="text-align: right">${escapeHtml(formatCurrency(thuCa))}</td></tr>
        <tr><td>3. Tiền chuyển khoản / quẹt thẻ</td><td style="text-align: right">${escapeHtml(formatCurrency(chuyenKhoan))}</td></tr>
        <tr><td>4. Tiền chi từ két trong ca</td><td style="text-align: right">-${escapeHtml(formatCurrency(chiCa))}</td></tr>
        <tr class="row-highlight"><td><strong>5. Tiền mặt dự kiến két</strong></td><td style="text-align: right"><strong>${escapeHtml(formatCurrency(duKien))}</strong></td></tr>
        <tr class="row-highlight-accent"><td><strong>6. Tiền mặt thực tế đếm cuối ca</strong></td><td style="text-align: right"><strong>${escapeHtml(cuoiCaText)}</strong></td></tr>
        <tr class="${chenhLechClass}"><td><strong>7. Chênh lệch (Thực tế - Dự kiến)</strong></td><td style="text-align: right"><strong>${escapeHtml(chenhLechText)}</strong></td></tr>
      </tbody>
    </table>

    ${reasonHtml}
    ${noteHtml}

    <div class="receipt-invoices-wrap">
      <div class="receipt-section-subtitle">HÓA ĐƠN BÁN TRONG CA (${invoices.length} ĐƠN)</div>
      <table class="receipt-inner-table">
        <thead>
          <tr>
            <th style="width: 40px; text-align: center">STT</th>
            <th style="width: 110px">MÃ HĐ</th>
            <th>KHÁCH HÀNG</th>
            <th style="width: 140px; text-align: center">HÌNH THỨC</th>
            <th style="text-align: right; width: 120px">TỔNG TIỀN</th>
          </tr>
        </thead>
        <tbody>
          ${invoiceRowsHtml}
        </tbody>
      </table>
    </div>

    <div class="receipt-signatures">
      <div class="sig-col">
        <strong>NGƯỜI GIAO CA</strong>
        <span>(Ký, ghi rõ họ tên)</span>
        <div class="sig-space"></div>
        <em>${escapeHtml(shift.nhanVien?.tenNhanVien || '')}</em>
      </div>
      <div class="sig-col">
        <strong>NGƯỜI NHẬN CA</strong>
        <span>(Ký, ghi rõ họ tên)</span>
        <div class="sig-space"></div>
        <em>${escapeHtml(shift.nhanVienNhan?.tenNhanVien || '..............................')}</em>
      </div>
    </div>
  </div>
</body>
</html>`

  const existingFrame = document.getElementById('shift-receipt-print-frame')
  if (existingFrame && existingFrame.parentNode) {
    existingFrame.parentNode.removeChild(existingFrame)
  }

  const iframe = document.createElement('iframe')
  iframe.id = 'shift-receipt-print-frame'
  iframe.style.position = 'fixed'
  iframe.style.right = '0'
  iframe.style.bottom = '0'
  iframe.style.width = '0'
  iframe.style.height = '0'
  iframe.style.border = '0'
  iframe.style.visibility = 'hidden'
  document.body.appendChild(iframe)

  const doc = iframe.contentDocument || iframe.contentWindow?.document
  if (!doc) return
  doc.open()
  doc.write(html)
  doc.close()

  setTimeout(() => {
    const win = iframe.contentWindow
    if (!win) return
    win.onafterprint = () => {
      if (iframe.parentNode) {
        iframe.parentNode.removeChild(iframe)
      }
    }
    win.focus()
    win.print()
  }, 150)
}
