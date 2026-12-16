<script setup>
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import api from '@/api'
import {
  cartItems,
  cartSubtotal,
  clearCart,
  getCheckoutItems,
  getCheckoutVoucher,
  removeMultipleFromCart,
  resolveProductImageUrl,
  NEUTRAL_PRODUCT_PLACEHOLDER
} from '@/utils/luuTruGioHang.js'
import { formatCurrency } from '@/utils/dinhDang.js'
import { currentClientUser, isClientLoggedIn } from '@/utils/taiKhoanKhachHang.js'
import { createBrandedQrDataUrl } from '@/utils/brandedQr.js'
import { showAppToast } from '@/utils/thongBaoDialog.js'
import { getShippingConfig, calculateGhnShippingFee, invalidateShippingConfigCache } from '@/services/ghnService.js'
import SoDiaChiGiaoHang from '@/components/ThanhToan/SoDiaChiGiaoHang.vue'
import PhuongThucThanhToan from '@/components/ThanhToan/PhuongThucThanhToan.vue'
import XemLaiDonHang from '@/components/ThanhToan/XemLaiDonHang.vue'
import GhnLogoBadge from '@/components/GhnLogoBadge.vue'

const router = useRouter()

// 1. Địa chỉ đã lưu (tải động theo tài khoản người dùng đăng nhập)
const savedAddresses = ref([])
const selectedAddressId = ref(null)
const isCustomAddress = ref(false)

// Form người nhận
const customerName = ref('')
const customerPhone = ref('')
const customerEmail = ref('')
const selectedProvince = ref('')
const selectedDistrict = ref('')
const selectedWard = ref('')
const streetAddress = ref('')
const orderNote = ref('')

// Phương thức thanh toán: 'COD' | 'VNPAY'
const paymentMethod = ref('COD')

const onSelectSavedAddress = (addr) => {
  if (!addr) return
  selectedAddressId.value = addr.id
  isCustomAddress.value = false
  if (addr.name) customerName.value = addr.name
  if (addr.phone) customerPhone.value = addr.phone
  selectedProvince.value = addr.province || ''
  selectedDistrict.value = addr.district || ''
  selectedWard.value = addr.ward || ''
  streetAddress.value = addr.street || ''
}

const selectCustomAddress = () => {
  selectedAddressId.value = null
  isCustomAddress.value = true
  streetAddress.value = ''
  selectedProvince.value = ''
  selectedDistrict.value = ''
  selectedWard.value = ''
}

const handleOpenLogin = () => {
  window.dispatchEvent(new CustomEvent('open-client-login'))
}

// Tải thông tin người nhận & danh sách địa chỉ đã lưu
const loadCustomerData = async () => {
  if (isClientLoggedIn.value && currentClientUser.value) {
    customerName.value = currentClientUser.value.name || ''
    customerPhone.value = currentClientUser.value.phone || ''
    customerEmail.value = currentClientUser.value.email || ''

    const customerId = currentClientUser.value.id
    if (customerId) {
      try {
        const res = await api.get(`/api/khach-hang/${customerId}/dia-chi`)
        const list = Array.isArray(res.data) ? res.data : []
        if (list && list.length > 0) {
          savedAddresses.value = list.map(item => ({
            id: item.id,
            name: currentClientUser.value.name || '',
            phone: currentClientUser.value.phone || '',
            address: [item.diaChiCuThe, item.phuong, item.huyen, item.thanhPho].filter(Boolean).join(', '),
            province: item.thanhPho || '',
            district: item.huyen || '',
            ward: item.phuong || '',
            street: item.diaChiCuThe || '',
            macDinh: !!item.macDinh
          }))

          const defaultAddr = savedAddresses.value.find(a => a.macDinh) || savedAddresses.value[0]
          if (defaultAddr) {
            onSelectSavedAddress(defaultAddr)
          }
          return
        }
      } catch (err) {
        console.warn('Không thể tải sổ địa chỉ khách hàng:', err)
      }
    }

    // Đã đăng nhập nhưng chưa có địa chỉ lưu
    savedAddresses.value = []
    selectedAddressId.value = null
    isCustomAddress.value = true
    selectedProvince.value = ''
    selectedDistrict.value = ''
    selectedWard.value = ''
    streetAddress.value = ''
  } else {
    // Khách hàng mua hàng khi không đăng nhập:
    // Để trống toàn bộ để khách tự nhập bên thông tin người nhận
    savedAddresses.value = []
    selectedAddressId.value = null
    isCustomAddress.value = true
    customerName.value = ''
    customerPhone.value = ''
    customerEmail.value = ''
    selectedProvince.value = ''
    selectedDistrict.value = ''
    selectedWard.value = ''
    streetAddress.value = ''
  }
}

onMounted(async () => {
  window.addEventListener('shipping-config-updated', handleShippingConfigUpdated)
  window.addEventListener('focus', handleShippingConfigUpdated)
  await refreshCheckoutShippingConfig()
  await loadCustomerData()
  await loadVouchers()
  await updateCheckoutShippingFee()
})

onUnmounted(() => {
  window.removeEventListener('shipping-config-updated', handleShippingConfigUpdated)
  window.removeEventListener('focus', handleShippingConfigUpdated)
  stopPaymentPolling()
  stopVnpayTracking()
})

watch(isClientLoggedIn, () => {
  loadCustomerData()
})

const fullDeliveryAddress = computed(() => {
  const parts = [
    streetAddress.value,
    selectedWard.value,
    selectedDistrict.value,
    selectedProvince.value
  ].filter(Boolean)
  return parts.join(', ') || 'Chưa có địa chỉ cụ thể'
})

// Danh sách sản phẩm thanh toán (hỗ trợ chọn lọc từ giỏ hàng hoặc mặc định toàn bộ)
const activeCheckoutItems = computed(() => {
  const custom = getCheckoutItems()
  const rawList = (custom && custom.length > 0) ? custom : cartItems.value
  return rawList.filter(item => {
    if (item.trangThai != null && Number(item.trangThai) === 0) return false
    if (item.productTrangThai != null && Number(item.productTrangThai) === 0) return false
    return true
  })
})

const checkoutOriginalSubtotal = computed(() => {
  return activeCheckoutItems.value.reduce((sum, item) => {
    const orig = Number(item.originalPrice || item.price || 0)
    return sum + orig * item.quantity
  }, 0)
})

const promotionDiscount = computed(() => {
  return Math.max(0, checkoutOriginalSubtotal.value - checkoutSubtotal.value)
})

const checkoutSubtotal = computed(() => {
  return activeCheckoutItems.value.reduce((sum, item) => {
    const p = item.discountPrice != null && item.discountPrice > 0 ? item.discountPrice : item.price
    return sum + p * item.quantity
  }, 0)
})

// Quản lý Voucher & Khuyến mãi Online
const availableVouchers = ref([])
const showVoucherModal = ref(false)
const appliedVoucher = ref(getCheckoutVoucher())
const initialVoucherSnapshots = ref({})
const showVoucherWarningModal = ref(false)
const voucherWarningData = ref(null)
const keepPreviousVoucherValue = ref(false)

const loadVouchers = async () => {
  try {
    const res = await api.get('/api/phieu-giam-gia')
    const list = Array.isArray(res.data) ? res.data : []
    const now = new Date()
    availableVouchers.value = list.filter(v => {
      if (v.trangThai != null && Number(v.trangThai) !== 1) return false
      if (v.soLuongSuDung != null && Number(v.soLuongSuDung) <= 0) return false
      if (v.ngayBatDau && new Date(v.ngayBatDau) > now) return false
      if (v.ngayKetThuc && new Date(v.ngayKetThuc) < now) return false
      return true
    }).sort((a, b) => {
      const usableA = isVoucherUsableForCheckout(a) ? 1 : 0
      const usableB = isVoucherUsableForCheckout(b) ? 1 : 0
      if (usableA !== usableB) return usableB - usableA
      const discountA = calculateVoucherDiscount(a, checkoutSubtotal.value)
      const discountB = calculateVoucherDiscount(b, checkoutSubtotal.value)
      if (discountA !== discountB) return discountB - discountA
      return Number(a.hoaDonToiThieu || 0) - Number(b.hoaDonToiThieu || 0)
    })
    initialVoucherSnapshots.value = Object.fromEntries(list.map(v => [String(v.id), JSON.parse(JSON.stringify(v))]))
    reconcileAppliedVoucher({ forceBestIfEmpty: !appliedVoucher.value })
  } catch (err) {
    console.warn('Lỗi tải danh sách voucher:', err)
  }
}

const reconcileAppliedVoucher = ({ forceBestIfEmpty = false } = {}) => {
  const best = findBestLiveVoucher(availableVouchers.value)
  if (!appliedVoucher.value) {
    if (forceBestIfEmpty && best) {
      appliedVoucher.value = toAppliedVoucher(best)
    }
    return
  }
  const liveCurrent = availableVouchers.value.find(v =>
    String(v.id) === String(appliedVoucher.value.id)
      || String(v.maPhieuGiamGia || '') === String(appliedVoucher.value.code || '')
  )
  const source = liveCurrent || appliedVoucher.value.raw || appliedVoucher.value
  const validNow = source && checkoutSubtotal.value > 0
    && Number(source.hoaDonToiThieu || 0) <= checkoutSubtotal.value
    && calculateVoucherDiscount(source, checkoutSubtotal.value) > 0
    && (!liveCurrent || isVoucherUsableForCheckout(liveCurrent))
  if (!validNow) {
    appliedVoucher.value = best ? toAppliedVoucher(best) : null
    if (!appliedVoucher.value) {
      sessionStorage.removeItem('fftshirt_checkout_voucher')
    }
  }
}

watch(checkoutSubtotal, () => {
  reconcileAppliedVoucher({ forceBestIfEmpty: false })
})

function isPercentVoucher(v) {
  if (!v) return false
  return v.loaiPhieuGiamGia === 1 || v.loaiPhieuGiamGia === '1' || v.loaiPhieuGiamGia === 'PHAN_TRAM' || v.loaiPhieuGiamGia === '%'
}

function calculateVoucherDiscount(v, subtotal) {
  if (!v || subtotal <= 0) return 0
  if (v.hoaDonToiThieu && subtotal < Number(v.hoaDonToiThieu)) return 0

  if (isPercentVoucher(v)) {
    const percent = Number(v.giaTriGiamGia || 0)
    // Phiếu phần trăm: giảm theo tỷ lệ trên tổng hàng hiện tại. giamToiDa
    // chỉ là mức trần, không phải số tiền được trừ mặc định.
    let amount = Math.round((subtotal * percent) / 100)
    if (v.giamToiDa && Number(v.giamToiDa) > 0 && amount > Number(v.giamToiDa)) {
      amount = Number(v.giamToiDa)
    }
    return Math.min(amount, subtotal)
  } else {
    return Math.min(Number(v.giaTriGiamGia || 0), subtotal)
  }
}

function formatVoucherDiscountLabel(v) {
  if (!v) return ''
  if (isPercentVoucher(v)) {
    let lbl = `${v.giaTriGiamGia}%`
    if (v.giamToiDa && Number(v.giamToiDa) > 0) {
      lbl += ` (tối đa ${formatCurrency(v.giamToiDa)})`
    }
    return lbl
  }
  return formatCurrency(v.giaTriGiamGia)
}

const voucherDiscount = computed(() => {
  if (!appliedVoucher.value) return 0
  // Voucher chuyển từ giỏ hàng có thông tin đầy đủ nằm trong `raw`. Không sử
  // dụng lại `discount` đã đóng băng vì tổng tiền có thể đã thay đổi.
  const liveVoucher = availableVouchers.value.find(v =>
    String(v.id) === String(appliedVoucher.value.id)
      || String(v.maPhieuGiamGia || '') === String(appliedVoucher.value.code || '')
  )
  const source = liveVoucher || appliedVoucher.value.raw || appliedVoucher.value
  if (source?.giaTriGiamGia != null) {
    return calculateVoucherDiscount(source, checkoutSubtotal.value)
  }
  return Math.min(Number(appliedVoucher.value.discount || 0), checkoutSubtotal.value)
})

const betterVoucherSuggestion = computed(() => {
  const subtotal = checkoutSubtotal.value
  if (!availableVouchers.value || availableVouchers.value.length === 0 || subtotal <= 0) return null
  const currentDiscount = voucherDiscount.value

  const candidates = availableVouchers.value.filter(v => {
    const minOrder = Number(v.hoaDonToiThieu || 0)
    if (minOrder <= subtotal) return false

    const potentialDiscount = calculateVoucherDiscount(v, minOrder)
    return potentialDiscount > currentDiscount
  })

  if (candidates.length === 0) return null

  candidates.sort((a, b) => {
    const diffA = Number(a.hoaDonToiThieu || 0) - subtotal
    const diffB = Number(b.hoaDonToiThieu || 0) - subtotal
    if (diffA !== diffB) return diffA - diffB
    const discA = calculateVoucherDiscount(a, Number(a.hoaDonToiThieu || 0))
    const discB = calculateVoucherDiscount(b, Number(b.hoaDonToiThieu || 0))
    return discB - discA
  })

  const bestCandidate = candidates[0]
  const neededAmount = Math.max(0, Number(bestCandidate.hoaDonToiThieu || 0) - subtotal)
  const potentialDiscount = calculateVoucherDiscount(bestCandidate, Number(bestCandidate.hoaDonToiThieu || 0))

  return {
    voucher: bestCandidate,
    code: bestCandidate.maPhieuGiamGia,
    neededAmount,
    potentialDiscount,
    discountLabel: formatVoucherDiscountLabel(bestCandidate)
  }
})

const selectVoucher = (v) => {
  if (checkoutSubtotal.value < Number(v.hoaDonToiThieu || 0)) {
    alert(`Đơn hàng chưa đạt mức tối thiểu ${formatCurrency(v.hoaDonToiThieu)} để áp dụng mã ${v.maPhieuGiamGia}!`)
    return
  }
  appliedVoucher.value = {
    id: v.id,
    code: v.maPhieuGiamGia,
    name: v.tenPhieuGiamGia,
    loaiPhieuGiamGia: v.loaiPhieuGiamGia,
    giaTriGiamGia: v.giaTriGiamGia,
    giamToiDa: v.giamToiDa,
    hoaDonToiThieu: v.hoaDonToiThieu,
    soLuongSuDung: v.soLuongSuDung,
    ngayBatDau: v.ngayBatDau,
    ngayKetThuc: v.ngayKetThuc,
    trangThai: v.trangThai,
    hinhThuc: v.hinhThuc,
    discount: calculateVoucherDiscount(v, checkoutSubtotal.value)
  }
  showVoucherModal.value = false
}

const isVoucherUsableForCheckout = (v) => {
  if (!v || Number(v.trangThai ?? 1) !== 1) return false
  if (v.soLuongSuDung != null && Number(v.soLuongSuDung) <= 0) return false
  const now = Date.now()
  if (v.ngayBatDau && new Date(v.ngayBatDau).getTime() > now) return false
  if (v.ngayKetThuc && new Date(v.ngayKetThuc).getTime() < now) return false
  if (Number(v.hoaDonToiThieu || 0) > checkoutSubtotal.value) return false
  const customerIds = Array.isArray(v.idKhachHangList) ? v.idKhachHangList.map(String) : []
  if (customerIds.length > 0) {
    const customerId = currentClientUser.value?.id
    if (!customerId || !customerIds.includes(String(customerId))) return false
  }
  return calculateVoucherDiscount(v, checkoutSubtotal.value) > 0
}

const voucherSnapshotChanged = (oldV, liveV) => {
  if (!oldV || !liveV) return true
  const oldCode = oldV.code || oldV.maPhieuGiamGia || ''
  return oldCode !== (liveV.maPhieuGiamGia || '')
    || String(oldV.name || oldV.tenPhieuGiamGia || '') !== String(liveV.tenPhieuGiamGia || '')
    || Number(oldV.loaiPhieuGiamGia ?? 0) !== Number(liveV.loaiPhieuGiamGia ?? 0)
    || Number(oldV.giaTriGiamGia ?? 0) !== Number(liveV.giaTriGiamGia ?? 0)
    || Number(oldV.giamToiDa ?? 0) !== Number(liveV.giamToiDa ?? 0)
    || Number(oldV.hoaDonToiThieu ?? 0) !== Number(liveV.hoaDonToiThieu ?? 0)
    || Number(oldV.trangThai ?? 1) !== Number(liveV.trangThai ?? 1)
    || (Number(oldV.soLuongSuDung ?? 1) <= 0) !== (Number(liveV.soLuongSuDung ?? 1) <= 0)
    || (oldV.ngayBatDau != null && String(oldV.ngayBatDau) !== String(liveV.ngayBatDau || ''))
    || (oldV.ngayKetThuc != null && String(oldV.ngayKetThuc) !== String(liveV.ngayKetThuc || ''))
}

const toAppliedVoucher = (v) => v ? ({
  id: v.id,
  code: v.maPhieuGiamGia,
  name: v.tenPhieuGiamGia,
  loaiPhieuGiamGia: v.loaiPhieuGiamGia,
  giaTriGiamGia: v.giaTriGiamGia,
  giamToiDa: v.giamToiDa,
  hoaDonToiThieu: v.hoaDonToiThieu,
  soLuongSuDung: v.soLuongSuDung,
  ngayBatDau: v.ngayBatDau,
  ngayKetThuc: v.ngayKetThuc,
  trangThai: v.trangThai,
  hinhThuc: v.hinhThuc,
  discount: calculateVoucherDiscount(v, checkoutSubtotal.value)
}) : null

const findBestLiveVoucher = (list) => list
  .filter(isVoucherUsableForCheckout)
  .sort((a, b) => calculateVoucherDiscount(b, checkoutSubtotal.value) - calculateVoucherDiscount(a, checkoutSubtotal.value))[0] || null

const openClientVoucherWarning = (reason, oldVoucher, newVoucher, oldVoucherUsable = false) => {
  voucherWarningData.value = {
    reason,
    oldVoucher,
    newVoucher,
    oldDiscount: oldVoucher ? calculateVoucherDiscount(oldVoucher, checkoutSubtotal.value) : 0,
    newDiscount: newVoucher ? calculateVoucherDiscount(newVoucher, checkoutSubtotal.value) : 0,
    oldVoucherUsable
  }
  showClientConfirmModal.value = false
  showVoucherWarningModal.value = true
}

const checkVoucherBeforeOrder = async () => {
  try {
    const res = await api.get('/api/phieu-giam-gia', { params: { _ts: Date.now() } })
    const liveList = Array.isArray(res.data) ? res.data : []
    const current = appliedVoucher.value
    const liveCurrent = current
      ? liveList.find(v => String(v.id) === String(current.id) || v.maPhieuGiamGia === current.code)
      : null
    const best = findBestLiveVoucher(liveList)

    if (current && (!liveCurrent || !isVoucherUsableForCheckout(liveCurrent))) {
      const reason = !liveCurrent
        ? `Phiếu giảm giá “${current.code}” đã bị xóa khỏi hệ thống.`
        : `Phiếu giảm giá “${current.code}” đã ngưng hoạt động, hết hạn, hết lượt sử dụng hoặc không còn đủ điều kiện.`
      openClientVoucherWarning(reason, current, best && String(best.id) !== String(current.id) ? best : null, false)
      return false
    }

    if (current && voucherSnapshotChanged(current, liveCurrent)) {
      openClientVoucherWarning(`Phiếu giảm giá “${current.code}” vừa được admin chỉnh sửa. Vui lòng kiểm tra mức giảm và điều kiện mới.`, current, liveCurrent, true)
      return false
    }

    const currentDiscount = current ? calculateVoucherDiscount(liveCurrent || current, checkoutSubtotal.value) : 0
    const bestDiscount = best ? calculateVoucherDiscount(best, checkoutSubtotal.value) : 0
    if (best && String(best.id) !== String(current?.id) && bestDiscount > currentDiscount) {
      const originalBest = initialVoucherSnapshots.value[String(best.id)] || null
      const existedAtLoad = !!originalBest
      const wasAddedOrModified = !originalBest || voucherSnapshotChanged(originalBest, best)
      if (!wasAddedOrModified) return true
      openClientVoucherWarning(
        existedAtLoad
          ? `Phiếu giảm giá “${best.maPhieuGiamGia}” hiện có mức ưu đãi tốt hơn phiếu đang dùng.`
          : `Admin vừa thêm phiếu giảm giá mới “${best.maPhieuGiamGia}” có mức ưu đãi tốt hơn cho đơn hàng.`,
        current,
        best,
        !!current
      )
      return false
    }
    return true
  } catch (error) {
    console.warn('Không thể kiểm tra lại voucher trước khi đặt hàng:', error)
    return true
  }
}

const cancelVoucherWarning = async () => {
  // Hủy cảnh báo đồng nghĩa dừng đặt hàng và quay lại checkout để khách
  // chủ động chọn lại một phiếu còn hợp lệ, không mở lại popup xác nhận.
  appliedVoucher.value = null
  keepPreviousVoucherValue.value = false
  sessionStorage.removeItem('fftshirt_checkout_voucher')
  showVoucherWarningModal.value = false
  voucherWarningData.value = null
  showClientConfirmModal.value = false
  await loadVouchers()
  showVoucherModal.value = true
}

const applyVoucherWarning = () => {
  const next = voucherWarningData.value?.newVoucher || null
  appliedVoucher.value = toAppliedVoucher(next)
  keepPreviousVoucherValue.value = false
  if (next) initialVoucherSnapshots.value[String(next.id)] = JSON.parse(JSON.stringify(next))
  if (appliedVoucher.value) {
    sessionStorage.setItem('fftshirt_checkout_voucher', JSON.stringify(appliedVoucher.value))
  } else {
    sessionStorage.removeItem('fftshirt_checkout_voucher')
  }
  showVoucherWarningModal.value = false
  voucherWarningData.value = null
  showClientConfirmModal.value = true
}

const removeAppliedVoucher = () => {
  appliedVoucher.value = null
  sessionStorage.removeItem('fftshirt_checkout_voucher')
}

const calculatedShippingFee = ref(null)
const shippingConfigState = ref({
  apDungMienPhiShip: true,
  nguongMienPhiShip: 500000,
  apDungFreeshipOnline: true,
  phiNgoaiThanhHaNoi: 30000
})
const shippingDescText = ref('')

const refreshCheckoutShippingConfig = async () => {
  try {
    shippingConfigState.value = await getShippingConfig({ forceRefresh: true })
  } catch (e) {}
}

const updateCheckoutShippingFee = async () => {
  if (!selectedProvince.value && !streetAddress.value) {
    calculatedShippingFee.value = null
    shippingDescText.value = ''
    return
  }
  try {
    const res = await calculateGhnShippingFee({
      provinceName: selectedProvince.value,
      districtName: selectedDistrict.value,
      wardName: selectedWard.value,
      fullAddress: fullDeliveryAddress.value,
      weightGram: Math.max(250, activeCheckoutItems.value.length * 250),
      insuranceValue: checkoutSubtotal.value,
      orderSubtotal: checkoutSubtotal.value,
      channel: 'ONLINE'
    })
    if (res && res.fee != null) {
      calculatedShippingFee.value = Number(res.fee)
      shippingDescText.value = res.regionDescription || ''
    }
  } catch (e) {}
}

const handleShippingConfigUpdated = async () => {
  invalidateShippingConfigCache()
  await refreshCheckoutShippingConfig()
  await updateCheckoutShippingFee()
}

watch([selectedProvince, selectedDistrict, selectedWard, streetAddress, checkoutSubtotal], () => {
  updateCheckoutShippingFee()
})

// Tính tiền
const shippingFee = computed(() => {
  if (checkoutSubtotal.value === 0 || appliedVoucher.value?.code === 'FREESHIP') return 0
  if (calculatedShippingFee.value != null) return calculatedShippingFee.value
  const cfg = shippingConfigState.value
  if (
    cfg &&
    cfg.apDungMienPhiShip !== false &&
    cfg.apDungFreeshipOnline !== false &&
    checkoutSubtotal.value >= Number(cfg.nguongMienPhiShip ?? 500000)
  ) {
    return 0
  }
  return Number(cfg?.phiNgoaiThanhHaNoi ?? 30000)
})

const finalTotal = computed(() => {
  return Math.max(0, checkoutSubtotal.value - voucherDiscount.value + shippingFee.value)
})

// Trạng thái đặt hàng
const submitting = ref(false)
const orderSuccess = ref(false)
const createdOrder = ref(null)
const emptyCartWarning = ref(false)
const copySuccess = ref(false)

// Đối tượng lưu trữ lỗi của từng trường nhập liệu (Báo đỏ bên dưới)
const errors = ref({
  customerName: '',
  customerPhone: '',
  customerEmail: '',
  selectedProvince: '',
  selectedWard: '',
  streetAddress: ''
})

const clearFieldError = (fieldName) => {
  if (errors.value[fieldName]) {
    errors.value[fieldName] = ''
  }
}

const copyOrderCode = (code) => {
  if (!code) return
  navigator.clipboard.writeText(code).then(() => {
    copySuccess.value = true
    setTimeout(() => {
      copySuccess.value = false
    }, 2000)
  })
}

const goToOrderDetail = () => {
  orderSuccess.value = false
  const code = createdOrder.value?.maHoaDon
  if (isClientLoggedIn.value && currentClientUser.value?.id) {
    router.push(code ? `/don-hang?code=${code}` : '/don-hang')
    return
  }
  if (createdOrder.value?.maHoaDon) {
    router.push(`/tra-cuu?code=${createdOrder.value.maHoaDon}`)
  } else {
    router.push('/tra-cuu')
  }
}

const goToShop = () => {
  orderSuccess.value = false
  router.push('/cua-hang')
}

const validateForm = () => {
  let isValid = true
  errors.value = {
    customerName: '',
    customerPhone: '',
    customerEmail: '',
    selectedProvince: '',
    selectedWard: '',
    streetAddress: ''
  }

  // 1. Kiểm tra họ tên
  const name = (customerName.value || '').trim()
  if (!name) {
    errors.value.customerName = 'Vui lòng điền họ và tên người nhận'
    isValid = false
  } else if (name.length < 2) {
    errors.value.customerName = 'Họ và tên người nhận phải có ít nhất 2 ký tự'
    isValid = false
  }

  // 2. Kiểm tra số điện thoại (10 số, bắt đầu bằng 03, 05, 07, 08, 09)
  const phone = (customerPhone.value || '').trim()
  const phoneRegex = /^(0[3|5|7|8|9])+([0-9]{8})$/
  if (!phone) {
    errors.value.customerPhone = 'Vui lòng điền số điện thoại người nhận'
    isValid = false
  } else if (!phoneRegex.test(phone)) {
    errors.value.customerPhone = 'Số điện thoại không hợp lệ (gồm 10 chữ số, ví dụ: 0988776655)'
    isValid = false
  }

  // 3. Kiểm tra email
  const email = (customerEmail.value || '').trim()
  const emailRegex = /^[^s@]+@[^s@]+.[^s@]+$/
  if (!email) {
    errors.value.customerEmail = 'Vui lòng điền địa chỉ email để nhận hóa đơn điện tử'
    isValid = false
  } else if (!emailRegex.test(email)) {
    errors.value.customerEmail = 'Định dạng email không hợp lệ (ví dụ: contact@gmail.com)'
    isValid = false
  }

  // 4. Kiểm tra Tỉnh / Thành phố
  if (!selectedProvince.value || !selectedProvince.value.trim()) {
    errors.value.selectedProvince = 'Vui lòng chọn Tỉnh/Thành phố'
    isValid = false
  }

  // 5. Kiểm tra Phường / Xã
  if (!selectedWard.value || !selectedWard.value.trim()) {
    errors.value.selectedWard = 'Vui lòng chọn Phường/Xã'
    isValid = false
  }

  // 6. Kiểm tra Địa chỉ cụ thể
  if (!streetAddress.value || !streetAddress.value.trim()) {
    errors.value.streetAddress = 'Vui lòng nhập địa chỉ cụ thể (số nhà, ngõ/ngách, tên đường)'
    isValid = false
  }

  return isValid
}

// Modal Xác nhận đơn hàng trước khi hoàn tất
const showClientConfirmModal = ref(false)

// Modals Thanh toán Online (VietQR, MoMo)
const showVietQrModal = ref(false)
const showMoMoModal = ref(false)
const qrOrderCode = ref('')
const qrAmount = ref(0)
const qrCodeUrl = ref('')
const momoPayUrl = ref('')
const vietQrData = ref(null)
const vietQrChecking = ref(false)
const copiedField = ref('')

const copyText = (text, fieldName) => {
  if (!text && text !== 0) return
  navigator.clipboard.writeText(String(text)).then(() => {
    copiedField.value = fieldName
    setTimeout(() => {
      if (copiedField.value === fieldName) copiedField.value = ''
    }, 2000)
  })
}

const closeVietQrModal = () => {
  stopPaymentPolling()
  showVietQrModal.value = false
  const code = qrOrderCode.value || createdOrder.value?.maHoaDon
  if (isClientLoggedIn.value && currentClientUser.value?.id) {
    router.push(code ? `/don-hang?code=${code}` : '/don-hang')
  } else {
    router.push(code ? `/tra-cuu?code=${code}` : '/tra-cuu')
  }
}

// Quản lý trạng thái chờ thanh toán VNPAY
const showVnpayWaitingModal = ref(false)
const vnpayWaitingOrder = ref(null)
const vnpayPaymentUrl = ref('')
const vnpayChecking = ref(false)
let vnpayPollTimer = null
let vnpayMessageHandler = null

const stopVnpayTracking = () => {
  if (vnpayPollTimer) {
    clearInterval(vnpayPollTimer)
    vnpayPollTimer = null
  }
  if (vnpayMessageHandler) {
    window.removeEventListener('message', vnpayMessageHandler)
    vnpayMessageHandler = null
  }
}

const openVnpayPopup = (url) => {
  const targetUrl = url || vnpayPaymentUrl.value
  if (!targetUrl) return
  const width = 850
  const height = 750
  const left = Math.max(0, (window.screen.width - width) / 2)
  const top = Math.max(0, (window.screen.height - height) / 2)
  window.open(
    targetUrl,
    'VNPayPaymentPopup',
    `width=${width},height=${height},top=${top},left=${left},resizable=yes,scrollbars=yes,status=yes`
  )
}

const onVnpaySuccess = (orderCode) => {
  stopVnpayTracking()
  showVnpayWaitingModal.value = false
  alert(`Thanh toán VNPAY thành công cho đơn hàng #${orderCode}!`)
  if (isClientLoggedIn.value && currentClientUser.value?.id) {
    router.push(`/don-hang?code=${orderCode}`)
  } else {
    router.push(`/tra-cuu?code=${orderCode}`)
  }
}

const checkVnpayStatus = async (isManual = false) => {
  const code = vnpayWaitingOrder.value?.maHoaDon
  if (!code) return
  if (isManual) vnpayChecking.value = true
  try {
    const res = await api.get(`/api/hoa-don/code/${code}`)
    if (res.data && Number(res.data.trangThaiThanhToan) === 1) {
      onVnpaySuccess(code)
      return
    }
    if (isManual) {
      alert('Hệ thống chưa ghi nhận thanh toán. Vui lòng thử lại sau khi hoàn tất chuyển khoản!')
    }
  } catch (err) {
    if (isManual) {
      alert('Chưa thể kiểm tra trạng thái lúc này. Vui lòng thử lại sau!')
    }
  } finally {
    if (isManual) vnpayChecking.value = false
  }
}

const skipVnpayWaitingAndNavigate = () => {
  const code = vnpayWaitingOrder.value?.maHoaDon
  stopVnpayTracking()
  showVnpayWaitingModal.value = false
  if (code) {
    if (isClientLoggedIn.value && currentClientUser.value?.id) {
      router.push(`/don-hang?code=${code}`)
    } else {
      router.push(`/tra-cuu?code=${code}`)
    }
  }
}
let paymentPollTimer = null

const stopPaymentPolling = () => {
  if (paymentPollTimer) {
    clearInterval(paymentPollTimer)
    paymentPollTimer = null
  }
}

const startPaymentPolling = (maHoaDon) => {
  stopPaymentPolling()
  stopVnpayTracking()
  paymentPollTimer = setInterval(async () => {
    try {
      const res = await api.get(`/api/payment/check-status/${maHoaDon}`)
      if (res.data && res.data.daThanhToan) {
        stopPaymentPolling()
  stopVnpayTracking()
        showVietQrModal.value = false
        showMoMoModal.value = false
        orderSuccess.value = true
      }
    } catch (e) {}
  }, 3000)
}

const handleConfirmTransferManual = async () => {
  const code = qrOrderCode.value || createdOrder.value?.maHoaDon
  if (!code) return
  vietQrChecking.value = true
  try {
    const res = await api.get(`/api/payment/check-status/${code}`)
    if (res.data && res.data.daThanhToan) {
      stopPaymentPolling()
      showVietQrModal.value = false
      orderSuccess.value = true
      return
    }
    // Khách không được tự đánh dấu đơn là đã thanh toán (API confirm-transfer chỉ dành cho nhân viên).
    // Đơn được ghi nhận đã thanh toán khi webhook ngân hàng báo tiền về, khi quét QR demo,
    // hoặc khi nhân viên cửa hàng xác nhận.
    stopPaymentPolling()
    showVietQrModal.value = false
    orderSuccess.value = true
    showAppToast(
      'Đơn hàng đang chờ cửa hàng xác nhận thanh toán. Trạng thái sẽ tự cập nhật khi cửa hàng nhận được tiền.',
      'info',
      6000,
      'Đã ghi nhận yêu cầu'
    )
  } catch (err) {
    stopPaymentPolling()
    showVietQrModal.value = false
    orderSuccess.value = true
  } finally {
    vietQrChecking.value = false
  }
}

const handleOpenConfirmModal = async () => {
  emptyCartWarning.value = false

  if (activeCheckoutItems.value.length === 0) {
    emptyCartWarning.value = true
    window.scrollTo({ top: 0, behavior: 'smooth' })
    return
  }

  if (!validateForm()) {
    setTimeout(() => {
      const firstErr = document.querySelector('.input-error')
      if (firstErr) {
        firstErr.scrollIntoView({ behavior: 'smooth', block: 'center' })
        firstErr.focus()
      }
    }, 100)
    return
  }

  const discontinuedItems = activeCheckoutItems.value.filter(i => 
    (i.trangThai != null && Number(i.trangThai) === 0) || 
    (i.productTrangThai != null && Number(i.productTrangThai) === 0)
  )
  if (discontinuedItems.length > 0) {
    alert(`Sản phẩm "${discontinuedItems[0].productName}" hiện đã ngừng kinh doanh. Vui lòng quay lại giỏ hàng để xóa/cập nhật!`)
    return
  }

  const outOfStockItems = activeCheckoutItems.value.filter(i => (i.maxStock != null ? i.maxStock : 99) <= 0)
  if (outOfStockItems.length > 0) {
    alert(`Sản phẩm "${outOfStockItems[0].productName}" hiện đã hết hàng trong kho. Vui lòng quay lại giỏ hàng để cập nhật!`)
    return
  }

  if (!await checkVoucherBeforeOrder()) return
  showClientConfirmModal.value = true
}

const handleConfirmPlaceOrder = async () => {
  if (submitting.value) return
  submitting.value = true

  try {
    const checkoutAmount = Math.round(Number(finalTotal.value))
    const purchasedIds = activeCheckoutItems.value.map(i => i.variantId)

    const payload = {
      idKhachHang: isClientLoggedIn.value && currentClientUser.value?.id ? currentClientUser.value.id : null,
      idPhieuGiamGia: appliedVoucher.value?.id || null,
      tenKhachHang: customerName.value.trim(),
      soDienThoai: customerPhone.value.trim(),
      email: customerEmail.value.trim(),
      diaChiNhanHang: fullDeliveryAddress.value,
      ghiChu: orderNote.value.trim(),
      phuongThucThanhToan: paymentMethod.value,
      donViVanChuyen: 'Giao Hàng Nhanh (GHN)',
      tongTien: Math.round(Number(checkoutSubtotal.value)),
      phiVanChuyen: shippingFee.value,
      giamGia: voucherDiscount.value,
      giuVoucherCu: keepPreviousVoucherValue.value,
      chiTiet: activeCheckoutItems.value.map(i => ({
        idChiTietSanPham: i.variantId,
        soLuong: i.quantity,
        donGia: i.discountPrice > 0 ? i.discountPrice : i.price
      }))
    }

    const res = await api.post('/api/hoa-don/dat-hang-online', payload)
    const savedOrder = res.data
    createdOrder.value = savedOrder
    showClientConfirmModal.value = false

    // Dọn dẹp giỏ hàng
    removeMultipleFromCart(purchasedIds)

    sessionStorage.removeItem('fftshirt_checkout_items')
    sessionStorage.removeItem('fftshirt_checkout_voucher')

    // 1. Chuyển khoản VietQR (Napas 247)
    if (paymentMethod.value === 'VIETQR') {
      const orderCode = savedOrder.maHoaDon
      const orderTotal = Math.max(0, Math.round(Number(savedOrder?.tienSauGiamGia || savedOrder?.tongTien || checkoutAmount)))
      qrOrderCode.value = orderCode
      qrAmount.value = orderTotal

      try {
        const tfRes = await api.get('/api/payment/transfer-info', {
          params: { maHoaDon: orderCode, soTien: orderTotal },
          timeout: 8000
        })
        vietQrData.value = tfRes.data
      } catch (e) {
        console.warn('Lỗi lấy thông tin VietQR:', e)
        vietQrData.value = {
          maHoaDon: orderCode,
          soTien: orderTotal,
          nganHang: 'MB Bank (Ngân hàng Quân Đội)',
          soTaiKhoan: '0988888888',
          tenChuTaiKhoan: 'FF TSHIRT VIETNAM',
          noiDungChuyenKhoan: `FFTSHIRT ${orderCode}`,
          vietQrUrl: ''
        }
      }
      const demoQuery = new URLSearchParams({ code: orderCode, amount: String(orderTotal) }).toString()
      const demoUrl = `${window.location.origin}/thanh-toan/vietqr-demo?${demoQuery}`
      vietQrData.value = {
        ...(vietQrData.value || {}),
        vietQrUrl: await createBrandedQrDataUrl(demoUrl, 'vietqr')
      }
      showVietQrModal.value = true
      startPaymentPolling(orderCode)
      return
    }

    // 2. Cổng VNPAY (Chuyển khoản / Quét QR)
    if (paymentMethod.value === 'VNPAY') {
      const vnpAmount = Math.max(1, Math.round(Number(savedOrder?.tienSauGiamGia || savedOrder?.tongTien || checkoutAmount)))
      const vnpPayload = {
        orderCode: savedOrder.maHoaDon,
        amount: vnpAmount,
        orderInfo: `Thanh toan don hang ${savedOrder.maHoaDon}`
      }
      const vnpRes = await api.post('/api/vnpay/create-payment', vnpPayload)
      if (vnpRes.data && vnpRes.data.paymentUrl) {
        const width = 850
        const height = 750
        const left = Math.max(0, (window.screen.width - width) / 2)
        const top = Math.max(0, (window.screen.height - height) / 2)
        window.open(
          vnpRes.data.paymentUrl,
          'VNPayPaymentPopup',
          `width=${width},height=${height},top=${top},left=${left},resizable=yes,scrollbars=yes,status=yes`
        )
        vnpayPaymentUrl.value = vnpRes.data.paymentUrl
        vnpayWaitingOrder.value = savedOrder
        showVnpayWaitingModal.value = true
        stopVnpayTracking()
        vnpayMessageHandler = (event) => {
          if (event.data && (event.data.type === 'VNPAY_PAID_SUCCESS' || event.data.type === 'VNPAY_PAYMENT_RESULT')) {
            if (event.data.type === 'VNPAY_PAID_SUCCESS' || event.data.success) {
              onVnpaySuccess(savedOrder.maHoaDon)
            }
          }
        }
        window.addEventListener('message', vnpayMessageHandler)
        vnpayPollTimer = setInterval(() => {
          checkVnpayStatus(false)
        }, 2500)
        return
        if (isClientLoggedIn.value && currentClientUser.value?.id) {
          router.push(`/don-hang?code=${savedOrder.maHoaDon}`)
        } else {
          router.push(`/tra-cuu?code=${savedOrder.maHoaDon}`)
        }
        return
      }
    }

    // 2. Mặc định COD
    orderSuccess.value = true
    window.scrollTo({ top: 0, behavior: 'smooth' })
  } catch (err) {
    console.error('Lỗi đặt hàng:', err)
    alert(err.response?.data?.message || 'Không thể hoàn tất đơn hàng. Vui lòng thử lại sau!')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="checkout-page-wrap">
    <!-- Tiêu đề trang thanh toán -->
    <div class="checkout-heading-bar">
      <div class="container-client">
        <h1 class="page-title">Thanh Toán Đơn Hàng</h1>
        <p class="page-sub">Kiểm tra thông tin giao nhận và xác nhận đặt mua các sản phẩm tuyển chọn.</p>
      </div>
    </div>

    <div class="container-client checkout-body-container">
      <!-- CẢNH BÁO GIỎ HÀNG TRỐNG -->
      <div v-if="emptyCartWarning" class="empty-cart-alert">
        <span class="alert-icon">⚠️</span>
        <div class="alert-content">
          <strong>Giỏ hàng của bạn đang trống!</strong>
          <p>Vui lòng thêm sản phẩm vào giỏ hàng trước khi xác nhận đặt hàng.</p>
        </div>
        <router-link to="/cua-hang" class="btn-shop-now-alert">Đến Cửa Hàng &rarr;</router-link>
      </div>

      <!-- BẢNG THÔNG BÁO (POPUP MODAL) ĐẶT HÀNG THÀNH CÔNG -->
      <transition name="modal-fade">
        <div
          v-if="orderSuccess"
          class="order-modal-backdrop"
          @click.self="goToOrderDetail"
        >
          <div class="order-modal-dialog">
            <button class="modal-close-x" @click="goToOrderDetail" title="Đóng">&times;</button>

            <!-- Huy hiệu tích xanh animated -->
            <div class="success-icon-wrap">
              <svg class="checkmark-svg" viewBox="0 0 52 52">
                <circle class="checkmark-circle" cx="26" cy="26" r="25" fill="none"/>
                <path class="checkmark-check" fill="none" d="M14.1 27.2l7.1 7.2 16.7-16.8"/>
              </svg>
            </div>

            <h2 class="modal-success-title">🎉 Đặt Hàng Thành Công!</h2>
            <p class="modal-success-subtitle">
              Cảm ơn quý khách <strong>{{ customerName }}</strong> đã mua sắm tại <strong>FF T-Shirt</strong>.<br />
              Đơn hàng của bạn đã được ghi nhận trên hệ thống và nhân viên sẽ liên hệ xác nhận trong thời gian sớm nhất.
            </p>

            <!-- Thẻ tóm tắt thông tin đơn hàng vừa đặt -->
            <div class="modal-summary-box">
              <div class="modal-code-row">
                <div>
                  <span class="label">Mã đơn hàng:</span>
                  <strong class="code-val">#{{ createdOrder?.maHoaDon }}</strong>
                </div>
                <button class="btn-copy-mini" @click="copyOrderCode(createdOrder?.maHoaDon)">
                  {{ copySuccess ? '✓ Đã chép' : '📋 Sao chép mã' }}
                </button>
              </div>

              <div class="modal-summary-details">
                <div class="sum-row">
                  <span class="sum-label">👤 Người nhận:</span>
                  <span class="sum-val font-semibold">{{ customerName }} • {{ customerPhone }}</span>
                </div>
                <div class="sum-row" v-if="customerEmail">
                  <span class="sum-label">📧 Email:</span>
                  <span class="sum-val">{{ customerEmail }}</span>
                </div>
                <div class="sum-row">
                  <span class="sum-label">📍 Địa chỉ nhận hàng:</span>
                  <span class="sum-val">{{ fullDeliveryAddress }}</span>
                </div>
                <div class="sum-row">
                  <span class="sum-label">💳 Phương thức:</span>
                  <span class="sum-val font-semibold">
                    {{ paymentMethod === 'VNPAY' ? 'Cổng thanh toán VNPAY' : (paymentMethod === 'VIETQR' ? 'Chuyển khoản VietQR (Napas 247)' : 'Thanh toán khi nhận hàng (COD)') }}
                  </span>
                </div>
                <div class="sum-row sum-total-row">
                  <span class="sum-label">💵 Tổng tiền thanh toán:</span>
                  <strong class="sum-val text-price">{{ formatCurrency(finalTotal) }}</strong>
                </div>
              </div>

              <!-- Ghi chú nhận hàng COD -->
              <div v-if="paymentMethod === 'COD'" class="modal-delivery-tip">
                🚚 <strong>Lưu ý nhận hàng:</strong> Đơn hàng sẽ được nhân viên FF T-Shirt gọi điện xác nhận và gửi tới bạn. Quý khách vui lòng kiểm tra sản phẩm và thanh toán tiền mặt trực tiếp cho shipper khi nhận hàng.
              </div>
            </div>

            <div class="modal-action-buttons">
              <button class="btn-modal-primary" @click="goToOrderDetail">
                📄 Xem Chi Tiết Đơn Hàng
              </button>
              <button class="btn-modal-secondary" @click="goToShop">
                🛍️ Tiếp Tục Mua Sắm &rarr;
              </button>
            </div>
          </div>
        </div>
      </transition>

      <!-- FORM THANH TOÁN CHÍNH -->
      <div class="checkout-split-layout">
        <!-- CỘT TRÁI: ĐỊA CHỈ & HÌNH THỨC THANH TOÁN (COMPONENT TÁCH BIỆT) -->
        <div class="left-form-column">
          <!-- 1. Sổ địa chỉ & Form người nhận -->
          <SoDiaChiGiaoHang
            :saved-addresses="savedAddresses"
            :selected-address-id="selectedAddressId"
            :is-custom-address="isCustomAddress"
            :is-logged-in="isClientLoggedIn"
            :errors="errors"
            v-model:customer-name="customerName"
            v-model:customer-phone="customerPhone"
            v-model:customer-email="customerEmail"
            v-model:selected-province="selectedProvince"
            v-model:selected-ward="selectedWard"
            v-model:street-address="streetAddress"
            :full-delivery-address="fullDeliveryAddress"
            @selectSavedAddress="onSelectSavedAddress"
            @selectCustomAddress="selectCustomAddress"
            @openLoginModal="handleOpenLogin"
            @clearError="clearFieldError"
          />

          <!-- 2. Phương thức thanh toán -->
          <PhuongThucThanhToan
            v-model:payment-method="paymentMethod"
          />
        </div>

        <!-- CỘT PHẢI: XEM LẠI ĐƠN HÀNG, TỔNG TIỀN, NÚT XÁC NHẬN (COMPONENT TÁCH BIỆT) -->
        <XemLaiDonHang
          :cart-items="activeCheckoutItems"
          :cart-subtotal="checkoutSubtotal"
          :shipping-fee="shippingFee"
          :voucher-discount="voucherDiscount"
          :applied-voucher="appliedVoucher"
          :voucher-suggestion="betterVoucherSuggestion"
          :final-total="finalTotal"
          v-model:order-note="orderNote"
          :submitting="submitting"
          @placeOrder="handleOpenConfirmModal"
          @openVoucherModal="showVoucherModal = true"
          @removeVoucher="removeAppliedVoucher"
        />
      </div>
    </div>

    <!-- ==========================================================
         MODAL 1: CHỌN MÃ GIẢM GIÁ (VOUCHER)
    ========================================================== -->
    <transition name="modal-fade">
      <div v-if="showVoucherModal" class="order-modal-backdrop" @click.self="showVoucherModal = false">
        <div class="voucher-modal-dialog">
          <div class="vmodal-header">
            <h3 class="vmodal-title">🎟️ Chọn Phiếu Giảm Giá</h3>
            <button class="modal-close-x" @click="showVoucherModal = false">&times;</button>
          </div>

          <div class="vmodal-body">
            <div v-if="availableVouchers.length === 0" class="vmodal-empty">
              <span>Hiện tại chưa có mã giảm giá nào đang áp dụng.</span>
            </div>

            <div v-else class="vmodal-list">
              <div
                v-for="v in availableVouchers"
                :key="v.id"
                class="vmodal-item"
                :class="{
                  'is-active': appliedVoucher && (appliedVoucher.id === v.id || appliedVoucher.code === v.maPhieuGiamGia),
                  'is-disabled': checkoutSubtotal < Number(v.hoaDonToiThieu || 0)
                }"
              >
                <div class="vitem-left">
                  <div class="vitem-tag">{{ isPercentVoucher(v) ? '%' : 'VND' }}</div>
                  <div class="vitem-info">
                    <div class="vitem-code-row">
                      <strong class="vitem-code">{{ v.maPhieuGiamGia }}</strong>
                      <span class="vitem-discount-badge">Giảm {{ formatVoucherDiscountLabel(v) }}</span>
                    </div>
                    <div class="vitem-name">{{ v.tenPhieuGiamGia }}</div>
                    <div class="vitem-condition">
                      Đơn tối thiểu: <strong>{{ formatCurrency(v.hoaDonToiThieu || 0) }}</strong>
                    </div>
                  </div>
                </div>

                <div class="vitem-right">
                  <button
                    v-if="appliedVoucher && (appliedVoucher.id === v.id || appliedVoucher.code === v.maPhieuGiamGia)"
                    type="button"
                    class="btn-vitem-applied"
                    disabled
                  >
                    ✓ Đang dùng
                  </button>
                  <button
                    v-else-if="checkoutSubtotal >= Number(v.hoaDonToiThieu || 0)"
                    type="button"
                    class="btn-vitem-apply"
                    @click="selectVoucher(v)"
                  >
                    Áp dụng
                  </button>
                  <span v-else class="vitem-not-eligible">
                    Thiếu {{ formatCurrency(Number(v.hoaDonToiThieu || 0) - checkoutSubtotal) }}
                  </span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </transition>

    <!-- Cảnh báo voucher thay đổi / hết hiệu lực / có voucher mới tốt hơn -->
    <transition name="modal-fade">
      <div v-if="showVoucherWarningModal && voucherWarningData" class="order-modal-backdrop" @click.self="cancelVoucherWarning">
        <div class="voucher-change-dialog">
          <div class="voucher-warning-head">
            <div>
              <h3>⚠ Cảnh báo: Phiếu giảm giá đã thay đổi</h3>
              <p>Kiểm tra lại ưu đãi trước khi đặt hàng</p>
            </div>
            <button class="modal-close-x" @click="cancelVoucherWarning">&times;</button>
          </div>

          <div class="voucher-warning-content">
            <div class="voucher-warning-message">
              <strong>Thông báo:</strong> {{ voucherWarningData.reason }}
              <div>Đơn hàng chưa được đặt. Nhấn Hủy để quay lại chọn phiếu tốt nhất, hoặc áp dụng phiếu mới để tiếp tục.</div>
            </div>

            <div class="voucher-compare-grid">
              <div class="voucher-compare-card old">
                <span class="compare-label">Phiếu trước đó</span>
                <template v-if="voucherWarningData.oldVoucher">
                  <strong>{{ voucherWarningData.oldVoucher.code || voucherWarningData.oldVoucher.maPhieuGiamGia }}</strong>
                  <span>{{ formatVoucherDiscountLabel(voucherWarningData.oldVoucher) }}</span>
                  <small>Đơn từ {{ formatCurrency(voucherWarningData.oldVoucher.hoaDonToiThieu || 0) }}</small>
                  <b>-{{ formatCurrency(voucherWarningData.oldDiscount) }}</b>
                </template>
                <span v-else>Chưa áp dụng phiếu</span>
              </div>

              <div class="voucher-change-arrow">→</div>

              <div class="voucher-compare-card new">
                <span class="compare-label">Phiếu áp dụng mới</span>
                <template v-if="voucherWarningData.newVoucher">
                  <strong>{{ voucherWarningData.newVoucher.maPhieuGiamGia }}</strong>
                  <span>{{ formatVoucherDiscountLabel(voucherWarningData.newVoucher) }}</span>
                  <small>Đơn từ {{ formatCurrency(voucherWarningData.newVoucher.hoaDonToiThieu || 0) }}</small>
                  <b>-{{ formatCurrency(voucherWarningData.newDiscount) }}</b>
                </template>
                <strong v-else class="voucher-unavailable">Không còn phiếu hợp lệ</strong>
              </div>
            </div>

            <div class="voucher-difference-row">
              <span>Chênh lệch mức giảm</span>
              <strong :class="voucherWarningData.newDiscount - voucherWarningData.oldDiscount >= 0 ? 'positive' : 'negative'">
                {{ voucherWarningData.newDiscount - voucherWarningData.oldDiscount >= 0 ? '+' : '' }}{{ formatCurrency(voucherWarningData.newDiscount - voucherWarningData.oldDiscount) }}
              </strong>
            </div>
          </div>

          <div class="voucher-warning-actions">
            <button type="button" class="btn-voucher-warning-cancel" @click="cancelVoucherWarning">Hủy</button>
            <button type="button" class="btn-voucher-warning-apply" @click="applyVoucherWarning">
              {{ voucherWarningData.newVoucher ? 'Áp dụng phiếu mới' : 'Gỡ phiếu không hợp lệ' }}
            </button>
          </div>
        </div>
      </div>
    </transition>

    <!-- ==========================================================
         MODAL 2: BƯỚC XÁC NHẬN ĐƠN HÀNG TRƯỚC KHI ĐẶT
    ========================================================== -->
    <transition name="modal-fade">
      <div v-if="showClientConfirmModal" class="order-modal-backdrop" @click.self="showClientConfirmModal = false">
        <div class="confirm-modal-dialog">
          <div class="cmodal-header">
            <h3 class="cmodal-title">📋 Xác Nhận Thông Tin Đơn Hàng</h3>
            <button class="modal-close-x" @click="showClientConfirmModal = false">&times;</button>
          </div>

          <div class="cmodal-body">
            <!-- Thông tin khách hàng & Giao hàng -->
            <div class="cmodal-section">
              <h4 class="csection-title">📍 Địa chỉ nhận hàng</h4>
              <div class="cinfo-card">
                <div><strong>Người nhận:</strong> {{ customerName }} • {{ customerPhone }}</div>
                <div v-if="customerEmail"><strong>Email:</strong> {{ customerEmail }}</div>
                <div><strong>Địa chỉ:</strong> {{ fullDeliveryAddress }}</div>
                <div v-if="orderNote"><strong>Ghi chú:</strong> {{ orderNote }}</div>
              </div>
            </div>

            <!-- Danh sách sản phẩm -->
            <div class="cmodal-section">
              <h4 class="csection-title">🛍️ Sản phẩm đặt mua ({{ activeCheckoutItems.length }})</h4>
              <div class="citems-list">
                <div v-for="item in activeCheckoutItems" :key="item.variantId" class="citem-row">
                  <div class="prod-thumb-container">
                    <img :src="resolveProductImageUrl(item.image)" class="citem-thumb" @error="(e) => e.target.src = NEUTRAL_PRODUCT_PLACEHOLDER" />
                    <!-- Tag đợt giảm giá ở đầu ảnh -->
                    <span
                      v-if="item.coGiamGia || (item.price > item.discountPrice && item.discountPrice > 0)"
                      class="prod-thumb-discount-tag"
                    >
                      -{{ item.phanTramGiam || Math.round((item.price - item.discountPrice) / item.price * 100) }}%
                    </span>
                  </div>
                  <div class="citem-info">
                    <div class="citem-name">{{ item.productName }}</div>
                    <div class="citem-meta">
                      <span v-if="item.variantCode" class="item-variant-code font-mono" style="background:#e0f2fe; color:#0369a1; padding:1px 6px; border-radius:4px; font-size:0.75rem; font-weight:600; margin-right:4px;">[{{ item.variantCode }}]</span>
                      {{ item.color }} / Size {{ item.size }} × {{ item.quantity }}
                    </div>
                  </div>
                  <div class="citem-price">
                    {{ formatCurrency((item.discountPrice > 0 ? item.discountPrice : item.price) * item.quantity) }}
                  </div>
                </div>
              </div>
            </div>

            <!-- Phương thức thanh toán & Tổng tiền -->
            <div class="cmodal-section">
              <h4 class="csection-title">💳 Thanh toán</h4>
              <div class="cpricing-box">
                <div class="cp-row">
                  <span>Phương thức:</span>
                  <strong class="text-primary font-semibold">
                    {{ paymentMethod === 'COD' ? 'Thanh toán tiền mặt khi nhận hàng (COD)' : 'Cổng thanh toán VNPAY (Chuyển khoản / Quét QR)' }}
                  </strong>
                </div>
                <div class="cp-row">
                  <span>Tổng tiền hàng:</span>
                  <span>{{ formatCurrency(checkoutSubtotal) }}</span>
                </div>
                <div v-if="voucherDiscount > 0" class="cp-row text-discount">
                  <span>Phiếu giảm giá ({{ appliedVoucher?.code }}):</span>
                  <span>-{{ formatCurrency(voucherDiscount) }}</span>
                </div>
                <div class="cp-row">
                  <span class="shipping-label-with-ghn">Phí vận chuyển: <GhnLogoBadge :height="16" /></span>
                  <span>{{ shippingFee === 0 ? 'MIỄN PHÍ' : formatCurrency(shippingFee) }}</span>
                </div>
                <div class="cp-divider"></div>
                <div class="cp-row cp-total">
                  <span>TỔNG THANH TOÁN:</span>
                  <strong class="total-highlight">{{ formatCurrency(finalTotal) }}</strong>
                </div>
              </div>
            </div>
          </div>

          <div class="cmodal-footer">
            <button
              type="button"
              class="btn-cmodal-cancel"
              :disabled="submitting"
              @click="showClientConfirmModal = false"
            >
              ← Quay lại
            </button>
            <button
              type="button"
              class="btn-cmodal-confirm"
              :disabled="submitting"
              @click="handleConfirmPlaceOrder"
            >
              {{ submitting ? 'Đang hoàn tất đơn hàng...' : '✓ Xác Nhận & Đặt Hàng' }}
            </button>
          </div>
        </div>
      </div>
    </transition>


  </div>
    <!-- MODAL THANH TOÁN VIETQR NAPAS 247 -->
    <Teleport to="body">
      <div v-if="showVietQrModal" class="vietqr-modal-backdrop animate-fade-in">
        <div class="vietqr-modal-card animate-pop">
          <!-- Header -->
          <div class="vietqr-header">
            <div class="vietqr-header-left">
              <span class="vietqr-logo-badge">VietQR</span>
              <span class="napas-logo-badge">NAPAS 247</span>
              <span class="vietqr-header-title">Thanh Toán Chuyển Khoản</span>
            </div>
            <button class="vietqr-close-x" @click="closeVietQrModal" title="Đóng">&times;</button>
          </div>

          <!-- Body -->
          <div class="vietqr-body-grid">
            <!-- Left: QR Code box -->
            <div class="vietqr-left-col">
              <div class="vietqr-frame-box">
                <img
                  :src="vietQrData?.vietQrUrl"
                  alt="VietQR Napas 247"
                  class="vietqr-img-tag"
                />
              </div>
              <div class="vietqr-scan-guide">
                <span class="guide-icon">📷</span>
                <span class="guide-text">
                  Quét mã QR bằng ứng dụng <strong>Ngân hàng</strong> hoặc ví <strong>MoMo, ZaloPay, Viettel Money</strong>
                </span>
              </div>
            </div>

            <!-- Right: Account details & status -->
            <div class="vietqr-right-col">
              <div class="vietqr-status-bar">
                <span class="pulse-indicator"></span>
                <span class="status-text">Hệ thống đang chờ giao dịch chuyển khoản...</span>
              </div>

              <div class="vietqr-details-table">
                <div class="vietqr-detail-row">
                  <span class="d-label">Ngân hàng:</span>
                  <span class="d-val font-semibold">{{ vietQrData?.nganHang || 'MB Bank (Ngân hàng Quân Đội)' }}</span>
                </div>

                <div class="vietqr-detail-row">
                  <span class="d-label">Số tài khoản:</span>
                  <div class="d-val-with-copy">
                    <span class="d-val font-mono font-bold">{{ vietQrData?.soTaiKhoan || '0988888888' }}</span>
                    <button
                      type="button"
                      class="btn-copy-chip"
                      @click="copyText(vietQrData?.soTaiKhoan || '0988888888', 'stk')"
                    >
                      {{ copiedField === 'stk' ? '✓ Đã chép' : '📋 Sao chép' }}
                    </button>
                  </div>
                </div>

                <div class="vietqr-detail-row">
                  <span class="d-label">Chủ tài khoản:</span>
                  <span class="d-val font-semibold uppercase">{{ vietQrData?.tenChuTaiKhoan || 'FF TSHIRT VIETNAM' }}</span>
                </div>

                <div class="vietqr-detail-row highlight-amount-row">
                  <span class="d-label">Số tiền:</span>
                  <div class="d-val-with-copy">
                    <span class="d-val price-val">{{ formatCurrency(qrAmount) }}</span>
                    <button
                      type="button"
                      class="btn-copy-chip"
                      @click="copyText(qrAmount, 'amount')"
                    >
                      {{ copiedField === 'amount' ? '✓ Đã chép' : '📋 Sao chép' }}
                    </button>
                  </div>
                </div>

                <div class="vietqr-detail-row highlight-note-row">
                  <span class="d-label">Nội dung CK:</span>
                  <div class="d-val-with-copy">
                    <span class="d-val note-val">{{ vietQrData?.noiDungChuyenKhoan || ('FFTSHIRT ' + qrOrderCode) }}</span>
                    <button
                      type="button"
                      class="btn-copy-chip primary-copy"
                      @click="copyText(vietQrData?.noiDungChuyenKhoan || ('FFTSHIRT ' + qrOrderCode), 'content')"
                    >
                      {{ copiedField === 'content' ? '✓ Đã chép' : '📋 Sao chép' }}
                    </button>
                  </div>
                </div>
              </div>

              <div class="vietqr-warning-note">
                💡 <em>Vui lòng chuyển <strong>đúng nội dung</strong> để hệ thống tự động xác nhận đơn hàng lập tức.</em>
              </div>

              <div class="vietqr-action-buttons">
                <button
                  type="button"
                  class="btn-confirm-transferred"
                  :disabled="vietQrChecking"
                  @click="handleConfirmTransferManual"
                >
                  <span v-if="vietQrChecking">⏳ Đang đối soát thanh toán...</span>
                  <span v-else>✓ Tôi đã chuyển khoản xong</span>
                </button>
                <button
                  type="button"
                  class="btn-view-order-later"
                  @click="closeVietQrModal"
                >
                  Đóng & Xem chi tiết đơn hàng &rarr;
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </Teleport>

    <!-- MODAL ĐANG CHỜ THANH TOÁN VNPAY -->
    <Teleport to="body">
      <div v-if="showVnpayWaitingModal" class="vnpay-waiting-modal-backdrop">
        <div class="vnpay-waiting-modal-card animate-pop">
          <!-- Header -->
          <div class="vnpay-waiting-header">
            <div class="vnpay-header-logo-row">
              <span class="vnpay-badge-logo">VNPAY</span>
              <span class="vnpay-waiting-title">Đang Chờ Bạn Thanh Toán</span>
            </div>
            <button class="vnpay-close-btn" @click="skipVnpayWaitingAndNavigate" title="Xem đơn hàng">&times;</button>
          </div>

          <!-- Body -->
          <div class="vnpay-waiting-body">
            <!-- Animated Spinner / Waiting Graphic -->
            <div class="vnpay-waiting-graphic-box">
              <div class="vnpay-pulse-ring"></div>
              <div class="vnpay-center-icon">
                <span class="vnpay-icon-text">💳</span>
              </div>
            </div>

            <h4 class="vnpay-status-heading">Vui lòng hoàn tất thanh toán trên cổng VNPAY</h4>
            <p class="vnpay-status-desc">
              Cửa sổ cổng thanh toán VNPAY đã được mở để bạn quét mã QR hoặc chuyển khoản ngân hàng. 
              <strong>Hệ thống sẽ tự động chuyển sang trang chi tiết đơn hàng ngay khi bạn thanh toán thành công!</strong>
            </p>

            <!-- Order info snapshot -->
            <div class="vnpay-order-snapshot" v-if="vnpayWaitingOrder">
              <div class="vnpay-snap-row">
                <span class="snap-label">Mã đơn hàng:</span>
                <strong class="snap-val">#{{ vnpayWaitingOrder.maHoaDon }}</strong>
              </div>
              <div class="vnpay-snap-row">
                <span class="snap-label">Số tiền cần thanh toán:</span>
                <strong class="snap-val text-gold">{{ formatCurrency(vnpayWaitingOrder.tienSauGiamGia || finalTotal) }}</strong>
              </div>
              <div class="vnpay-snap-row">
                <span class="snap-label">Trạng thái:</span>
                <span class="snap-badge-pending">
                  <span class="blink-dot"></span> Đang chờ chuyển khoản...
                </span>
              </div>
            </div>

            <div class="vnpay-helper-tip">
              💡 <em>Nếu trình duyệt chặn cửa sổ popup hoặc bạn đã lỡ tay đóng tab VNPAY, hãy bấm <strong>"Mở lại trang thanh toán"</strong> bên dưới.</em>
            </div>
          </div>

          <!-- Footer Actions -->
          <div class="vnpay-waiting-footer">
            <button
              type="button"
              class="btn-vnpay-reopen"
              @click="openVnpayPopup(vnpayPaymentUrl)"
            >
              🔄 Mở lại trang thanh toán VNPAY
            </button>
            <button
              type="button"
              class="btn-vnpay-check"
              :disabled="vnpayChecking"
              @click="checkVnpayStatus(true)"
            >
              <span v-if="vnpayChecking">⏳ Đang kiểm tra...</span>
              <span v-else>✓ Tôi đã chuyển khoản xong</span>
            </button>
            <button
              type="button"
              class="btn-vnpay-skip"
              @click="skipVnpayWaitingAndNavigate"
            >
              Xem chi tiết đơn hàng &rarr;
            </button>
          </div>
        </div>
      </div>
    </Teleport>
</template>

<style scoped>
.checkout-page-wrap {
  background-color: #f8fafc;
  min-height: 100vh;
  padding-bottom: 80px;
  font-family: 'Be Vietnam Pro', -apple-system, sans-serif;
  color: #1e293b;
}

.checkout-heading-bar {
  background: linear-gradient(135deg, #0f172a 0%, #1e293b 50%, #2b394a 100%);
  color: #ffffff;
  padding: 45px 0 40px;
  text-align: center;
  border-bottom: 2px solid #ecd8af;
}

.container-client {
  max-width: 1440px;
  margin: 0 auto;
  padding: 0 1.5rem;
}

.page-title {
  font-size: 30px;
  font-weight: 800;
  margin: 0 0 8px;
}

.page-sub {
  color: #cbd5e1;
  font-size: 14px;
  margin: 0;
}

.checkout-body-container {
  margin-top: 30px;
}

.checkout-split-layout {
  display: grid;
  grid-template-columns: 1.25fr 0.75fr;
  gap: 30px;
  align-items: start;
}

/* Empty cart banner */
.empty-cart-alert {
  background: #fef2f2;
  border: 1.5px solid #fecaca;
  border-radius: 12px;
  padding: 16px 20px;
  margin-bottom: 24px;
  display: flex;
  align-items: center;
  gap: 16px;
  color: #991b1b;
}

.empty-cart-alert .alert-icon {
  font-size: 28px;
}

.empty-cart-alert .alert-content {
  flex: 1;
}

.empty-cart-alert .alert-content strong {
  display: block;
  font-size: 15px;
  margin-bottom: 2px;
}

.empty-cart-alert .alert-content p {
  margin: 0;
  font-size: 13px;
  color: #b91c1c;
}

.btn-shop-now-alert {
  background: #dc2626;
  color: #ffffff;
  padding: 8px 16px;
  border-radius: 6px;
  font-weight: 700;
  font-size: 13px;
  text-decoration: none;
  white-space: nowrap;
}

/* =========================================================
   BẢNG THÔNG BÁO (POPUP MODAL) ĐẶT HÀNG THÀNH CÔNG
========================================================= */
.order-modal-backdrop {
  position: fixed;
  inset: 0;
  background: rgba(15, 23, 42, 0.65);
  backdrop-filter: blur(5px);
  -webkit-backdrop-filter: blur(5px);
  z-index: 99999;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
  overflow-y: auto;
}

.order-modal-dialog {
  background: #ffffff;
  border-radius: 20px;
  max-width: 540px;
  width: 100%;
  padding: 32px 26px 26px;
  box-shadow: 0 25px 60px rgba(73, 104, 131, 0.25), 0 0 0 1px rgba(0, 0, 0, 0.04);
  position: relative;
  text-align: center;
  max-height: 90vh;
  overflow-y: auto;
}

.modal-close-x {
  position: absolute;
  top: 14px;
  right: 14px;
  width: 34px;
  height: 34px;
  border: none;
  background: #f1f5f9;
  border-radius: 50%;
  font-size: 20px;
  color: #64748b;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
  transition: all 0.2s ease;
}

.modal-close-x:hover {
  background: #e2e8f0;
  color: #1e293b;
}

/* Huy hiệu tích xanh */
.success-icon-wrap {
  width: 68px;
  height: 68px;
  margin: 0 auto 14px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.checkmark-svg {
  width: 64px;
  height: 64px;
  border-radius: 50%;
  display: block;
  stroke-width: 3;
  stroke: #10b981;
  stroke-miterlimit: 10;
  animation: scaleCircle 0.3s ease-in-out both;
}

.checkmark-circle {
  stroke-dasharray: 166;
  stroke-dashoffset: 166;
  stroke-width: 3;
  stroke-miterlimit: 10;
  stroke: #10b981;
  fill: #ecfdf5;
  animation: strokeCircle 0.6s cubic-bezier(0.65, 0, 0.45, 1) forwards;
}

.checkmark-check {
  transform-origin: 50% 50%;
  stroke-dasharray: 48;
  stroke-dashoffset: 48;
  stroke: #10b981;
  animation: strokeCheck 0.3s cubic-bezier(0.65, 0, 0.45, 1) 0.5s forwards;
}

@keyframes strokeCircle {
  100% { stroke-dashoffset: 0; }
}
@keyframes strokeCheck {
  100% { stroke-dashoffset: 0; }
}
@keyframes scaleCircle {
  0%, 100% { transform: none; }
  50% { transform: scale3d(1.1, 1.1, 1); }
}

.modal-success-title {
  font-family: 'Be Vietnam Pro', 'Plus Jakarta Sans', -apple-system, BlinkMacSystemFont, sans-serif;
  font-size: 24px;
  font-weight: 800;
  color: #496883;
  margin: 0 0 8px;
  letter-spacing: -0.01em;
}

.modal-success-subtitle {
  color: #64748b;
  font-size: 13.5px;
  line-height: 1.55;
  margin: 0 0 20px;
}

.modal-summary-box {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  padding: 16px 18px;
  margin: 0 auto 22px;
  text-align: left;
}

.modal-code-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 12px;
  border-bottom: 1.5px dashed #cbd5e1;
  margin-bottom: 12px;
}

.modal-code-row .label {
  font-size: 13px;
  color: #64748b;
  margin-right: 6px;
}

.modal-code-row .code-val {
  font-size: 19px;
  color: #496883;
  font-weight: 800;
  letter-spacing: 0.5px;
}

.btn-copy-mini {
  background: #ffffff;
  border: 1px solid #cbd5e1;
  padding: 5px 12px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  color: #334155;
  transition: all 0.2s;
}

.btn-copy-mini:hover {
  background: #f1f5f9;
  border-color: #496883;
  color: #496883;
}

.modal-summary-details {
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-size: 13px;
}

.sum-row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  line-height: 1.45;
}

.sum-label {
  color: #64748b;
  font-weight: 600;
  flex-shrink: 0;
}

.sum-val {
  color: #1e293b;
  text-align: right;
  word-break: break-word;
}

.sum-total-row {
  padding-top: 8px;
  border-top: 1px dashed #e2e8f0;
  margin-top: 4px;
}

.font-semibold {
  font-weight: 600;
}

.text-price {
  color: #496883;
  font-size: 17px;
  font-weight: 800;
}

.modal-delivery-tip {
  background: #fdfaf3;
  border: 1px solid #ecd8af;
  border-radius: 8px;
  padding: 10px 12px;
  margin-top: 14px;
  font-size: 12px;
  color: #78350f;
  line-height: 1.5;
}

.modal-delivery-tip strong {
  color: #92400e;
}

.modal-action-buttons {
  display: flex;
  justify-content: center;
  gap: 12px;
  flex-wrap: wrap;
}

.btn-modal-primary {
  flex: 1;
  min-width: 200px;
  background: #496883;
  color: #ffffff;
  padding: 12px 18px;
  border-radius: 8px;
  font-weight: 700;
  font-size: 13.5px;
  border: none;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  transition: all 0.2s;
}

.btn-modal-primary:hover {
  background: #364f66;
  transform: translateY(-1px);
}

.btn-modal-secondary {
  flex: 1;
  min-width: 170px;
  background: #fdfaf3;
  color: #d2a764;
  border: 1.5px solid #d2a764;
  padding: 12px 18px;
  border-radius: 8px;
  font-weight: 700;
  font-size: 13.5px;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  transition: all 0.2s;
}

.btn-modal-secondary:hover {
  background: #d2a764;
  color: #ffffff;
  transform: translateY(-1px);
}

/* Modal Transition */
.modal-fade-enter-active,
.modal-fade-leave-active {
  transition: opacity 0.25s ease;
}

.modal-fade-enter-from,
.modal-fade-leave-to {
  opacity: 0;
}

.modal-fade-enter-active .order-modal-dialog {
  animation: popIn 0.3s cubic-bezier(0.16, 1, 0.3, 1);
}

.modal-fade-leave-active .order-modal-dialog {
  animation: popIn 0.2s cubic-bezier(0.16, 1, 0.3, 1) reverse;
}

@keyframes popIn {
  from {
    opacity: 0;
    transform: scale(0.92) translateY(14px);
  }
  to {
    opacity: 1;
    transform: scale(1) translateY(0);
  }
}

@media (max-width: 992px) {
  .checkout-split-layout {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .checkout-page-wrap {
    padding-bottom: 78px;
    background: #f4f5f7;
  }

  .checkout-heading-bar {
    padding: 20px 0 18px;
  }

  .checkout-heading-bar .page-title {
    font-size: 22px;
  }

  .checkout-heading-bar .page-sub {
    font-size: 12px;
    line-height: 1.5;
  }

  .checkout-body-container {
    margin-top: 12px;
    padding-inline: 10px;
  }

  .checkout-split-layout {
    grid-template-columns: minmax(0, 1fr);
    gap: 10px;
  }

  .left-form-column {
    display: flex;
    flex-direction: column;
    gap: 10px;
    min-width: 0;
  }

  .empty-cart-alert {
    align-items: flex-start;
    flex-wrap: wrap;
    padding: 14px;
  }

  .btn-shop-now-alert {
    width: 100%;
    text-align: center;
  }

  .order-modal-dialog,
  .voucher-modal-dialog,
  .confirm-modal-dialog,
  .voucher-change-dialog {
    width: calc(100vw - 16px);
    max-height: calc(100dvh - 16px);
    border-radius: 14px;
  }

  .cmodal-body,
  .vmodal-body,
  .modal-summary-box {
    padding-inline: 14px;
  }

  .citem-row {
    display: grid;
    grid-template-columns: 56px minmax(0, 1fr);
    gap: 10px;
  }

  .citem-price {
    grid-column: 2;
    text-align: left;
  }

  .cmodal-footer,
  .modal-action-buttons {
    display: grid;
    grid-template-columns: 1fr;
    gap: 8px;
  }
}

/* ==========================================================
   MODAL STYLES: VOUCHER, CONFIRM, VIETQR, MOMO
========================================================== */
.voucher-modal-dialog,
.confirm-modal-dialog,
.qr-modal-dialog {
  background: #ffffff;
  border-radius: 16px;
  width: 90%;
  max-width: 580px;
  max-height: 90vh;
  overflow-y: auto;
  box-shadow: 0 20px 40px rgba(0, 0, 0, 0.2);
  display: flex;
  flex-direction: column;
}

.confirm-modal-dialog {
  max-width: 640px;
}

.voucher-change-dialog {
  width: min(720px, calc(100vw - 28px));
  max-height: 90vh;
  overflow-y: auto;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 24px 70px rgba(15, 23, 42, 0.28);
}

.voucher-warning-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  padding: 20px 22px;
  border-bottom: 1px solid #fde7b0;
  background: #fffbeb;
}

.voucher-warning-head h3 { margin: 0; color: #b45309; font-size: 18px; }
.voucher-warning-head p { margin: 4px 0 0; color: #78716c; font-size: 13px; }
.voucher-warning-content { padding: 20px 22px; }

.voucher-warning-message {
  padding: 12px 14px;
  border: 1px solid #f5d68a;
  border-radius: 10px;
  background: #fffaf0;
  color: #92400e;
  font-size: 13px;
  line-height: 1.55;
}

.voucher-compare-grid {
  display: grid;
  grid-template-columns: 1fr 34px 1fr;
  align-items: center;
  gap: 10px;
  margin-top: 16px;
}

.voucher-compare-card {
  min-height: 145px;
  display: flex;
  flex-direction: column;
  gap: 7px;
  padding: 14px;
  border-radius: 12px;
  border: 1px solid #e2e8f0;
}

.voucher-compare-card.old { background: #f8fafc; color: #64748b; }
.voucher-compare-card.new { background: #f0fdf4; border-color: #86efac; color: #166534; }
.voucher-compare-card strong { font-size: 16px; }
.voucher-compare-card b { margin-top: auto; font-size: 17px; }
.compare-label { font-size: 11px; font-weight: 800; text-transform: uppercase; letter-spacing: .04em; }
.voucher-change-arrow { text-align: center; font-size: 22px; color: #d97706; font-weight: 800; }
.voucher-unavailable { color: #b91c1c; }

.voucher-difference-row {
  display: flex;
  justify-content: space-between;
  margin-top: 14px;
  padding: 11px 14px;
  border-radius: 9px;
  background: #f8fafc;
  font-size: 13px;
}
.voucher-difference-row .positive { color: #15803d; }
.voucher-difference-row .negative { color: #b91c1c; }

.voucher-warning-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding: 15px 22px 20px;
  border-top: 1px solid #f1f5f9;
}
.btn-voucher-warning-cancel,
.btn-voucher-warning-apply { padding: 10px 16px; border-radius: 9px; font-weight: 750; cursor: pointer; }
.btn-voucher-warning-cancel { background: #fff; color: #64748b; border: 1px solid #cbd5e1; }
.btn-voucher-warning-apply { background: #b45309; color: #fff; border: 1px solid #b45309; }

@media (max-width: 600px) {
  .voucher-compare-grid { grid-template-columns: 1fr; }
  .voucher-change-arrow { transform: rotate(90deg); }
  .voucher-warning-actions { flex-direction: column-reverse; }
}

.vmodal-header,
.cmodal-header,
.qrmodal-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 20px;
  border-bottom: 1px solid #f1f5f9;
}

.momo-header {
  background: #a50064;
  color: #ffffff;
}
.momo-header .qrmodal-title {
  color: #ffffff;
}
.momo-header .modal-close-x {
  color: #ffffff;
}

.vmodal-title,
.cmodal-title,
.qrmodal-title {
  font-size: 17px;
  font-weight: 800;
  color: #1e293b;
  margin: 0;
}

.vmodal-body,
.cmodal-body,
.qrmodal-body {
  padding: 20px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.vmodal-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.vmodal-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 14px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #ffffff;
  transition: all 0.2s;
}

.vmodal-item.is-active {
  border-color: #22c55e;
  background: #f0fdf4;
}

.vmodal-item.is-disabled {
  opacity: 0.6;
  background: #f8fafc;
}

.vitem-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.vitem-tag {
  width: 40px;
  height: 40px;
  border-radius: 8px;
  background: #fef3c7;
  color: #b45309;
  font-weight: 800;
  font-size: 13px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.vitem-code-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 2px;
}

.vitem-code {
  font-size: 14px;
  color: #0f172a;
}

.vitem-discount-badge {
  font-size: 11px;
  font-weight: 700;
  background: #fee2e2;
  color: #dc2626;
  padding: 2px 6px;
  border-radius: 4px;
}

.vitem-name {
  font-size: 12px;
  color: #475569;
}

.vitem-condition {
  font-size: 11px;
  color: #64748b;
}

.btn-vitem-apply {
  background: #1e293b;
  color: #ecd8af;
  border: none;
  border-radius: 6px;
  padding: 6px 14px;
  font-size: 12.5px;
  font-weight: 700;
  cursor: pointer;
}

.btn-vitem-applied {
  background: #dcfce7;
  color: #166534;
  border: 1px solid #bbf7d0;
  border-radius: 6px;
  padding: 6px 12px;
  font-size: 12px;
  font-weight: 700;
}

.vitem-not-eligible {
  font-size: 11px;
  color: #94a3b8;
}

.csection-title {
  font-size: 14px;
  font-weight: 700;
  color: #1e293b;
  margin: 0 0 8px 0;
}

.cinfo-card {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  padding: 12px 14px;
  font-size: 13px;
  color: #334155;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.citems-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 180px;
  overflow-y: auto;
}

.citem-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 6px 0;
  border-bottom: 1px solid #f1f5f9;
}

.citem-thumb {
  width: 44px;
  height: 44px;
  border-radius: 6px;
  object-fit: cover;
}

.citem-info {
  flex: 1;
}

.citem-name {
  font-size: 13px;
  font-weight: 600;
  color: #0f172a;
}

.citem-meta {
  font-size: 11.5px;
  color: #64748b;
}

.citem-price {
  font-size: 13px;
  font-weight: 700;
  color: #0f172a;
}

.cpricing-box {
  background: #fafaf9;
  border: 1px solid #e2d9cc;
  border-radius: 10px;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 13px;
}

.cp-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.cp-divider {
  height: 1px;
  background: #e2d9cc;
  margin: 4px 0;
}

.cp-total {
  font-weight: 800;
  font-size: 15px;
}

.total-highlight {
  color: #dc2626;
  font-size: 17px;
}

.cmodal-footer,
.qrmodal-footer {
  padding: 14px 20px;
  border-top: 1px solid #f1f5f9;
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

.btn-cmodal-cancel {
  background: #f1f5f9;
  color: #475569;
  border: 1px solid #cbd5e1;
  padding: 10px 18px;
  border-radius: 8px;
  font-weight: 700;
  cursor: pointer;
}

.btn-cmodal-confirm {
  background: #d2a764;
  color: #1e293b;
  border: none;
  padding: 10px 24px;
  border-radius: 8px;
  font-weight: 800;
  cursor: pointer;
  box-shadow: 0 4px 12px rgba(210, 167, 100, 0.4);
}

.btn-cmodal-confirm:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.qr-instruction {
  text-align: center;
  font-size: 13.5px;
  color: #475569;
  margin: 0;
}

.qr-image-wrapper {
  display: flex;
  justify-content: center;
  padding: 12px;
  background: #f8fafc;
  border-radius: 12px;
  border: 1px solid #e2e8f0;
}

.momo-border {
  border-color: #fbcfe8;
  background: #fff1f2;
}

.qr-img {
  width: 210px;
  height: 210px;
  object-fit: contain;
}

.qr-details-table {
  background: #f8fafc;
  border-radius: 10px;
  padding: 12px 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 13px;
}

.qrd-row {
  display: flex;
  justify-content: space-between;
}

.code-val {
  font-family: monospace;
  background: #e2e8f0;
  padding: 1px 6px;
  border-radius: 4px;
}

.qr-waiting-box {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  background: #eff6ff;
  border: 1px solid #bfdbfe;
  border-radius: 8px;
  padding: 10px 14px;
  color: #1d4ed8;
  font-size: 12.5px;
  font-weight: 600;
}

.spinner-mini {
  width: 16px;
  height: 16px;
  border: 2px solid #bfdbfe;
  border-top-color: #1d4ed8;
  border-radius: 50%;
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

.btn-qr-done {
  width: 100%;
  background: #16a34a;
  color: #ffffff;
  border: none;
  padding: 12px 0;
  border-radius: 8px;
  font-weight: 800;
  font-size: 14.5px;
  cursor: pointer;
}

.btn-momo-open {
  display: block;
  text-align: center;
  background: #a50064;
  color: #ffffff;
  padding: 10px 0;
  border-radius: 8px;
  font-weight: 700;
  text-decoration: none;
  font-size: 13.5px;
}
/* VNPAY WAITING MODAL */
.vnpay-waiting-modal-backdrop {
  position: fixed;
  inset: 0;
  z-index: 999999;
  background: rgba(15, 23, 42, 0.75);
  backdrop-filter: blur(4px);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
}

.vnpay-waiting-modal-card {
  width: 100%;
  max-width: 520px;
  background: #ffffff;
  border-radius: 16px;
  box-shadow: 0 25px 50px -12px rgba(0, 0, 0, 0.35);
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.vnpay-waiting-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 20px;
  background: #005baa;
  color: #ffffff;
}

.vnpay-header-logo-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.vnpay-badge-logo {
  background: #ffffff;
  color: #005baa;
  font-weight: 900;
  font-size: 0.85rem;
  padding: 3px 8px;
  border-radius: 4px;
  letter-spacing: 0.5px;
}

.vnpay-waiting-title {
  font-size: 1.05rem;
  font-weight: 700;
  letter-spacing: -0.2px;
}

.vnpay-close-btn {
  background: transparent;
  border: none;
  color: #ffffff;
  font-size: 1.5rem;
  cursor: pointer;
  line-height: 1;
  opacity: 0.8;
  transition: opacity 0.2s;
}

.vnpay-close-btn:hover {
  opacity: 1;
}

.vnpay-waiting-body {
  padding: 24px 22px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
}

.vnpay-waiting-graphic-box {
  position: relative;
  width: 80px;
  height: 80px;
  margin-bottom: 16px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.vnpay-pulse-ring {
  position: absolute;
  inset: 0;
  border-radius: 50%;
  border: 4px solid #005baa;
  border-top-color: transparent;
  animation: vnpay-spin 1.2s linear infinite;
}

@keyframes vnpay-spin {
  to {
    transform: rotate(360deg);
  }
}

.vnpay-center-icon {
  width: 58px;
  height: 58px;
  border-radius: 50%;
  background: #eff6ff;
  display: flex;
  align-items: center;
  justify-content: center;
}

.vnpay-icon-text {
  font-size: 1.8rem;
}

.vnpay-status-heading {
  font-size: 1.15rem;
  font-weight: 700;
  color: #0f172a;
  margin-bottom: 8px;
}

.vnpay-status-desc {
  font-size: 0.88rem;
  color: #475569;
  line-height: 1.5;
  margin-bottom: 16px;
}

.vnpay-order-snapshot {
  width: 100%;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  padding: 12px 16px;
  margin-bottom: 14px;
  text-align: left;
}

.vnpay-snap-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 5px 0;
  font-size: 0.88rem;
}

.vnpay-snap-row + .vnpay-snap-row {
  border-top: 1px dashed #e2e8f0;
}

.snap-label {
  color: #64748b;
}

.snap-val {
  color: #1e293b;
  font-weight: 700;
}

.snap-badge-pending {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  background: #fef3c7;
  color: #92400e;
  font-weight: 600;
  font-size: 0.82rem;
  padding: 2px 8px;
  border-radius: 999px;
}

.blink-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #f59e0b;
  animation: vnpay-pulse 1s ease infinite alternate;
}

@keyframes vnpay-pulse {
  from { opacity: 0.3; }
  to { opacity: 1; }
}

.vnpay-helper-tip {
  font-size: 0.8rem;
  color: #64748b;
  background: #fffbeb;
  border: 1px solid #fef3c7;
  border-radius: 8px;
  padding: 8px 12px;
  margin-top: 4px;
}

.vnpay-waiting-footer {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px 20px;
  background: #fafbfc;
  border-top: 1px solid #f1f5f9;
  width: 100%;
}

.btn-vnpay-reopen {
  width: 100%;
  height: 42px;
  background: #005baa;
  color: #ffffff;
  border: none;
  border-radius: 8px;
  font-weight: 700;
  font-size: 0.9rem;
  cursor: pointer;
  transition: all 0.2s;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.btn-vnpay-reopen:hover {
  background: #004b8d;
}

.btn-vnpay-check {
  width: 100%;
  height: 40px;
  background: #ffffff;
  color: #059669;
  border: 1.5px solid #10b981;
  border-radius: 8px;
  font-weight: 700;
  font-size: 0.9rem;
  cursor: pointer;
  transition: all 0.2s;
}

.btn-vnpay-check:hover:not(:disabled) {
  background: #ecfdf5;
}

.btn-vnpay-check:disabled {
  opacity: 0.6;
  cursor: wait;
}

.btn-vnpay-skip {
  background: transparent;
  border: none;
  color: #64748b;
  font-size: 0.85rem;
  cursor: pointer;
  padding: 6px;
  text-decoration: underline;
  transition: color 0.2s;
}

.btn-vnpay-skip:hover {
  color: #1e293b;
}


/* VIETQR MODAL */
.vietqr-modal-backdrop {
  position: fixed;
  inset: 0;
  z-index: 999999;
  background: rgba(15, 23, 42, 0.75);
  backdrop-filter: blur(4px);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
}

.vietqr-modal-card {
  width: 100%;
  max-width: 680px;
  background: #ffffff;
  border-radius: 20px;
  box-shadow: 0 25px 60px -12px rgba(0, 0, 0, 0.35);
  overflow: hidden;
  display: flex;
  flex-direction: column;
  border: 1px solid rgba(226, 232, 240, 0.8);
}

.vietqr-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 24px;
  background: linear-gradient(135deg, #0f172a 0%, #1e293b 100%);
  color: #ffffff;
}

.vietqr-header-left {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.vietqr-logo-badge {
  background: #e11d48;
  color: #ffffff;
  font-weight: 900;
  font-size: 0.85rem;
  padding: 3px 8px;
  border-radius: 6px;
  letter-spacing: 0.5px;
}

.napas-logo-badge {
  background: #0284c7;
  color: #ffffff;
  font-weight: 800;
  font-size: 0.75rem;
  padding: 3px 6px;
  border-radius: 4px;
}

.vietqr-header-title {
  font-size: 1.1rem;
  font-weight: 700;
  letter-spacing: -0.2px;
}

.vietqr-close-x {
  background: transparent;
  border: none;
  color: #ffffff;
  font-size: 1.6rem;
  cursor: pointer;
  line-height: 1;
  opacity: 0.8;
  transition: opacity 0.2s;
}

.vietqr-close-x:hover {
  opacity: 1;
}

.vietqr-body-grid {
  display: grid;
  grid-template-columns: 260px 1fr;
  gap: 24px;
  padding: 24px;
}

@media (max-width: 640px) {
  .vietqr-body-grid {
    grid-template-columns: 1fr;
    gap: 16px;
    padding: 16px;
  }
}

.vietqr-left-col {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.vietqr-frame-box {
  background: #ffffff;
  padding: 12px;
  border-radius: 14px;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.08);
  border: 1.5px solid #e2e8f0;
  width: 100%;
  display: flex;
  justify-content: center;
  align-items: center;
}

.vietqr-img-tag {
  width: 100%;
  max-width: 220px;
  aspect-ratio: 1;
  object-fit: contain;
  display: block;
}

.vietqr-scan-guide {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  background: #f8fafc;
  border-radius: 8px;
  padding: 8px 10px;
  font-size: 0.8rem;
  color: #475569;
  line-height: 1.4;
  border: 1px dashed #cbd5e1;
}

.guide-icon {
  font-size: 1.1rem;
  flex-shrink: 0;
}

.vietqr-right-col {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.vietqr-status-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  border-radius: 8px;
  background: #fffbeb;
  border: 1px solid #fde68a;
  color: #b45309;
  font-size: 0.82rem;
  font-weight: 600;
}

.pulse-indicator {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #f59e0b;
  box-shadow: 0 0 0 0 rgba(245, 158, 11, 0.7);
  animation: qr-pulse 1.5s infinite;
}

@keyframes qr-pulse {
  0% { transform: scale(0.95); box-shadow: 0 0 0 0 rgba(245, 158, 11, 0.7); }
  70% { transform: scale(1); box-shadow: 0 0 0 6px rgba(245, 158, 11, 0); }
  100% { transform: scale(0.95); box-shadow: 0 0 0 0 rgba(245, 158, 11, 0); }
}

.vietqr-details-table {
  display: flex;
  flex-direction: column;
  gap: 8px;
  background: #f8fafc;
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid #e2e8f0;
}

.vietqr-detail-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 0.85rem;
  padding-bottom: 6px;
  border-bottom: 1px dashed #e2e8f0;
}

.vietqr-detail-row:last-child {
  border-bottom: none;
  padding-bottom: 0;
}

.vietqr-detail-row .d-label {
  color: #64748b;
  font-weight: 500;
}

.vietqr-detail-row .d-val {
  color: #1e293b;
}

.d-val-with-copy {
  display: flex;
  align-items: center;
  gap: 8px;
}

.btn-copy-chip {
  padding: 2px 8px;
  font-size: 0.75rem;
  background: #ffffff;
  border: 1px solid #cbd5e1;
  border-radius: 4px;
  color: #3b82f6;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.15s;
}

.btn-copy-chip:hover {
  background: #eff6ff;
  border-color: #3b82f6;
}

.btn-copy-chip.primary-copy {
  background: #dbeafe;
  color: #1d4ed8;
  border-color: #93c5fd;
}

.highlight-amount-row .price-val {
  color: #dc2626;
  font-weight: 800;
  font-size: 1rem;
}

.highlight-note-row .note-val {
  background: #fef08a;
  color: #854d0e;
  font-weight: 800;
  padding: 2px 6px;
  border-radius: 4px;
  font-family: monospace;
  font-size: 0.9rem;
}

.vietqr-warning-note {
  font-size: 0.8rem;
  color: #64748b;
  line-height: 1.4;
}

.vietqr-action-buttons {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 4px;
}

.btn-confirm-transferred {
  width: 100%;
  height: 42px;
  background: linear-gradient(135deg, #10b981 0%, #059669 100%);
  color: #ffffff;
  border: none;
  border-radius: 10px;
  font-weight: 700;
  font-size: 0.92rem;
  cursor: pointer;
  transition: all 0.2s;
  box-shadow: 0 4px 12px rgba(16, 185, 129, 0.25);
}

.btn-confirm-transferred:hover:not(:disabled) {
  opacity: 0.95;
  transform: translateY(-1px);
}

.btn-confirm-transferred:disabled {
  opacity: 0.6;
  cursor: wait;
}

.btn-view-order-later {
  background: transparent;
  border: none;
  color: #64748b;
  font-size: 0.84rem;
  cursor: pointer;
  padding: 6px;
  text-decoration: underline;
  transition: color 0.2s;
  text-align: center;
}

.btn-view-order-later:hover {
  color: #1e293b;
}

/* THUMBNAIL DISCOUNT TAG */
.prod-thumb-container {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.prod-thumb-discount-tag {
  position: absolute;
  top: -4px;
  left: -4px;
  background: linear-gradient(135deg, #ef4444 0%, #dc2626 100%);
  color: #ffffff;
  font-size: 10px;
  font-weight: 800;
  padding: 1.5px 5.5px;
  border-radius: 4px;
  line-height: 1.15;
  box-shadow: 0 2px 6px rgba(220, 38, 38, 0.45);
  letter-spacing: -0.2px;
  z-index: 3;
  pointer-events: none;
}

.text-discount {
  color: #ef4444 !important;
  font-weight: 700;
}

/* Lớp responsive cuối cùng: đặt cuối file để không bị CSS modal/desktop cũ ghi đè. */
@media (max-width: 768px) {
  .checkout-page-wrap {
    padding-bottom: 78px !important;
    background: #f4f5f7;
  }

  .checkout-heading-bar {
    padding: 20px 0 18px !important;
  }

  .checkout-body-container {
    margin-top: 10px !important;
    padding-inline: 10px !important;
  }

  .checkout-split-layout {
    grid-template-columns: minmax(0, 1fr) !important;
    gap: 10px !important;
  }

  .left-form-column,
  .right-summary-column {
    min-width: 0;
  }

  .order-modal-backdrop,
  .vietqr-modal-backdrop,
  .vnpay-waiting-backdrop {
    padding: 8px !important;
    align-items: flex-start;
  }

  .order-modal-dialog,
  .voucher-modal-dialog,
  .confirm-modal-dialog,
  .voucher-change-dialog,
  .vietqr-modal-card,
  .vnpay-waiting-modal-card {
    width: calc(100vw - 16px) !important;
    max-width: none !important;
    max-height: calc(100dvh - 16px) !important;
    overflow-y: auto !important;
    border-radius: 14px !important;
  }

  .vietqr-body-grid {
    grid-template-columns: minmax(0, 1fr) !important;
  }

  .modal-action-buttons,
  .cmodal-footer {
    display: grid !important;
    grid-template-columns: minmax(0, 1fr) !important;
  }
}

.shipping-label-with-ghn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-wrap: nowrap;
}
</style>
