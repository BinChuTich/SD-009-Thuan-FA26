<script setup>

import { ref, computed, watch, onMounted, onUnmounted, nextTick } from 'vue'

import { useRouter, useRoute } from 'vue-router'

import api from '@/api'

import { formatCurrency } from '@/utils/dinhDang.js'

import {

  cartItems,

  addToCart,

  updateCartQuantity,

  removeFromCart,

  removeMultipleFromCart,

  clearCart,

  saveCart,

  resolveProductImageUrl,

  NEUTRAL_PRODUCT_PLACEHOLDER

} from '@/utils/luuTruGioHang.js'

import { getMergedProducts, clearSalesMapCache } from '@/utils/danhMucSanPham.js'

import { showAppConfirm, showAppAlert, showAppToast } from '@/utils/thongBaoDialog.js'

import { FALLBACK_PROVINCES, loadAdministrativeData, getWardsForProvince } from '@/utils/diaGioiHanhChinh.js'

import ModalDangNhap from '@/components/BocCuc/ModalDangNhap.vue'

import TheSanPham from '@/components/DungChung/TheSanPham.vue'

import { currentClientUser, isClientLoggedIn, loginClient } from '@/utils/taiKhoanKhachHang.js'

import { notifyOrderSuccess, fetchNotifications } from '@/utils/thongBao.js'
import { createBrandedQrDataUrl } from '@/utils/brandedQr.js'

import { calculateGhnShippingFee, getShippingConfig, invalidateShippingConfigCache } from '@/services/ghnService.js'
import GhnLogoBadge from '@/components/GhnLogoBadge.vue'



const router = useRouter()

const route = useRoute()



// ==========================================

// 1. QUẢN LÝ ĐĂNG NHẬP / MODAL TÀI KHOẢN

// ==========================================

const showLoginModal = ref(false)

const authInitialView = ref('login')



const openLogin = () => {

  authInitialView.value = 'login'

  showLoginModal.value = true

}



const openGoogleLogin = () => {

  authInitialView.value = 'login'

  showLoginModal.value = true

}



// Quản lý sổ địa chỉ của khách hàng đăng nhập

const savedAddresses = ref([])

const selectedAddressId = ref(null)

const addressModalVisible = ref(false)

const showAddressForm = ref(false)

const editingAddressId = ref(null)

const loadingAddresses = ref(false)

const savingAddress = ref(false)



const addrForm = ref({

  thanhPho: '',

  phuong: '',

  huyen: '',

  diaChiCuThe: '',

  macDinh: false

})

const addrWardsList = ref([])



const onAddrProvinceChange = async () => {

  addrForm.value.phuong = ''

  addrWardsList.value = []

  if (addrForm.value.thanhPho) {

    addrWardsList.value = await getWardsForProvince(addrForm.value.thanhPho)

  }

}



const openAddressModal = () => {

  addressModalVisible.value = true

  showAddressForm.value = false

  editingAddressId.value = null

}



const closeAddressModal = () => {

  addressModalVisible.value = false

  showAddressForm.value = false

  editingAddressId.value = null

}



const openAddAddressForm = () => {

  editingAddressId.value = null

  addrForm.value = {

    thanhPho: selectedProvince.value || '',

    phuong: '',

    huyen: '',

    diaChiCuThe: '',

    macDinh: savedAddresses.value.length === 0

  }

  if (addrForm.value.thanhPho) {

    onAddrProvinceChange()

  } else {

    addrWardsList.value = []

  }

  showAddressForm.value = true

}



const cancelAddressForm = () => {

  showAddressForm.value = false

  editingAddressId.value = null

}



const editAddress = async (addr) => {

  editingAddressId.value = addr.id

  addrForm.value = {

    thanhPho: addr.thanhPho || '',

    phuong: addr.phuong || '',

    huyen: addr.huyen || '',

    diaChiCuThe: addr.diaChiCuThe || '',

    macDinh: !!addr.macDinh

  }

  if (addr.thanhPho) {

    addrWardsList.value = await getWardsForProvince(addr.thanhPho)

  } else {

    addrWardsList.value = []

  }

  showAddressForm.value = true

}



const selectAddressForCheckout = async (addr) => {

  if (!addr) return

  selectedAddressId.value = addr.id

  streetAddress.value = addr.diaChiCuThe || ''

  selectedProvince.value = addr.thanhPho || ''

  clearError('streetAddress')

  clearError('selectedProvince')



  if (addr.thanhPho) {

    await reloadWards(addr.thanhPho)

    selectedWard.value = addr.phuong || ''

    clearError('selectedWard')

  }

  await updateGhnShipping()

}



const loadCustomerAddresses = async (customerId) => {

  if (!customerId) return

  loadingAddresses.value = true

  try {

    const res = await api.get(`/api/khach-hang/${customerId}/dia-chi`)

    const list = Array.isArray(res.data) ? res.data : []

    savedAddresses.value = list



    if (list.length > 0) {

      const currentSelected = list.find(a => a.id === selectedAddressId.value)

      const defaultAddr = currentSelected || list.find(a => a.macDinh) || list[0]

      if (defaultAddr && (!streetAddress.value || !selectedProvince.value || !selectedAddressId.value)) {

        await selectAddressForCheckout(defaultAddr)

      }

    }

  } catch (err) {

    console.warn('Lỗi tải danh sách địa chỉ:', err)

  } finally {

    loadingAddresses.value = false

  }

}



const saveAddress = async () => {

  if (!addrForm.value.thanhPho || !addrForm.value.thanhPho.trim()) {

    return showAppAlert('Vui lòng chọn Tỉnh / Thành phố!', 'Thiếu thông tin', 'warning')

  }

  if (!addrForm.value.phuong || !addrForm.value.phuong.trim()) {

    return showAppAlert('Vui lòng chọn Phường / Xã!', 'Thiếu thông tin', 'warning')

  }

  if (!addrForm.value.diaChiCuThe || !addrForm.value.diaChiCuThe.trim()) {

    return showAppAlert('Vui lòng nhập địa chỉ cụ thể (số nhà, ngõ, tên đường...)!', 'Thiếu thông tin', 'warning')

  }



  const customerId = currentClientUser.value?.id

  if (!customerId) return



  savingAddress.value = true

  const isCreating = !editingAddressId.value
  const editedId = editingAddressId.value

  try {

    const payload = {

      thanhPho: addrForm.value.thanhPho.trim(),

      huyen: addrForm.value.huyen ? addrForm.value.huyen.trim() : '',

      phuong: addrForm.value.phuong.trim(),

      diaChiCuThe: addrForm.value.diaChiCuThe.trim(),

      macDinh: addrForm.value.macDinh

    }



    let saved = null

    if (editingAddressId.value) {

      const res = await api.put(`/api/khach-hang/${customerId}/dia-chi/${editingAddressId.value}`, payload)

      saved = res.data

      showAppToast('Cập nhật địa chỉ và áp dụng cho đơn hàng hiện tại!', 'success')

    } else {

      const res = await api.post(`/api/khach-hang/${customerId}/dia-chi`, payload)

      saved = res.data

      showAppToast('Đã lưu và áp dụng địa chỉ mới cho đơn hàng hiện tại!', 'success')

    }



    showAddressForm.value = false
    editingAddressId.value = null

    await loadCustomerAddresses(customerId)

    await fetchPublicVouchers()



    const matchedAddr = savedAddresses.value.find(a => saved?.id != null && String(a.id) === String(saved.id)) || saved
    if (matchedAddr && (isCreating || String(selectedAddressId.value) === String(editedId) || !selectedAddressId.value)) {
      await selectAddressForCheckout(matchedAddr)
      addressModalVisible.value = false
    }

  } catch (err) {

    console.error('Lỗi lưu địa chỉ:', err)

    showAppAlert(err?.response?.data?.message || 'Không thể lưu địa chỉ khách hàng.', 'Lỗi lưu địa chỉ', 'error')

  } finally {

    savingAddress.value = false

  }

}



const setAsDefault = async (addressId) => {

  const customerId = currentClientUser.value?.id

  if (!customerId) return

  try {

    await api.put(`/api/khach-hang/${customerId}/dia-chi/${addressId}/mac-dinh`)

    showAppToast('Đã đặt làm địa chỉ mặc định!', 'success')

    await loadCustomerAddresses(customerId)

    await fetchPublicVouchers()

  } catch (err) {

    showAppAlert(err?.response?.data?.message || 'Không thể đặt địa chỉ mặc định.', 'Lỗi', 'error')

  }

}



const deleteAddress = async (addressId) => {

  const confirmed = await showAppConfirm('Bạn có chắc chắn muốn xóa địa chỉ này khỏi danh sách không?', 'Xác nhận xóa địa chỉ')

  if (!confirmed) return



  const customerId = currentClientUser.value?.id

  if (!customerId) return

  try {

    await api.delete(`/api/khach-hang/${customerId}/dia-chi/${addressId}`)

    showAppToast('Đã xóa địa chỉ thành công!', 'success')

    await loadCustomerAddresses(customerId)

    await fetchPublicVouchers()

    if (selectedAddressId.value === addressId) {

      selectedAddressId.value = null

      streetAddress.value = ''

      selectedProvince.value = ''

      selectedWard.value = ''

    }

  } catch (err) {

    showAppAlert(err?.response?.data?.message || 'Không thể xóa địa chỉ.', 'Lỗi', 'error')

  }

}



const syncCustomerProfileAndAddresses = async (forceSync = false) => {

  if (!isClientLoggedIn.value || !currentClientUser.value) {

    return

  }



  // Tự động điền họ tên, số điện thoại, email từ thông tin đăng nhập

  if (forceSync || !customerName.value) {

    customerName.value = currentClientUser.value.name || ''

  }

  if (forceSync || !customerEmail.value) {

    customerEmail.value = currentClientUser.value.email || ''

  }

  if (forceSync || !customerPhone.value) {

    customerPhone.value = currentClientUser.value.phone || ''

  }



  const customerId = currentClientUser.value.id

  if (!customerId) return



  try {

    const custRes = await api.get(`/api/khach-hang/${customerId}`)

    if (custRes.data) {

      if ((!customerPhone.value || forceSync) && custRes.data.soDienThoai) {

        customerPhone.value = custRes.data.soDienThoai

      }

      if ((!customerName.value || forceSync) && custRes.data.tenKhachHang) {

        customerName.value = custRes.data.tenKhachHang

      }

      if ((!customerEmail.value || forceSync) && custRes.data.email) {

        customerEmail.value = custRes.data.email

      }

      if (custRes.data.maKhachHang && !currentClientUser.value.maKhachHang) {

        currentClientUser.value.maKhachHang = custRes.data.maKhachHang

      }

    }

  } catch (e) {

    console.warn('Không thể lấy chi tiết khách hàng:', e)

  }



  await loadCustomerAddresses(customerId)

  await fetchPublicVouchers({ allowAutoApply: true })

}



watch(currentClientUser, async (newVal) => {

  if (newVal) {

    await syncCustomerProfileAndAddresses()

  } else {

    await resetCustomerFormToDefault()

    // Hoàn tất đặt lại trạng thái mặc định

  }

})



const handleLoginSuccess = async (userData) => {

  if (userData) {

    await syncCustomerProfileAndAddresses(true)

    await fetchPublicVouchers({ allowAutoApply: true })

  }

}



const _oldLoginHelper = (userData) => {

  if (userData) {

    if (!customerName.value) customerName.value = userData.name || ''

    if (!customerPhone.value) customerPhone.value = userData.phone || ''

    if (!customerEmail.value) customerEmail.value = userData.email || ''

  }

}



// ==========================================

// 2. FORM THÔNG TIN NGƯỜI NHẬN & ĐỊA CHỈ 2 CẤP MỚI

// ==========================================

const customerSalutation = ref('Anh')

const customerName = ref(currentClientUser.value?.name || '')

const customerPhone = ref(currentClientUser.value?.phone || '')

const customerEmail = ref(currentClientUser.value?.email || '')

const selectedProvince = ref('')

const selectedWard = ref('')

const streetAddress = ref('')



const hasOtherReceiver = ref(false)

const otherReceiverGender = ref('Nam')

const otherReceiverName = ref('')

const otherReceiverPhone = ref('')



const hasOrderNote = ref(false)

const orderNote = ref('')



const hasVatInvoice = ref(false)

const vatCompanyName = ref('')

const vatTaxCode = ref('')

const vatCompanyAddress = ref('')



const agreedTerms = ref(true)



const provincesList = ref(FALLBACK_PROVINCES.map(name => ({ name })))

const currentWards = ref([])



const errors = ref({

  customerName: '',

  customerPhone: '',

  customerEmail: '',

  selectedProvince: '',

  selectedWard: '',

  streetAddress: ''

})



const clearError = (field) => {

  if (errors.value[field]) {

    errors.value[field] = ''

  }

}



const reloadWards = async (provName) => {

  if (!provName) {

    currentWards.value = []

    selectedWard.value = ''

    return

  }

  const wards = await getWardsForProvince(provName)

  currentWards.value = wards

  // Không tự động chọn phường/xã, để khách hàng tự chọn

  if (selectedWard.value && !wards.some(w => w.name === selectedWard.value)) {

    selectedWard.value = ''

  }

}



const onProvinceChange = async () => {

  clearError('selectedProvince')

  if (selectedProvince.value) {

    await reloadWards(selectedProvince.value)

  }

  await updateGhnShipping()

}



const fullDeliveryAddress = computed(() => {

  const parts = [

    streetAddress.value,

    selectedWard.value,

    selectedProvince.value

  ].filter(Boolean)

  return parts.join(', ') || 'Chưa có địa chỉ cụ thể'

})



// ==========================================

// 3. PHƯƠNG THỨC THANH TOÁN (COD & VNPAY)

// Hỗ trợ COD, VietQR, VNPAY và MoMo thử nghiệm.

// ==========================================

const paymentMethod = ref('COD') // 'COD' | 'VIETQR' | 'VNPAY' | 'MOMO'



// ==========================================

// 4. QUẢN LÝ SẢN PHẨM TRONG GIỎ HÀNG

// ==========================================

const currentStep = ref('cart') // 'cart' | 'checkout'



const goToCheckoutStep = async () => {

  if (cartItems.value.length === 0) {

    showAppToast('Giỏ hàng của bạn đang trống!', 'warning')

    return

  }

  if (selectedItemIds.value.length === 0) {

    showAppToast('Vui lòng chọn ít nhất 1 sản phẩm để tiến hành thanh toán!', 'warning')

    return

  }

  justPlacedOrder.value = false

  await syncCartStock()

  if (activeCheckoutItems.value.length === 0) {

    showAppToast('Sản phẩm bạn chọn hiện đã hết hàng hoặc ngừng kinh doanh, không thể tiến hành thanh toán!', 'warning')

    return

  }

  if (availableVouchers.value.length === 0) {
    await fetchPublicVouchers({ allowAutoApply: true })
  } else {
    autoApplyBestVoucher({ forceBest: !userManuallyClearedVoucher.value })
  }

  currentStep.value = 'checkout'

  window.scrollTo({ top: 0, behavior: 'smooth' })

}



const backToCartStep = () => {

  currentStep.value = 'cart'

  window.scrollTo({ top: 0, behavior: 'smooth' })

}



const resolveProductImg = (item) => {

  const raw = item?.image || item?.anh || item?.hinhAnh || item?.anhDaiDien

  return resolveProductImageUrl(raw)

}

const disabledOldResolve = () => {

  const raw = item?.image || item?.anh || item?.hinhAnh

  if (!raw) return 'https://images.unsplash.com/photo-1521572267360-ee0c2909d518?w=200&q=80'

  if (raw.startsWith('http://') || raw.startsWith('https://') || raw.startsWith('data:')) return raw

  return `http://localhost:8080${raw.startsWith('/') ? '' : '/'}${raw}`

}



const onImgError = (e) => {

  e.target.src = NEUTRAL_PRODUCT_PLACEHOLDER

}



const isItemUnavailable = (item) => {
  if (!item) return true
  return Boolean(item.isDiscontinued) || (item.maxStock != null && Number(item.maxStock) <= 0)
}

const selectableCartItems = computed(() => {
  return cartItems.value.filter(item => !isItemUnavailable(item))
})

const selectedItemIds = ref(
  cartItems.value.filter(i => !isItemUnavailable(i)).map(i => i.variantId)
)
const justPlacedOrder = ref(false)
let prevCartIds = new Set(cartItems.value.map(i => i.variantId))



watch(cartItems, (newItems) => {

  const selectableIds = new Set(
    newItems.filter(i => !isItemUnavailable(i)).map(i => i.variantId)
  )

  const filtered = selectedItemIds.value.filter(id => selectableIds.has(id))
  const newlyAddedSelectable = newItems
    .filter(i => !prevCartIds.has(i.variantId) && selectableIds.has(i.variantId))
    .map(i => i.variantId)

  const nextSelected = newlyAddedSelectable.length > 0
    ? Array.from(new Set([...filtered, ...newlyAddedSelectable]))
    : filtered

  if (
    nextSelected.length !== selectedItemIds.value.length
    || nextSelected.some((id, idx) => id !== selectedItemIds.value[idx])
  ) {
    selectedItemIds.value = nextSelected
  }

  prevCartIds = new Set(newItems.map(i => i.variantId))

}, { deep: true })



const isAllSelected = computed(() => {

  return selectableCartItems.value.length > 0
    && selectableCartItems.value.every(i => selectedItemIds.value.includes(i.variantId))

})



const toggleSelectAll = () => {

  if (selectableCartItems.value.length === 0) {

    selectedItemIds.value = []

    return

  }

  if (isAllSelected.value) {

    selectedItemIds.value = []

  } else {

    selectedItemIds.value = selectableCartItems.value.map(i => i.variantId)

  }

}



const activeCheckoutItems = computed(() => {

  return cartItems.value.filter(item => !isItemUnavailable(item) && selectedItemIds.value.includes(item.variantId))

})



const originalSubtotal = computed(() => {

  return activeCheckoutItems.value.reduce((sum, item) => {

    const origin = (item.price != null && item.price > 0) ? item.price : (item.discountPrice || 0)

    return sum + origin * item.quantity

  }, 0)

})



const campaignDiscount = computed(() => {

  return activeCheckoutItems.value.reduce((sum, item) => {

    if (item.price && item.discountPrice && item.price > item.discountPrice) {

      return sum + (item.price - item.discountPrice) * item.quantity

    }

    return sum

  }, 0)

})



const selectedSubtotal = computed(() => {

  return activeCheckoutItems.value.reduce((sum, item) => {

    const p = item.discountPrice > 0 ? item.discountPrice : item.price

    return sum + p * item.quantity

  }, 0)

})

const checkoutOriginalSubtotal = computed(() => {
  return activeCheckoutItems.value.reduce((sum, item) => {
    const p = item.price || item.discountPrice || 0
    return sum + p * item.quantity
  }, 0)
})

const checkoutCampaignDiscount = computed(() => {
  return Math.max(0, checkoutOriginalSubtotal.value - selectedSubtotal.value)
})



const storeShippingConfig = ref({
  apDungMienPhiShip: true,
  nguongMienPhiShip: 500000,
  apDungFreeshipOnline: true,
  phiNgoaiThanhHaNoi: 30000
})

const isOnlineFreeshipEnabled = computed(() => {
  return storeShippingConfig.value?.apDungMienPhiShip !== false && storeShippingConfig.value?.apDungFreeshipOnline !== false
})

const freeshipThreshold = computed(() => {
  if (!isOnlineFreeshipEnabled.value) return 0
  return Number(storeShippingConfig.value?.nguongMienPhiShip ?? 500000)
})

const refreshOnlineShippingConfig = async ({ forceRefresh = false } = {}) => {
  try {
    storeShippingConfig.value = await getShippingConfig({ forceRefresh })
  } catch (e) {}
}

const remainingForFreeship = computed(() => {
  if (!isOnlineFreeshipEnabled.value) return 0
  return Math.max(0, freeshipThreshold.value - selectedSubtotal.value)
})

const freeshipProgressPercent = computed(() => {
  if (!isOnlineFreeshipEnabled.value) return 0
  if (selectedSubtotal.value <= 0) return 0
  if (freeshipThreshold.value <= 0) return 100
  return Math.min(100, Math.round((selectedSubtotal.value / freeshipThreshold.value) * 100))
})



const handleQtyChange = (variantId, delta, currentQty, maxStock) => {

  const limit = maxStock != null ? Number(maxStock) : 99

  if (limit <= 0 && delta > 0) return

  const newQty = currentQty + delta

  if (newQty <= 0) {

    handleRemove(variantId)

    return

  }

  if (limit > 0 && newQty > limit) {
    showAppToast(`Số lượng tồn kho tối đa là ${limit}`, 'warning')
    return
  }

  updateCartQuantity(variantId, newQty)

}

const handleQtyInput = (variantId, event, maxStock) => {
  const raw = event.target.value
  if (raw === '' || raw === null) return
  let val = parseInt(raw, 10)
  if (isNaN(val) || val < 1) val = 1
  const limit = maxStock != null ? Number(maxStock) : 99
  if (limit > 0 && val > limit) {
    val = limit
    event.target.value = limit
    showAppToast(`Số lượng tồn kho tối đa là ${limit}`, 'warning')
  }
  updateCartQuantity(variantId, val)
}

const handleQtyBlur = (variantId, event, maxStock) => {
  let val = parseInt(event.target.value, 10)
  const limit = maxStock != null ? Number(maxStock) : 99
  if (isNaN(val) || val < 1) val = 1
  if (limit > 0 && val > limit) {
    val = limit
    showAppToast(`Số lượng tồn kho tối đa là ${limit}`, 'warning')
  }
  event.target.value = val
  updateCartQuantity(variantId, val)
}



const handleRemove = async (variantId, name = '') => {

  const ok = await showAppConfirm(

      `Bạn có chắc muốn xóa sản phẩm ${name ? '"' + name + '"' : ''} khỏi giỏ hàng?`,

      'Xóa sản phẩm',

      {

        confirmText: 'Xác nhận',

        cancelText: 'Hủy bỏ',

        type: 'danger',

        isDanger: true

      }

  )

  if (ok) {

    removeFromCart(variantId)

    selectedItemIds.value = selectedItemIds.value.filter(id => id !== variantId)

    showAppToast('Đã xóa sản phẩm khỏi giỏ hàng', 'info')

  }

}



const handleClearCart = async () => {

  const ok = await showAppConfirm(

      'Bạn có chắc chắn muốn xóa tất cả sản phẩm khỏi giỏ hàng?',

      'Dọn sạch giỏ hàng',

      {

        confirmText: 'Xác nhận xóa',

        cancelText: 'Hủy bỏ',

        type: 'danger',

        isDanger: true

      }

  )

  if (ok) {

    clearCart()

    selectedItemIds.value = []

    showAppToast('Đã dọn sạch giỏ hàng', 'info')

  }

}



// ==========================================

// 5. MÃ GIẢM GIÁ (CHỈ FILL MÃ CÔNG KHAI)

// ==========================================

const voucherInput = ref('')

const appliedVoucher = ref(null)

const availableVouchers = ref([])

const allVouchers = ref([])



const voucherTab = ref('ALL') // 'ALL' | 'PERSONAL' | 'PUBLIC'
const voucherSelectionInitialized = ref(false)
const userManuallyClearedVoucher = ref(false)
const initialVoucherSnapshots = ref({})



const customerHasAccessToVoucher = (v) => {

  if (!v) return false

  if (!isVoucherPersonal(v)) return true // Mã công khai



  // Mã cá nhân: bắt buộc phải có tài khoản đăng nhập

  if (!isClientLoggedIn.value || !currentClientUser.value) {

    return false

  }



  const userId = currentClientUser.value.id

  const userName = (currentClientUser.value.name || '').trim().toLowerCase()

  const userCode = (currentClientUser.value.maKhachHang || '').trim().toLowerCase()

  const userEmail = (currentClientUser.value.email || '').trim().toLowerCase()

  const userPhone = (currentClientUser.value.phone || '').trim().toLowerCase()



  // 1. Kiểm tra qua idKhachHangList (Long/Number/String)

  if (Array.isArray(v.idKhachHangList) && v.idKhachHangList.length > 0) {

    if (userId && v.idKhachHangList.some(id => String(id) === String(userId))) {

      return true

    }

  }



  // 2. Kiểm tra qua danhSachKhachHang (tên khách, mã khách KHxxx, email, sđt)

  if (Array.isArray(v.danhSachKhachHang) && v.danhSachKhachHang.length > 0) {

    const match = v.danhSachKhachHang.some(item => {

      if (!item) return false

      const s = String(item).trim().toLowerCase()

      return (userName && s === userName) ||

          (userCode && s === userCode) ||

          (userEmail && s === userEmail) ||

          (userPhone && s === userPhone) ||

          (userName && (s.includes(userName) || userName.includes(s)))

    })

    if (match) return true

  }



  return false

}



const isVoucherPersonal = (v) => {

  if (!v) return false

  if (v.hinhThuc) {

    const h = String(v.hinhThuc).toUpperCase()

    if (h.includes('CÁ NHÂN') || h.includes('CA NHAN') || h === 'PERSONAL') return true

    if (h.includes('CÔNG KHAI') || h.includes('CONG KHAI') || h === 'PUBLIC') return false

  }

  return Array.isArray(v.idKhachHangList) && v.idKhachHangList.length > 0

}



const calculateDiscountForVoucher = (voucher, subtotal) => {
  if (!voucher || subtotal <= 0) return 0
  const minSpend = Number(voucher.hoaDonToiThieu || 0)
  if (subtotal < minSpend) return 0

  let disc = 0
  if (Number(voucher.loaiPhieuGiamGia) === 1 || String(voucher.loaiPhieuGiamGia) === '%' || String(voucher.loaiPhieuGiamGia) === 'PHAN_TRAM') {
    const percent = Number(voucher.giaTriGiamGia || 0)
    disc = Math.round((subtotal * percent) / 100)
    const maxDiscount = Number(voucher.giamToiDa || 0)
    if (maxDiscount > 0) {
      disc = Math.min(disc, maxDiscount)
    }
  } else {
    disc = Number(voucher.giaTriGiamGia || 0)
  }
  return Math.min(disc, subtotal)
}

const formatVoucherDiscountLabel = (voucher) => {
  if (!voucher) return ''
  if (Number(voucher.loaiPhieuGiamGia) === 1 || String(voucher.loaiPhieuGiamGia) === '%' || String(voucher.loaiPhieuGiamGia) === 'PHAN_TRAM') {
    const max = Number(voucher.giamToiDa || 0)
    return `Giảm ${Number(voucher.giaTriGiamGia || 0)}%${max > 0 ? ` · Tối đa ${formatCurrency(max)}` : ''}`
  }
  return `Giảm ${formatCurrency(voucher.giaTriGiamGia || 0)}`
}

const isVoucherActiveAndValid = (v, subtotal = 0) => {
  if (!v) return false
  const nowTime = Date.now()
  const isValidDate = (d) => d && !isNaN(new Date(d).getTime())

  // 1. Phải đang hoạt động (trangThai == 1)
  if (v.trangThai != null && Number(v.trangThai) !== 1) return false

  // 2. Còn số lượng sử dụng (> 0)
  if (v.soLuongSuDung != null && Number(v.soLuongSuDung) <= 0) return false

  // 3. Trong thời hạn hiệu lực
  if (isValidDate(v.ngayBatDau) && new Date(v.ngayBatDau).getTime() > nowTime) return false
  if (isValidDate(v.ngayKetThuc) && new Date(v.ngayKetThuc).getTime() < nowTime) return false

  // 4. Nếu là mã cá nhân, khách phải có quyền truy cập
  if (isVoucherPersonal(v) && !customerHasAccessToVoucher(v)) return false

  // 5. Kiểm tra giá trị đơn hàng tối thiểu nếu subtotal > 0
  if (subtotal > 0) {
    const minSpend = Number(v.hoaDonToiThieu || 0)
    if (subtotal < minSpend) return false
  }

  return true
}

// 1. Danh sách tất cả các voucher ĐỦ ĐIỀU KIỆN cho đơn hàng hiện tại (theo selectedSubtotal)
// Sắp xếp: Mức giảm thực tế cao nhất (Tốt nhất) -> Đơn tối thiểu thấp hơn -> ID mới hơn
const eligibleVouchersSorted = computed(() => {
  const sub = Number(selectedSubtotal.value || 0)
  if (sub <= 0 || !availableVouchers.value || availableVouchers.value.length === 0) return []

  // CHỈ LẤY CÁC MÃ ĐỦ ĐIỀU KIỆN: hoạt động, còn lượt, trong hạn, khách có quyền VÀ sub >= hoaDonToiThieu!
  const eligible = availableVouchers.value.filter(v => isVoucherActiveAndValid(v, sub) && calculateDiscountForVoucher(v, sub) > 0)

  return [...eligible].sort((a, b) => {
    const discA = calculateDiscountForVoucher(a, sub)
    const discB = calculateDiscountForVoucher(b, sub)
    if (discB !== discA) return discB - discA
    const minA = Number(a.hoaDonToiThieu || 0)
    const minB = Number(b.hoaDonToiThieu || 0)
    if (minA !== minB) return minA - minB
    return (b.id || 0) - (a.id || 0)
  })
})

const isVoucherEligibleNow = (v) => {
  const sub = Number(selectedSubtotal.value || 0)
  if (sub <= 0 || !v) return false
  return isVoucherActiveAndValid(v, sub) && calculateDiscountForVoucher(v, sub) > 0
}

const getVoucherMissingAmount = (v) => {
  const sub = Number(selectedSubtotal.value || 0)
  const minSpend = Number(v?.hoaDonToiThieu || 0)
  return Math.max(0, minSpend - sub)
}

// Danh sách tất cả các voucher khả dụng cho tài khoản hiện tại (bao gồm cả mã chưa đủ điều kiện)
const allAccessibleVouchersSorted = computed(() => {
  if (!availableVouchers.value || availableVouchers.value.length === 0) return []
  const sub = Number(selectedSubtotal.value || 0)
  const accessible = availableVouchers.value.filter(v => isVoucherActiveAndValid(v, 0))

  return [...accessible].sort((a, b) => {
    const eligA = sub > 0 && isVoucherActiveAndValid(a, sub) && calculateDiscountForVoucher(a, sub) > 0 ? 1 : 0
    const eligB = sub > 0 && isVoucherActiveAndValid(b, sub) && calculateDiscountForVoucher(b, sub) > 0 ? 1 : 0
    if (eligB !== eligA) return eligB - eligA
    if (eligA === 1) {
      const discA = calculateDiscountForVoucher(a, sub)
      const discB = calculateDiscountForVoucher(b, sub)
      if (discB !== discA) return discB - discA
    }
    const minA = Number(a.hoaDonToiThieu || 0)
    const minB = Number(b.hoaDonToiThieu || 0)
    if (minA !== minB) return minA - minB
    return (b.id || 0) - (a.id || 0)
  })
})

// 2. Tra cứu thứ hạng của mã: CHỈ hiển thị chữ "Tốt nhất" cho mã số 1, các mã khác chỉ sắp xếp theo thứ tự
const getVoucherRankInfo = (voucherId) => {
  if (!voucherId) return null
  const list = eligibleVouchersSorted.value
  const idx = list.findIndex(v => v.id === voucherId)
  if (idx === 0) {
    return { rank: 1, text: 'Tốt nhất', badgeClass: 'rank-badge-best' }
  }
  // Các mã khác chỉ sắp xếp theo thứ tự, không hiển thị chữ Tốt nhì, Tốt 3...
  return null
}

// 3. ID của mã tốt nhất hiện tại
const bestVoucherId = computed(() => {
  return eligibleVouchersSorted.value[0]?.id || null
})

// 4. Danh sách voucher hiển thị theo tab (HIỂN THỊ CẢ MÃ ĐỦ VÀ CHƯA ĐỦ ĐIỀU KIỆN)
const sortedAvailableVouchers = computed(() => {
  const list = allAccessibleVouchersSorted.value
  if (!list || list.length === 0) return []

  if (voucherTab.value === 'PERSONAL') {
    return list.filter(v => isVoucherPersonal(v))
  } else if (voucherTab.value === 'PUBLIC') {
    return list.filter(v => !isVoucherPersonal(v))
  }
  return list
})

// 5. Đếm số lượng mã cho từng tab
const personalVouchersCount = computed(() => {
  return allAccessibleVouchersSorted.value.filter(v => isVoucherPersonal(v)).length
})

const publicVouchersCount = computed(() => {
  return allAccessibleVouchersSorted.value.filter(v => !isVoucherPersonal(v)).length
})

const hasPersonalVouchers = computed(() => {
  return availableVouchers.value.some(v => isVoucherPersonal(v))
})

// 6. Tự động áp dụng mã tốt nhất cho đơn hàng (hoặc gỡ bỏ mã cũ nếu không còn mã nào đủ điều kiện)
const autoApplyBestVoucher = ({ forceBest = false } = {}) => {
  const currentSub = Number(selectedSubtotal.value || 0)
  if (currentSub <= 0) {
    appliedVoucher.value = null
    return
  }

  const eligible = eligibleVouchersSorted.value
  if (!eligible || eligible.length === 0) {
    appliedVoucher.value = null
    return
  }

  const bestVoucher = eligible[0]
  const bestDiscount = calculateDiscountForVoucher(bestVoucher, currentSub)

  // Nếu chưa có mã nào đang áp dụng:
  if (!appliedVoucher.value) {
    if ((!userManuallyClearedVoucher.value || forceBest) && bestDiscount > 0) {
      appliedVoucher.value = {
        id: bestVoucher.id,
        code: bestVoucher.maPhieuGiamGia,
        name: bestVoucher.tenPhieuGiamGia,
        discount: bestDiscount,
        minSpend: Number(bestVoucher.hoaDonToiThieu || 0),
        raw: bestVoucher,
        isAuto: true
      }
    }
    return
  }

  // Nếu đang có mã áp dụng:
  const currentId = appliedVoucher.value.id
  const currentCode = (appliedVoucher.value.code || '').trim().toUpperCase()
  const currentRaw = eligible.find(v => (currentId && v.id === currentId) || (v.maPhieuGiamGia || '').toUpperCase() === currentCode)

  // Nếu mã hiện tại KHÔNG CÒN ĐỦ ĐIỀU KIỆN (do bớt sản phẩm, hết hạn, v.v.):
  if (!currentRaw) {
    if (bestDiscount > 0) {
      appliedVoucher.value = {
        id: bestVoucher.id,
        code: bestVoucher.maPhieuGiamGia,
        name: bestVoucher.tenPhieuGiamGia,
        discount: bestDiscount,
        minSpend: Number(bestVoucher.hoaDonToiThieu || 0),
        raw: bestVoucher,
        isAuto: true
      }
    } else {
      appliedVoucher.value = null
    }
    return
  }

  // Nếu mã hiện tại vẫn đủ điều kiện: Cập nhật lại số tiền giảm theo subtotal mới
  const currentDisc = calculateDiscountForVoucher(currentRaw, currentSub)
  appliedVoucher.value.discount = currentDisc
  appliedVoucher.value.raw = currentRaw
  appliedVoucher.value.minSpend = Number(currentRaw.hoaDonToiThieu || 0)

  // Nếu mã hiện tại là mã do hệ thống tự động chọn (isAuto) hoặc cần ép chọn tốt nhất, và có mã khác tốt hơn -> đổi sang mã tốt nhất
  if ((appliedVoucher.value.isAuto || forceBest) && bestDiscount > currentDisc) {
    appliedVoucher.value = {
      id: bestVoucher.id,
      code: bestVoucher.maPhieuGiamGia,
      name: bestVoucher.tenPhieuGiamGia,
      discount: bestDiscount,
      minSpend: Number(bestVoucher.hoaDonToiThieu || 0),
      raw: bestVoucher,
      isAuto: true
    }
  }
}

const fetchPublicVouchers = async ({ allowAutoApply = false } = {}) => {
  try {
    const res = await api.get('/api/phieu-giam-gia')
    const list = Array.isArray(res.data) ? res.data : (res.data?.content || [])
    if (!voucherSelectionInitialized.value) {
      initialVoucherSnapshots.value = Object.fromEntries(list.map(v => [String(v.id), JSON.parse(JSON.stringify(v))]))
    }
    allVouchers.value = list
    // Lọc các mã đang hoạt động hợp lệ chung
    availableVouchers.value = list.filter(v => isVoucherActiveAndValid(v, 0))
    if (!voucherSelectionInitialized.value || allowAutoApply) {
      autoApplyBestVoucher({ forceBest: !voucherSelectionInitialized.value })
      voucherSelectionInitialized.value = true
    }
  } catch (e) {
    console.warn('Lỗi tải phiếu giảm giá công khai:', e)
  }
}

const formatCurrencyShort = (val) => {
  const num = Number(val || 0)
  if (num >= 1000000 && num % 1000000 === 0) return `${num / 1000000}tr`
  if (num >= 1000 && num % 1000 === 0) return `${num / 1000}k`
  return formatCurrency(num)
}

const handleApplyVoucher = async (codeToApply) => {

  const code = (codeToApply || voucherInput.value || '').trim().toUpperCase()

  if (!code) return

  if (selectedSubtotal.value <= 0) {

    await showAppAlert('Vui lòng chọn ít nhất một sản phẩm trong giỏ hàng trước khi áp dụng mã giảm giá!', 'Chưa chọn sản phẩm', 'warning')

    return

  }



  let voucher = availableVouchers.value.find(v => (v.maPhieuGiamGia || '').toUpperCase() === code)

  if (!voucher) {

    voucher = allVouchers.value.find(v => (v.maPhieuGiamGia || '').toUpperCase() === code)

    if (voucher && isVoucherPersonal(voucher)) {

      const currentUserId = currentClientUser.value?.id

      const hasAccess = customerHasAccessToVoucher(voucher)

      if (!hasAccess) {

        await showAppAlert('Mã giảm giá này là mã riêng tư và không áp dụng cho tài khoản của bạn!', 'Mã không hợp lệ', 'error')

        return

      }

    }

  }

  if (!voucher) {

    await showAppAlert(`Mã giảm giá '${code}' không hợp lệ hoặc không có trong hệ thống!`, 'Mã giảm giá', 'error')

    return

  }



  const minSpend = Number(voucher.hoaDonToiThieu || 0)

  if (selectedSubtotal.value < minSpend) {

    await showAppAlert(`Đơn hàng chưa đủ điều kiện! Mã ${voucher.maPhieuGiamGia} yêu cầu giá trị đơn tối thiểu từ ${formatCurrency(minSpend)}.`, 'Chưa đủ điều kiện', 'warning')

    return

  }



  const disc = calculateDiscountForVoucher(voucher, selectedSubtotal.value)

  userManuallyClearedVoucher.value = false
  appliedVoucher.value = {

    id: voucher.id,

    code: voucher.maPhieuGiamGia,

    name: voucher.tenPhieuGiamGia,

    discount: disc,

    minSpend: minSpend,

    raw: voucher,

    isAuto: false

  }

  voucherInput.value = ''

}



const applyCouponDirectly = (voucher) => {
  if (appliedVoucher.value?.id === voucher.id) {
    // Nếu bấm lại vào mã đang dùng thì hủy áp dụng
    userManuallyClearedVoucher.value = true
    appliedVoucher.value = null
    return
  }
  if (!isVoucherEligibleNow(voucher)) {
    const missing = getVoucherMissingAmount(voucher)
    showAppToast(
      missing > 0
        ? `Đơn hàng cần mua thêm ${formatCurrency(missing)} để áp dụng mã ${voucher.maPhieuGiamGia}`
        : `Mã ${voucher.maPhieuGiamGia} hiện chưa đủ điều kiện áp dụng cho đơn hàng này`,
      'warning'
    )
    return
  }
  userManuallyClearedVoucher.value = false
  const currentSub = Number(selectedSubtotal.value || 0)
  const disc = calculateDiscountForVoucher(voucher, currentSub)
  appliedVoucher.value = {
    id: voucher.id,
    code: voucher.maPhieuGiamGia,
    name: voucher.tenPhieuGiamGia,
    discount: disc,
    minSpend: Number(voucher.hoaDonToiThieu || 0),
    raw: voucher,
    isAuto: false // Người dùng chủ động chọn
  }
}



const handleRemoveVoucher = () => {

  userManuallyClearedVoucher.value = true
  appliedVoucher.value = null

}



const suggestedCodes = computed(() => {

  const codes = []

  // Chỉ lấy các mã voucher CÔNG KHAI thực tế từ database của Admin

  if (sortedAvailableVouchers.value && sortedAvailableVouchers.value.length > 0) {

    sortedAvailableVouchers.value.forEach(v => {

      if (v.maPhieuGiamGia && !codes.includes(v.maPhieuGiamGia)) {

        codes.push(v.maPhieuGiamGia)

      }

    })

  }

  return codes

})



const applySuggestedCode = (code) => {

  if (appliedVoucher.value?.code === code) {

    handleRemoveVoucher()

    return

  }

  voucherInput.value = code

  handleApplyVoucher(code)

}



// Khi giỏ hàng / số lượng / danh sách chọn đổi, tự động cập nhật hoặc chuyển về voucher tốt nhất hợp lệ (hoặc xóa nếu không còn đủ ĐK)
watch(selectedSubtotal, (newSub) => {
  if (newSub <= 0) {
    appliedVoucher.value = null
    return
  }
  userManuallyClearedVoucher.value = false
  autoApplyBestVoucher({ forceBest: false })
})

watch(selectedItemIds, () => {
  if (Number(selectedSubtotal.value || 0) <= 0) {
    appliedVoucher.value = null
    return
  }
  userManuallyClearedVoucher.value = false
  autoApplyBestVoucher({ forceBest: false })
}, { deep: true })



// ==========================================

// 6. TÍNH PHÍ VẬN CHUYỂN GHN & THỜI GIAN GIAO HÀNG (API GHN TỪ BÁN HÀNG TẠI QUẦY)

// ==========================================

const calculatedGhnFee = ref(0)

const ghnLeadTime = ref('')

const ghnShippingDesc = ref('')

const ghnLoading = ref(false)



const updateGhnShipping = async () => {

  if (!selectedProvince.value) {

    calculatedGhnFee.value = 0

    ghnLeadTime.value = ''

    ghnShippingDesc.value = ''

    return

  }

  ghnLoading.value = true

  try {

    const res = await calculateGhnShippingFee({

      provinceName: selectedProvince.value,

      wardName: selectedWard.value || '',

      fullAddress: fullDeliveryAddress.value || streetAddress.value || '',

      weightGram: Math.max(200, activeCheckoutItems.value.length * 200),

      insuranceValue: selectedSubtotal.value,

      orderSubtotal: selectedSubtotal.value,

      channel: 'ONLINE'

    })

    if (res && res.fee != null) {

      calculatedGhnFee.value = Number(res.fee)

      ghnShippingDesc.value = res.regionDescription || ''

      ghnLeadTime.value = res.leadTime || (res.regionDescription ? res.regionDescription : 'Dự kiến 2 - 3 ngày')

    }

  } catch (e) {

    console.warn('Lỗi tính phí ship GHN:', e)

  } finally {

    ghnLoading.value = false

  }

}



async function resetCustomerFormToDefault() {

  customerName.value = ''

  customerPhone.value = ''

  customerEmail.value = ''

  streetAddress.value = ''

  selectedProvince.value = ''

  selectedWard.value = ''

  currentWards.value = []

  savedAddresses.value = []

  selectedAddressId.value = null

  addressModalVisible.value = false

  showAddressForm.value = false

  voucherTab.value = 'ALL'

  voucherInput.value = ''



  if (appliedVoucher.value && isVoucherPersonal(appliedVoucher.value.raw)) {

    appliedVoucher.value = null

  }



  errors.value = {

    customerName: '',

    customerPhone: '',

    customerEmail: '',

    selectedProvince: '',

    selectedWard: '',

    streetAddress: ''

  }



  calculatedGhnFee.value = 0

  ghnLeadTime.value = ''

  ghnShippingDesc.value = ''



  await fetchPublicVouchers({ allowAutoApply: true })

}



watch([selectedProvince, selectedWard, streetAddress, selectedSubtotal], () => {

  updateGhnShipping()

})



// ==========================================

// 7. TÍNH TOÁN TỔNG KẾT TÀI CHÍNH

// ==========================================

const hasEnteredAddress = computed(() => {

  return !!(selectedProvince.value && selectedWard.value)

})



const shippingFee = computed(() => {

  if (appliedVoucher.value?.code === 'FREESHIP') return 0

  if (!hasEnteredAddress.value) return null

  return calculatedGhnFee.value != null ? calculatedGhnFee.value : 0

})



const voucherDiscount = computed(() => {

  if (!appliedVoucher.value) return 0

  // Luôn tính lại trên tổng tiền hàng hiện tại. giamToiDa chỉ là mức trần;
  // không tái sử dụng số giảm cũ khi giỏ hàng/giá sản phẩm đã thay đổi.
  const source = appliedVoucher.value.raw
    || availableVouchers.value.find(v => String(v.id) === String(appliedVoucher.value.id))
  if (source) return calculateDiscountForVoucher(source, selectedSubtotal.value)
  return Math.min(Number(appliedVoucher.value.discount || 0), selectedSubtotal.value)

})



const finalTotal = computed(() => {

  if (activeCheckoutItems.value.length === 0) return 0

  const ship = shippingFee.value || 0

  return Math.max(0, selectedSubtotal.value - voucherDiscount.value + ship)

})



// ==========================================

// 8. ĐẶT HÀNG & THANH TOÁN

// ==========================================

const submitting = ref(false)

const showConfirmOrderModal = ref(false)
const showCartVoucherWarning = ref(false)
const cartVoucherWarning = ref(null)
const keepPreviousVoucherValue = ref(false)
const showPriceChangeModal = ref(false)
const priceChangeItems = ref([])
const priceChangeOldSubtotal = ref(0)
const priceChangeNewSubtotal = ref(0)

const orderSuccess = ref(false)

const createdOrder = ref(null)

const copySuccess = ref(false)

const voucherChangedFromSnapshot = (oldV, liveV) => {
  if (!oldV || !liveV) return true
  return String(oldV.maPhieuGiamGia || '') !== String(liveV.maPhieuGiamGia || '')
    || String(oldV.tenPhieuGiamGia || '') !== String(liveV.tenPhieuGiamGia || '')
    || Number(oldV.loaiPhieuGiamGia ?? 0) !== Number(liveV.loaiPhieuGiamGia ?? 0)
    || Number(oldV.giaTriGiamGia || 0) !== Number(liveV.giaTriGiamGia || 0)
    || Number(oldV.giamToiDa || 0) !== Number(liveV.giamToiDa || 0)
    || Number(oldV.hoaDonToiThieu || 0) !== Number(liveV.hoaDonToiThieu || 0)
    || Number(oldV.trangThai ?? 1) !== Number(liveV.trangThai ?? 1)
    || String(oldV.ngayBatDau || '') !== String(liveV.ngayBatDau || '')
    || String(oldV.ngayKetThuc || '') !== String(liveV.ngayKetThuc || '')
    || (Number(oldV.soLuongSuDung ?? 1) <= 0) !== (Number(liveV.soLuongSuDung ?? 1) <= 0)
}

const findBestCartVoucher = (list) => [...list]
  .filter(v => isVoucherActiveAndValid(v, Number(selectedSubtotal.value || 0)))
  .sort((a, b) => calculateDiscountForVoucher(b, selectedSubtotal.value) - calculateDiscountForVoucher(a, selectedSubtotal.value))[0] || null

const openCartVoucherWarning = (reason, oldVoucher, newVoucher, oldVoucherUsable = false) => {
  cartVoucherWarning.value = {
    reason,
    oldVoucher,
    newVoucher,
    oldDiscount: oldVoucher ? calculateDiscountForVoucher(oldVoucher, selectedSubtotal.value) : 0,
    newDiscount: newVoucher ? calculateDiscountForVoucher(newVoucher, selectedSubtotal.value) : 0,
    oldVoucherUsable
  }
  showConfirmOrderModal.value = false
  showCartVoucherWarning.value = true
}

const verifyFrozenVoucherBeforeOrder = async () => {
  try {
    const res = await api.get('/api/phieu-giam-gia', { params: { _ts: Date.now() } })
    const liveList = Array.isArray(res.data) ? res.data : (res.data?.content || [])
    const current = appliedVoucher.value
    const oldSnapshot = current?.raw || null
    const liveCurrent = current
      ? liveList.find(v => String(v.id) === String(current.id) || v.maPhieuGiamGia === current.code)
      : null
    const best = findBestCartVoucher(liveList)

    if (current && (!liveCurrent || !isVoucherActiveAndValid(liveCurrent, selectedSubtotal.value))) {
      openCartVoucherWarning(
        !liveCurrent
          ? `Phiếu giảm giá “${current.code}” đã bị xóa khỏi hệ thống.`
          : `Phiếu giảm giá “${current.code}” đã ngưng hoạt động, hết hạn, hết lượt hoặc không còn đủ điều kiện.`,
        oldSnapshot || current,
        best && String(best.id) !== String(current.id) ? best : null,
        false
      )
      return false
    }

    if (current && voucherChangedFromSnapshot(oldSnapshot, liveCurrent)) {
      openCartVoucherWarning(`Phiếu giảm giá “${current.code}” vừa được admin chỉnh sửa.`, oldSnapshot, liveCurrent, true)
      return false
    }

    const oldDiscount = current ? calculateDiscountForVoucher(oldSnapshot, selectedSubtotal.value) : 0
    const bestDiscount = best ? calculateDiscountForVoucher(best, selectedSubtotal.value) : 0
    if (best && String(best.id) !== String(current?.id) && bestDiscount > oldDiscount) {
      const originalBest = initialVoucherSnapshots.value[String(best.id)] || null
      if (!originalBest || voucherChangedFromSnapshot(originalBest, best)) {
        openCartVoucherWarning(
          originalBest
            ? `Phiếu giảm giá “${best.maPhieuGiamGia}” vừa được sửa và có ưu đãi tốt hơn.`
            : `Admin vừa thêm phiếu giảm giá mới “${best.maPhieuGiamGia}” có ưu đãi tốt hơn.`,
          oldSnapshot,
          best,
          !!current
        )
        return false
      }
    }
    return true
  } catch (error) {
    console.warn('Không thể kiểm tra voucher trước khi đặt hàng:', error)
    return true
  }
}

const cancelCartVoucherWarning = async () => {
  // Dừng đặt hàng và trả khách về màn checkout. Danh sách voucher được tải
  // mới và vốn đã sắp theo mức giảm tốt nhất để khách chọn lại.
  appliedVoucher.value = null
  keepPreviousVoucherValue.value = false
  showCartVoucherWarning.value = false
  cartVoucherWarning.value = null
  showConfirmOrderModal.value = false
  await fetchPublicVouchers()
  voucherTab.value = 'ALL'
  await nextTick()
  document.querySelector('.summary-section-box .voucher-input-action-row')?.scrollIntoView({
    behavior: 'smooth',
    block: 'center'
  })
}

const applyCartVoucherWarning = () => {
  const next = cartVoucherWarning.value?.newVoucher || null
  appliedVoucher.value = next ? {
    id: next.id,
    code: next.maPhieuGiamGia,
    name: next.tenPhieuGiamGia,
    discount: calculateDiscountForVoucher(next, selectedSubtotal.value),
    minSpend: Number(next.hoaDonToiThieu || 0),
    raw: JSON.parse(JSON.stringify(next)),
    isAuto: false
  } : null
  keepPreviousVoucherValue.value = false
  if (next) initialVoucherSnapshots.value[String(next.id)] = JSON.parse(JSON.stringify(next))
  showCartVoucherWarning.value = false
  cartVoucherWarning.value = null
  showConfirmOrderModal.value = true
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

  showAppToast(`Thanh toán VNPAY thành công cho đơn hàng #${orderCode}!`, 'success')

  if (currentClientUser.value?.id) {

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

      showAppToast('Hệ thống chưa ghi nhận thanh toán. Vui lòng thử lại sau khi hoàn tất chuyển khoản!', 'info')

    }

  } catch (err) {

    if (isManual) {

      showAppToast('Chưa thể kiểm tra trạng thái lúc này. Vui lòng thử lại sau!', 'warning')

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

    if (currentClientUser.value?.id) {

      router.push(`/don-hang?code=${code}`)

    } else {

      router.push(`/tra-cuu?code=${code}`)

    }

  }

}



// Quản lý trạng thái chuyển khoản VietQR Napas 247

const showVietQrModal = ref(false)

const vietQrData = ref(null)

const qrOrderCode = ref('')

const qrAmount = ref(0)
const vietQrRemainingSeconds = ref(0)
const showMomoQrModal = ref(false)
const momoQrImage = ref('')
const momoOrderCode = ref('')
const momoAmount = ref(0)
const momoPaymentUrl = ref('')
const momoRemainingSeconds = ref(0)

const copiedField = ref('')

let paymentPollTimer = null
let momoCountdownTimer = null
let vietQrCountdownTimer = null

const vietQrCountdownText = computed(() => {
  const seconds = Math.max(0, Number(vietQrRemainingSeconds.value || 0))
  const minutes = Math.floor(seconds / 60)
  const rest = seconds % 60
  return `${String(minutes).padStart(2, '0')}:${String(rest).padStart(2, '0')}`
})

const stopVietQrCountdown = () => {
  if (vietQrCountdownTimer) clearInterval(vietQrCountdownTimer)
  vietQrCountdownTimer = null
}

const startVietQrCountdown = (expiresAt) => {
  stopVietQrCountdown()
  const update = () => {
    vietQrRemainingSeconds.value = Math.max(0, Math.ceil((Number(expiresAt || 0) - Date.now()) / 1000))
    if (vietQrRemainingSeconds.value <= 0) stopVietQrCountdown()
  }
  update()
  vietQrCountdownTimer = setInterval(update, 1000)
}

const momoCountdownText = computed(() => {
  const seconds = Math.max(0, Number(momoRemainingSeconds.value || 0))
  const minutes = Math.floor(seconds / 60)
  const rest = seconds % 60
  return `${String(minutes).padStart(2, '0')}:${String(rest).padStart(2, '0')}`
})

const stopMomoCountdown = () => {
  if (momoCountdownTimer) clearInterval(momoCountdownTimer)
  momoCountdownTimer = null
}

const startMomoCountdown = (expiresAt) => {
  stopMomoCountdown()
  const update = () => {
    momoRemainingSeconds.value = Math.max(0, Math.ceil((Number(expiresAt || 0) - Date.now()) / 1000))
    if (momoRemainingSeconds.value <= 0) stopMomoCountdown()
  }
  update()
  momoCountdownTimer = setInterval(update, 1000)
}

const getClientLanOrigin = async () => {
  // Nếu khách đang truy cập bằng domain/IP khác máy chủ, URL hiện tại chính
  // là địa chỉ có thể truy cập được. Chỉ đổi localhost sang IP LAN khi chạy
  // demo trực tiếp trên máy phát QR.
  const localHost = ['localhost', '127.0.0.1'].includes(window.location.hostname)
  if (!localHost) return window.location.origin
  try {
    const response = await api.get('/api/pos-sync/lan-ip', { timeout: 3000 })
    const host = response.data?.primaryIp
    if (host) return `${window.location.protocol}//${host}:${window.location.port || '5174'}`
  } catch (e) {}
  return window.location.origin
}

const buildVietQrDemoImage = async (code, amount) => {
  const clientOrigin = await getClientLanOrigin()
  let token = ''
  let expiresIn = 300
  try {
    const sessionResponse = await api.post('/api/payment/demo/create', null, {
      params: { maHoaDon: code, soTien: amount },
      timeout: 8000
    })
    token = String(sessionResponse.data?.token || '')
    expiresIn = Math.min(300, Math.max(1, Number(sessionResponse.data?.expiresIn || 300)))
  } catch (e) {
    // Tương thích backend cũ chưa có /demo/create: màn hình điện thoại
    // sẽ xác nhận qua /confirm-transfer bằng mã hóa đơn và số tiền.
    console.warn('Backend chưa hỗ trợ phiên VietQR demo, dùng chế độ tương thích:', e)
  }
  const query = new URLSearchParams({ c: code, a: String(amount) })
  if (token) query.set('t', token)
  const qrImage = await createBrandedQrDataUrl(`${clientOrigin}/thanh-toan/vietqr-demo?${query}`, 'vietqr')
  // Đơn online tự hủy sau 5 phút, vì vậy không để phiên QR phía giao diện dài hơn đơn hàng.
  return { qrImage, expiresAt: Date.now() + expiresIn * 1000 }
}

const startMomoPolling = (code) => {
  stopPaymentPolling()
  paymentPollTimer = setInterval(async () => {
    try {
      const response = await api.get(`/api/payment/check-status/${code}`)
      if (response.data?.daThanhToan) {
        stopPaymentPolling()
        stopMomoCountdown()
        showMomoQrModal.value = false
        showAppToast(`Thanh toán MoMo thành công cho đơn hàng #${code}!`, 'success')
        router.push(currentClientUser.value?.id ? `/don-hang?code=${code}` : `/tra-cuu?code=${code}`)
      }
    } catch (e) {}
  }, 3000)
}

const viewMomoOrder = () => {
  stopPaymentPolling()
  stopMomoCountdown()
  showMomoQrModal.value = false
  const code = momoOrderCode.value
  router.push(currentClientUser.value?.id ? `/don-hang?code=${code}` : `/tra-cuu?code=${code}`)
}

const resetCheckoutStateAfterModalDismiss = () => {
  currentStep.value = 'cart'
  selectedItemIds.value = []
  appliedVoucher.value = null
  justPlacedOrder.value = false
  if (route.query.step) {
    router.replace({ path: '/gio-hang', query: {} }).catch(() => {})
  }
}

const dismissMomoQrModal = () => {
  stopPaymentPolling()
  stopMomoCountdown()
  showMomoQrModal.value = false
  resetCheckoutStateAfterModalDismiss()
}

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
        stopVietQrCountdown()

        showVietQrModal.value = false

        showAppToast(`Thanh toán VietQR thành công cho đơn hàng #${maHoaDon}!`, 'success')

        if (currentClientUser.value?.id) {

          router.push(`/don-hang?code=${maHoaDon}`)

        } else {

          router.push(`/tra-cuu?code=${maHoaDon}`)

        }

      }

    } catch (e) {}

  }, 3000)

}



const copyText = (text, fieldName) => {

  if (!text && text !== 0) return

  navigator.clipboard.writeText(String(text)).then(() => {

    copiedField.value = fieldName

    setTimeout(() => {

      if (copiedField.value === fieldName) copiedField.value = ''

    }, 2000)

  })

}



const viewVietQrOrder = () => {

  stopPaymentPolling()
  stopVietQrCountdown()

  showVietQrModal.value = false

  const code = qrOrderCode.value || createdOrder.value?.maHoaDon

  if (currentClientUser.value?.id) {

    router.push(code ? `/don-hang?code=${code}` : '/don-hang')

  } else {

    router.push(code ? `/tra-cuu?code=${code}` : '/tra-cuu')

  }

}

const dismissVietQrModal = () => {
  stopPaymentPolling()
  stopVietQrCountdown()
  showVietQrModal.value = false
  resetCheckoutStateAfterModalDismiss()
}



const copyOrderCode = (code) => {

  if (!code) return

  navigator.clipboard.writeText(code)

  copySuccess.value = true

  setTimeout(() => {

    copySuccess.value = false

  }, 2500)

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



  const name = (customerName.value || '').trim()

  if (!name) {

    errors.value.customerName = 'Vui lòng nhập họ và tên của bạn'

    isValid = false

  } else if (name.length < 2) {

    errors.value.customerName = 'Họ và tên người nhận phải có ít nhất 2 ký tự'

    isValid = false

  }



  const phone = (customerPhone.value || '').trim()

  const phoneRegex = /^(0[3|5|7|8|9])+([0-9]{8})$/

  if (!phone) {

    errors.value.customerPhone = 'Vui lòng nhập số điện thoại'

    isValid = false

  } else if (!phoneRegex.test(phone)) {

    errors.value.customerPhone = 'Số điện thoại không hợp lệ (gồm 10 chữ số)'

    isValid = false

  }



  const email = (customerEmail.value || '').trim()

  const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

  if (!email) {

    errors.value.customerEmail = 'Vui lòng nhập email nhận hóa đơn'

    isValid = false

  } else if (!emailRegex.test(email)) {

    errors.value.customerEmail = 'Email không hợp lệ (ví dụ: contact@gmail.com)'

    isValid = false

  }



  if (!selectedProvince.value || !selectedProvince.value.trim()) {

    errors.value.selectedProvince = 'Vui lòng chọn Tỉnh/Thành phố'

    isValid = false

  }



  if (!selectedWard.value || !selectedWard.value.trim()) {

    errors.value.selectedWard = 'Vui lòng chọn Phường/Xã'

    isValid = false

  }



  if (!streetAddress.value || !streetAddress.value.trim()) {

    errors.value.streetAddress = 'Vui lòng nhập địa chỉ cụ thể (số nhà, ngõ, tên đường)'

    isValid = false

  }



  return isValid

}



const verifyLiveCartBeforeOrder = async () => {
  const items = activeCheckoutItems.value
  if (!items || items.length === 0) return false

  try {
    const results = await Promise.all(
      items.map(async (item) => {
        try {
          const res = await api.get(`/api/chi-tiet-san-pham/${item.variantId}`, { params: { _ts: Date.now() } })
          return { item, fresh: res.data || null, notFound: false }
        } catch (err) {
          return { item, fresh: null, notFound: err?.response?.status === 404 }
        }
      })
    )

    const changedPrices = []
    const oldSubtotalSnapshot = Number(selectedSubtotal.value || 0)

    for (const { item, fresh, notFound } of results) {
      if (notFound) {
        item.isDiscontinued = true
        selectedItemIds.value = selectedItemIds.value.filter(id => id !== item.variantId)
        saveCart()
        showConfirmOrderModal.value = false
        await showAppAlert(`Sản phẩm "${item.productName}" không còn tồn tại trên hệ thống và đã được bỏ chọn.`, 'Sản phẩm không khả dụng', 'warning')
        return false
      }
      if (!fresh) continue

      const varStatus = fresh.trangThai != null ? Number(fresh.trangThai) : 1
      const prodStatus = fresh.trangThaiSanPham != null
        ? Number(fresh.trangThaiSanPham)
        : (fresh.idSanPham?.trangThai != null ? Number(fresh.idSanPham.trangThai) : 1)

      if (varStatus === 0 || prodStatus === 0) {
        item.isDiscontinued = true
        selectedItemIds.value = selectedItemIds.value.filter(id => id !== item.variantId)
        saveCart()
        showConfirmOrderModal.value = false
        await showAppAlert(`Sản phẩm "${item.productName}" hiện đã ngừng kinh doanh. Vui lòng kiểm tra lại giỏ hàng!`, 'Sản phẩm ngừng kinh doanh', 'warning')
        return false
      }

      const freshStock = Number(fresh.soLuong != null ? fresh.soLuong : (fresh.soLuongTon != null ? fresh.soLuongTon : 0))
      item.maxStock = freshStock
      if (freshStock <= 0) {
        item.maxStock = 0
        selectedItemIds.value = selectedItemIds.value.filter(id => id !== item.variantId)
        saveCart()
        showConfirmOrderModal.value = false
        await showAppAlert(`Sản phẩm "${item.productName}" vừa hết hàng trong kho. Vui lòng kiểm tra lại giỏ hàng!`, 'Sản phẩm hết hàng', 'warning')
        return false
      }

      if (item.quantity > freshStock) {
        item.quantity = freshStock
        saveCart()
        showConfirmOrderModal.value = false
        await showAppAlert(`Số lượng tồn kho của "${item.productName}" vừa thay đổi, chỉ còn ${freshStock} sản phẩm. Số lượng đặt đã được cập nhật, vui lòng kiểm tra lại!`, 'Cập nhật tồn kho', 'warning')
        return false
      }

      const oldEffective = Number(item.discountPrice > 0 ? item.discountPrice : item.price)
      const freshBasePrice = Number(fresh.giaBan != null ? fresh.giaBan : item.price)
      const hasDiscount = Boolean(fresh.coGiamGia && fresh.giaSauGiam != null && Number(fresh.giaSauGiam) > 0 && Number(fresh.giaSauGiam) < freshBasePrice)
      const freshEffective = hasDiscount ? Number(fresh.giaSauGiam) : freshBasePrice

      if (Math.round(oldEffective) !== Math.round(freshEffective) || Math.round(Number(item.price || 0)) !== Math.round(freshBasePrice)) {
        if (Math.round(oldEffective) !== Math.round(freshEffective)) {
          changedPrices.push({
            variantId: item.variantId,
            productName: item.productName,
            color: item.color,
            size: item.size,
            quantity: item.quantity,
            oldPrice: oldEffective,
            newPrice: freshEffective
          })
        }
        item.price = freshBasePrice
        item.discountPrice = freshEffective
        item.coGiamGia = hasDiscount
        item.phanTramGiam = fresh.phanTramGiam != null ? Number(fresh.phanTramGiam) : 0
        item.tenDotGiamGia = hasDiscount ? (fresh.tenDotGiamGia || '') : ''
      }
    }

    if (changedPrices.length > 0) {
      saveCart()
      autoApplyBestVoucher({ forceBest: false })
      await updateGhnShipping()
      priceChangeItems.value = changedPrices
      priceChangeOldSubtotal.value = oldSubtotalSnapshot
      priceChangeNewSubtotal.value = Number(selectedSubtotal.value || 0)
      showConfirmOrderModal.value = false
      showPriceChangeModal.value = true
      return false
    }

    return true
  } catch (err) {
    console.warn('Lỗi kiểm tra dữ liệu sản phẩm trực tiếp trước khi đặt:', err)
    return true
  }
}

const cancelPriceChangeModal = () => {
  showPriceChangeModal.value = false
}

const confirmPriceChangeAndContinue = async () => {
  showPriceChangeModal.value = false
  if (!await verifyFrozenVoucherBeforeOrder()) return
  showConfirmOrderModal.value = true
}

const handlePlaceOrder = async () => {

  if (activeCheckoutItems.value.length === 0) {

    await showAppAlert('Vui lòng tích chọn ít nhất 1 sản phẩm để tiến hành đặt hàng!', 'Chưa chọn sản phẩm', 'warning')

    return

  }



  if (!validateForm()) {

    setTimeout(() => {

      const firstErr = document.querySelector('.input-field-error')

      if (firstErr) {

        firstErr.scrollIntoView({ behavior: 'smooth', block: 'center' })

        firstErr.focus()

      }

    }, 100)

    return

  }



  const discontinuedItems = activeCheckoutItems.value.filter(i => i.isDiscontinued)

  if (discontinuedItems.length > 0) {

    await showAppAlert(`Sản phẩm "${discontinuedItems[0].productName}" hiện đã ngừng kinh doanh. Vui lòng bỏ chọn sản phẩm này khỏi giỏ hàng!`, 'Sản phẩm ngừng kinh doanh', 'warning')

    return

  }



  const outOfStockItems = activeCheckoutItems.value.filter(i => (i.maxStock != null ? i.maxStock : 99) <= 0)

  if (outOfStockItems.length > 0) {

    await showAppAlert(`Sản phẩm "${outOfStockItems[0].productName}" hiện đã hết hàng trong kho. Vui lòng bỏ chọn sản phẩm này!`, 'Sản phẩm hết hàng', 'warning')

    return

  }



  if (!await verifyLiveCartBeforeOrder()) return

  if (!await verifyFrozenVoucherBeforeOrder()) return
  showConfirmOrderModal.value = true

}



const executePlaceOrder = async () => {

  if (submitting.value) return
  submitting.value = true
  createdOrder.value = null

  try {

    if (!await verifyLiveCartBeforeOrder()) {
      submitting.value = false
      return
    }

    const subtotal = selectedSubtotal.value

    const ship = shippingFee.value ?? Number(storeShippingConfig.value?.phiNgoaiThanhHaNoi ?? 30000)

    const disc = voucherDiscount.value

    const payTotal = Math.max(1, Math.round(Number(finalTotal.value)))

    const purchasedIds = activeCheckoutItems.value.map(i => i.variantId)



    // Họ tên & SĐT người nhận (hỗ trợ danh xưng Anh/Chị & người nhận thay thế nếu có)

    const salutationPrefix = customerSalutation.value ? `${customerSalutation.value} ` : ''

    const baseCustomerName = customerName.value.trim()

    const fullMainCustomerName = (baseCustomerName.startsWith('Anh ') || baseCustomerName.startsWith('Chị '))

        ? baseCustomerName

        : salutationPrefix + baseCustomerName



    const finalReceiverName = customerName.value.trim()

    const finalReceiverPhone = customerPhone.value.trim()

    let noteContent = ''



    const payload = {

      idKhachHang: currentClientUser.value?.id || null,

      idPhieuGiamGia: appliedVoucher.value?.id || null,

      tenKhachHang: finalReceiverName,

      soDienThoai: finalReceiverPhone,

      email: customerEmail.value.trim(),

      diaChiNhanHang: fullDeliveryAddress.value,

      ghiChu: noteContent.trim(),

      phuongThucThanhToan: paymentMethod.value,

      donViVanChuyen: 'Giao Hàng Nhanh (GHN)',

      tongTien: subtotal,

      phiVanChuyen: ship,

      giamGia: disc,
      giuVoucherCu: keepPreviousVoucherValue.value,

      chiTiet: activeCheckoutItems.value.map(i => ({
        idChiTietSanPham: i.variantId,
        soLuong: i.quantity,
        donGia: i.discountPrice > 0 ? i.discountPrice : i.price,
        tenDotGiamGia: i.tenDotGiamGia || ''
      }))

    }



    const res = await api.post('/api/hoa-don/dat-hang-online', payload, { timeout: 20000 })

    const savedOrder = res.data

    createdOrder.value = savedOrder
    clearSalesMapCache()

    // Backend đã ghi nhận đơn nên phải loại đúng các biến thể vừa mua khỏi
    // giỏ ngay tại đây, không phụ thuộc bước tạo QR có thành công hay không.
    justPlacedOrder.value = true
    removeMultipleFromCart(purchasedIds)

    // Đơn đã được tạo thành công: đóng popup xác nhận ngay. Các bước dựng QR
    // thuộc giai đoạn thanh toán, không được giữ khách ở trạng thái "đang đặt hàng".
    showConfirmOrderModal.value = false
    submitting.value = false

    // MoMo mock: backend phát hành link có chữ ký và tự lấy số tiền từ hóa đơn.
    if (paymentMethod.value === 'MOMO') {
      const momoRes = await api.post('/api/momo/create-payment', {
        orderId: savedOrder.maHoaDon
      }, { timeout: 10000 })
      if (!momoRes.data?.paymentUrl) {
        throw new Error('Không tạo được liên kết MoMo thử nghiệm!')
      }
      const clientOrigin = await getClientLanOrigin()
      const sourceUrl = new URL(momoRes.data.paymentUrl, window.location.origin)
      const phoneUrl = `${clientOrigin}${sourceUrl.pathname}${sourceUrl.search}`
      momoOrderCode.value = savedOrder.maHoaDon
      momoAmount.value = Number(savedOrder?.tienSauGiamGia || savedOrder?.tongTien || payTotal)
      momoPaymentUrl.value = phoneUrl
      momoQrImage.value = await createBrandedQrDataUrl(phoneUrl, 'momo')
      startMomoCountdown(momoRes.data.expiresAt)
      showMomoQrModal.value = true
      startMomoPolling(savedOrder.maHoaDon)
      return
    }



    // Nếu chọn VietQR (Napas 247)

    if (paymentMethod.value === 'VIETQR') {

      const orderCode = savedOrder.maHoaDon

      const orderTotal = Math.max(0, Math.round(Number(savedOrder?.tienSauGiamGia || savedOrder?.tongTien || payTotal)))

      qrOrderCode.value = orderCode

      qrAmount.value = orderTotal



      try {

        const tfRes = await api.get('/api/payment/transfer-info', {

          params: { maHoaDon: orderCode, soTien: orderTotal }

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

          vietQrUrl: `https://img.vietqr.io/image/MB-0988888888-compact2.png?amount=${orderTotal}&addInfo=${encodeURIComponent('FFTSHIRT ' + orderCode)}&accountName=FF%20TSHIRT%20VIETNAM`

        }

      }

      const vietQrSession = await buildVietQrDemoImage(orderCode, orderTotal)
      vietQrData.value.vietQrUrl = vietQrSession.qrImage
      startVietQrCountdown(vietQrSession.expiresAt)



      showVietQrModal.value = true

      startPaymentPolling(orderCode)

      return

    }



    // Nếu chọn VNPAY

    if (paymentMethod.value === 'VNPAY') {

      const vnpAmount = Math.max(10000, Math.round(Number(savedOrder?.tienSauGiamGia || payTotal)))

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

        return /* VNPAY_WAITING_REPLACE */

        if (currentClientUser.value?.id) {

          router.push(`/don-hang?code=${savedOrder.maHoaDon}`)

        } else {

          router.push(`/tra-cuu?code=${savedOrder.maHoaDon}`)

        }

        return

      }

    }



    // Gửi email xác nhận đặt hàng kèm link theo dõi đơn hàng

    try {

      if (customerEmail.value && customerEmail.value.trim().includes('@')) {

        api.post(`/api/hoa-don/code/${savedOrder.maHoaDon}/send-email`, {

          email: customerEmail.value.trim()

        }).catch(e => console.warn('Gửi email theo dõi đơn hàng:', e))

      }

    } catch (e) {}



    // Kích hoạt thông báo đặt hàng thành công riêng cho tài khoản

    try {

      notifyOrderSuccess(savedOrder)

      fetchNotifications()

    } catch (e) {}



    // Nếu là COD

    showConfirmOrderModal.value = false

    showAppToast(`Đặt hàng thành công! Mã đơn hàng #${savedOrder.maHoaDon}`, 'success')



    // Nhảy sang luôn phần chi tiết đơn hàng đó

    if (currentClientUser.value?.id) {

      router.push(`/don-hang?code=${savedOrder.maHoaDon}`)

    } else {

      router.push(`/tra-cuu?code=${savedOrder.maHoaDon}`)

    }

    return

    window.scrollTo({ top: 0, behavior: 'smooth' })

  } catch (err) {

    console.error('Lỗi đặt hàng:', err)
    // Đóng lớp xác nhận trước khi mở dialog lỗi để dialog không bị che phía sau.
    showConfirmOrderModal.value = false
    if (createdOrder.value?.maHoaDon) {
      const code = createdOrder.value.maHoaDon
      showConfirmOrderModal.value = false
      await showAppAlert(
        `Đơn hàng #${code} đã được tạo nhưng chưa mở được màn thanh toán. Bạn có thể tiếp tục thanh toán trong trang đơn hàng.`,
        'Đơn hàng đã được ghi nhận',
        'warning'
      )
      router.push(currentClientUser.value?.id ? `/don-hang?code=${code}` : `/tra-cuu?code=${code}`)
    } else {
      const timeoutMessage = err?.code === 'ECONNABORTED'
        ? 'Hệ thống phản hồi quá lâu. Vui lòng kiểm tra danh sách đơn hàng trước khi thử lại.'
        : (err.response?.data?.message || 'Không thể hoàn tất đơn hàng. Vui lòng thử lại sau!')
      await showAppAlert(timeoutMessage, 'Lỗi đặt hàng', 'error')
    }

  } finally {

    submitting.value = false

  }

}



// ==========================================

// 9. ĐỒNG BỘ TỒN KHO & GỢI Ý KHI RỖNG

// ==========================================

const recommendedProducts = ref([])



const loadRecommendedProducts = async () => {

  try {

    const res = await api.get('/api/san-pham', {

      params: { page: 0, size: 8, trangThai: 1, conHang: true, _ts: Date.now() }

    })

    const list = res.data?.content || (Array.isArray(res.data) ? res.data : [])

    recommendedProducts.value = getMergedProducts(list).slice(0, 4)

  } catch (e) {

    console.warn('Lỗi tải gợi ý sản phẩm:', e)

  }

}





const loadSampleProductToCart = async () => {

  try {

    const res = await api.get('/api/san-pham', { params: { page: 0, size: 5, trangThai: 1, conHang: true, _ts: Date.now() } })

    const list = res.data?.content || (Array.isArray(res.data) ? res.data : [])

    if (list.length > 0) {

      const prod = list[0]

      const resVar = await api.get(`/api/chi-tiet-san-pham/by-san-pham/${prod.id}`)

      const vars = Array.isArray(resVar.data) ? resVar.data : []

      if (vars.length > 0) {

        const v = vars.find(i => (i.soLuong || 0) > 0) || vars[0]

        addToCart(prod, v, 1)

        selectedItemIds.value = [v.id]

        updateGhnShipping()

      }

    }

  } catch (e) {

    console.warn('Lỗi nạp sản phẩm mẫu vào giỏ:', e)

  }

}



let cartStockSyncPromise = null
const syncCartStock = async () => {
  if (cartStockSyncPromise) return cartStockSyncPromise
  if (!cartItems.value || cartItems.value.length === 0) {
    return
  }

  cartStockSyncPromise = (async () => {
    let updated = false
    const validItems = []

    for (const item of cartItems.value) {
      if (!item.variantId) continue
      try {
        const res = await api.get(`/api/chi-tiet-san-pham/${item.variantId}`, { params: { _ts: Date.now() } })
        if (res.data) {
          const freshStock = Math.max(0, Number(
            res.data.soLuong != null
              ? res.data.soLuong
              : (res.data.soLuongTon != null ? res.data.soLuongTon : 0)
          ))
          if (Number(item.maxStock) !== freshStock) {
            item.maxStock = freshStock
            updated = true
          }

          const varStatus = res.data.trangThai != null ? Number(res.data.trangThai) : 1
          const prodStatus = res.data.trangThaiSanPham != null
            ? Number(res.data.trangThaiSanPham)
            : (res.data.idSanPham?.trangThai != null
                ? Number(res.data.idSanPham.trangThai)
                : (res.data.sanPham?.trangThai != null ? Number(res.data.sanPham.trangThai) : 1))

          const nextDiscontinued = (varStatus === 0 || prodStatus === 0)
          if (Boolean(item.isDiscontinued) !== nextDiscontinued) {
            item.isDiscontinued = nextDiscontinued
            updated = true
          }

          if (nextDiscontinued || freshStock <= 0) {
            selectedItemIds.value = selectedItemIds.value.filter(id => id !== item.variantId)
          } else if (item.quantity > freshStock) {
            item.quantity = freshStock
            updated = true
          }

          // Tự động đồng bộ đúng ảnh thật của biến thể từ CSDL
          const realVariantImg = res.data.anhDaiDien || res.data.hinhAnh || ''
          if (realVariantImg) {
            if (item.image !== realVariantImg) {
              item.image = realVariantImg
              updated = true
            }
          } else if (item.image && (item.image.includes('unsplash') || item.image.includes('default_tshirt'))) {
            item.image = ''
            updated = true
          }

          const freshPrice = Number(res.data.giaBan != null ? res.data.giaBan : item.price)
          const hasDiscount = Boolean(res.data.coGiamGia && res.data.giaSauGiam && Number(res.data.giaSauGiam) < freshPrice)
          const freshDiscountPrice = hasDiscount ? Number(res.data.giaSauGiam) : freshPrice

          if (item.price !== freshPrice || item.discountPrice !== freshDiscountPrice || Boolean(item.coGiamGia) !== hasDiscount) {
            item.price = freshPrice
            item.discountPrice = freshDiscountPrice
            item.coGiamGia = hasDiscount
            item.phanTramGiam = res.data.phanTramGiam != null ? Number(res.data.phanTramGiam) : 0
            item.tenDotGiamGia = res.data.tenDotGiamGia || ''
            updated = true
          }

          validItems.push(item)
        }
      } catch (err) {
        if (err.response && err.response.status === 404) {
          updated = true // Purge old DB invalid variant
        } else {
          validItems.push(item)
        }
      }
    }

    if (updated || validItems.length !== cartItems.value.length) {
      cartItems.value = validItems
      saveCart()
    }
  })().finally(() => {
    cartStockSyncPromise = null
  })

  return cartStockSyncPromise
}

let voucherPollTimer = null
let cartStockPollTimer = null

const syncOnlineShipping = async () => {
  invalidateShippingConfigCache()
  await refreshOnlineShippingConfig({ forceRefresh: true })
  await updateGhnShipping()
}

const onWindowFocusVouchers = () => {
  syncOnlineShipping()
  if (currentStep.value === 'cart') {
    syncCartStock()
  }
}

const onVisibilityChangeCart = () => {
  if (document.visibilityState === 'visible' && currentStep.value === 'cart') {
    syncCartStock()
  }
}



onMounted(async () => {

  if (route.query.step === 'checkout') {

    currentStep.value = 'checkout'

  }

  await syncCartStock()

  if (typeof window !== 'undefined') {

    window.addEventListener('client-auth-change', () => {

      if (currentClientUser.value) {

        syncCustomerProfileAndAddresses()

      } else {

        resetCustomerFormToDefault()

      }

    })

  }

  await syncCustomerProfileAndAddresses()

  loadRecommendedProducts()

  await Promise.all([
    fetchPublicVouchers({ allowAutoApply: true }),
    refreshOnlineShippingConfig({ forceRefresh: true })
  ])

  window.addEventListener('focus', onWindowFocusVouchers)
  document.addEventListener('visibilitychange', onVisibilityChangeCart)
  window.addEventListener('shipping-config-updated', syncOnlineShipping)
  voucherPollTimer = setInterval(() => {
    syncOnlineShipping()
  }, 15000)
  cartStockPollTimer = setInterval(() => {
    if (document.visibilityState === 'visible' && currentStep.value === 'cart') {
      syncCartStock()
    }
  }, 5000)

  const allData = await loadAdministrativeData()

  if (allData && allData.length > 0) {

    provincesList.value = allData

  }

  await reloadWards(selectedProvince.value)

  await updateGhnShipping()

})



onUnmounted(() => {

  if (voucherPollTimer) {
    clearInterval(voucherPollTimer)
    voucherPollTimer = null
  }
  if (cartStockPollTimer) {
    clearInterval(cartStockPollTimer)
    cartStockPollTimer = null
  }
  window.removeEventListener('focus', onWindowFocusVouchers)
  document.removeEventListener('visibilitychange', onVisibilityChangeCart)
  window.removeEventListener('shipping-config-updated', syncOnlineShipping)
  stopVnpayTracking()
  stopPaymentPolling()
  stopMomoCountdown()
  stopVietQrCountdown()

})



const formatDate = (dateStr) => {

  if (!dateStr) return ''

  try {

    const d = new Date(dateStr)

    return d.toLocaleDateString('vi-VN')

  } catch (e) {

    return dateStr

  }

}

</script>



<template>

  <div class="cart-checkout-page">

    <!-- MODAL ĐẶT HÀNG THÀNH CÔNG (CHO COD) -->

    <div v-if="orderSuccess" class="order-success-modal-backdrop">

      <div class="order-success-card">

        <div class="success-icon-badge">✓</div>

        <h2 class="success-title">🎉 Đặt Hàng Thành Công!</h2>

        <p class="success-sub">

          Cảm ơn bạn <strong>{{ customerName }}</strong> đã mua sắm tại <strong>FF T-Shirt</strong>.<br />

          Đơn hàng của bạn đã được ghi nhận trên hệ thống và nhân viên sẽ liên hệ xác nhận sớm nhất.

        </p>



        <div class="success-summary-box">

          <div class="code-copy-row">

            <div>

              <span class="label">Mã đơn hàng:</span>

              <strong class="code-val">#{{ createdOrder?.maHoaDon }}</strong>

            </div>

            <button class="btn-copy-mini" @click="copyOrderCode(createdOrder?.maHoaDon)">

              {{ copySuccess ? '✓ Đã chép' : '📋 Sao chép' }}

            </button>

          </div>



          <div class="summary-meta-grid">

            <div class="meta-row">

              <span class="m-label">👤 Người nhận:</span>

              <strong class="m-val">{{ customerName }} • {{ customerPhone }}</strong>

            </div>

            <div class="meta-row">

              <span class="m-label">📍 Địa chỉ nhận hàng:</span>

              <span class="m-val">{{ fullDeliveryAddress }}</span>

            </div>

            <div class="meta-row">

              <span class="m-label">💳 Phương thức:</span>

              <span class="m-val font-semibold">{{ paymentMethod === 'MOMO' ? 'Ví MoMo - Chế độ thử nghiệm' : (paymentMethod === 'VNPAY' ? 'Cổng thanh toán VNPAY' : (paymentMethod === 'VIETQR' ? 'Chuyển khoản VietQR (Napas 247)' : 'Thanh toán khi nhận hàng (COD)')) }}</span>

            </div>

            <div class="meta-row">

              <span class="m-label">🚚 Vận chuyển:</span>

              <span class="m-val font-semibold">Giao Hàng Nhanh (GHN Express)</span>

            </div>

            <div class="meta-row meta-total-row">

              <span class="m-label">Tổng thanh toán:</span>

              <strong class="m-val text-gold">{{ formatCurrency(finalTotal) }}</strong>

            </div>

          </div>



          <div class="email-sent-success-box" v-if="customerEmail">

            <span class="ess-icon">✉️</span>

            <div class="ess-text">

              Hệ thống đã gửi email xác nhận đặt hàng thành công kèm đường link theo dõi đơn hàng đến:

              <strong>{{ customerEmail }}</strong>. Bạn có thể kiểm tra hòm thư bất kỳ lúc nào!

            </div>

          </div>

        </div>



        <div class="success-actions-row">

          <button class="btn-primary-action" @click="currentClientUser?.id ? router.push(`/don-hang?code=${createdOrder?.maHoaDon}`) : router.push(`/tra-cuu?code=${createdOrder?.maHoaDon}`)">

            📦 Theo dõi đơn hàng

          </button>

          <router-link to="/cua-hang" class="btn-secondary-action">

            🛍️ Tiếp tục mua sắm

          </router-link>

        </div>

      </div>

    </div>



    <div class="container-client page-body-container">

      <!-- BỐ CỤC 2 CỘT CHUẨN COOLMATE (LUÔN HIỂN THỊ ĐẦY ĐỦ FORM & GIỎ HÀNG) -->

      <!-- TRƯỜNG HỢP 1: GIỎ HÀNG TRỐNG -->

      <div v-if="cartItems.length === 0" class="empty-cart-card">

        <div class="empty-icon">🛒</div>

        <h3 class="empty-title">Giỏ hàng của bạn đang trống</h3>

        <p class="empty-sub">Hãy khám phá các mẫu áo phông phong cách mới nhất để bổ sung vào giỏ hàng nhé!</p>

        <router-link to="/cua-hang" class="btn-goto-shop">Khám phá cửa hàng ngay</router-link>

      </div>



      <!-- TRƯỜNG HỢP 2: BƯỚC 1 - GIAO DIỆN GIỎ HÀNG (MATCH ẢNH MẪU) -->

      <div v-else-if="currentStep === 'cart'" class="cart-step-wrapper">

        <!-- Tiêu đề lãng mạn Giỏ Hàng -->

        <div class="cart-step-hero">

          <h1 class="cart-fancy-title">Giỏ Hàng</h1>

          <p class="cart-fancy-sub">Kiểm tra sản phẩm, số lượng trước khi tiến hành đặt hàng</p>

        </div>



        <!-- Bố cục 2 cột: Bảng sản phẩm & Tóm tắt -->

        <div class="cart-step-layout">

          <!-- BẢNG SẢN PHẨM BÊN TRÁI -->

          <div class="cart-step-table-card">

            <!-- Header bảng -->

            <div class="table-header-row">

              <div class="col-head col-prod">

                <label class="custom-checkbox-label" :class="{ 'is-disabled': selectableCartItems.length === 0 }">

                  <input

                      type="checkbox"

                      :checked="isAllSelected"

                      :disabled="selectableCartItems.length === 0"

                      @change="toggleSelectAll"

                  />

                  <span class="custom-check-box"></span>

                </label>

                <span class="head-text">SẢN PHẨM</span>

              </div>

              <div class="col-head col-price">ĐƠN GIÁ</div>

              <div class="col-head col-discount">GIẢM GIÁ</div>

              <div class="col-head col-qty">SỐ LƯỢNG</div>

              <div class="col-head col-total">TỔNG TIỀN</div>

            </div>



            <!-- Danh sách từng sản phẩm -->

            <div class="table-items-body">

              <div

                  v-for="item in cartItems"

                  :key="item.variantId"

                  class="cart-item-table-row"

                  :class="{ 'row-discontinued': isItemUnavailable(item) }"

              >

                <!-- Checkbox + Ảnh + Tên + Size + Tồn kho -->

                <div class="col-cell col-prod">

                  <label
                      class="custom-checkbox-label"
                      :class="{ 'is-disabled': isItemUnavailable(item) }"
                      :title="item.isDiscontinued ? 'Sản phẩm đã ngừng kinh doanh' : (isItemUnavailable(item) ? 'Sản phẩm đã hết hàng' : '')"
                  >

                    <input

                        type="checkbox"

                        :value="item.variantId"

                        v-model="selectedItemIds"

                        :disabled="isItemUnavailable(item)"

                    />

                    <span class="custom-check-box"></span>

                  </label>



                  <div class="prod-thumb-container">

                    <img

                        :src="resolveProductImg(item)"

                        :alt="item.productName"

                        class="prod-table-pic"

                        @error="onImgError"

                    />

                  </div>



                  <div class="prod-table-details">

                    <h4 class="prod-table-name">

                      {{ item.productName }} <span v-if="item.color">({{ item.color }})</span>

                    </h4>

                    <div class="prod-table-badges" v-if="item.size || item.tenDotGiamGia">

                      <span class="badge-size-tag" v-if="item.size">Size: {{ item.size }}</span>

                      <span class="badge-campaign-chip" v-if="item.tenDotGiamGia">
                      <svg class="campaign-tag-svg" viewBox="0 0 24 24" width="12" height="12" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
                        <path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z"></path>
                        <line x1="7" y1="7" x2="7.01" y2="7"></line>
                      </svg>
                      {{ item.tenDotGiamGia }}
                    </span>

                    </div>

                    <span v-if="item.isDiscontinued" class="badge-discontinued-tag">Ngừng kinh doanh</span>

                    <span v-else-if="item.maxStock != null && Number(item.maxStock) <= 0" class="badge-discontinued-tag">Hết hàng</span>

                    <span v-else class="prod-table-stock">Còn lại: {{ item.maxStock || 0 }}</span>

                  </div>

                </div>



                <!-- Đơn giá: Giá hiện tại + Giá gốc gạch ngang -->

                <div class="col-cell col-price">

                  <div class="price-stack">

                    <span class="price-sale">{{ formatCurrency(item.discountPrice > 0 ? item.discountPrice : item.price) }}</span>

                    <span v-if="item.price > item.discountPrice && item.discountPrice > 0" class="price-origin">

                      {{ formatCurrency(item.price) }}

                    </span>

                  </div>

                </div>



                <!-- Giảm giá: Badge xanh % -->

                <div class="col-cell col-discount">

                  <span

                      v-if="item.price > item.discountPrice && item.discountPrice > 0"

                      class="discount-percent-badge"

                  >

                    <svg class="discount-badge-svg" viewBox="0 0 24 24" width="12" height="12" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
                      <path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z"></path>
                      <line x1="7" y1="7" x2="7.01" y2="7"></line>
                    </svg>
                    {{ Math.round((item.price - item.discountPrice) / item.price * 100) }}%

                  </span>

                  <span v-else class="text-dash">—</span>

                </div>



                <!-- Số lượng: Nút - và + -->

                <div class="col-cell col-qty">

                  <div class="qty-pill-box">

                    <button

                        type="button"

                        class="qty-pill-btn"

                        :disabled="isItemUnavailable(item) || item.quantity <= 1"

                        @click="handleQtyChange(item.variantId, -1, item.quantity, item.maxStock)"

                    >−</button>

                    <input
                        type="number"
                        class="qty-pill-input"
                        :value="item.quantity"
                        min="1"
                        :max="item.maxStock != null ? item.maxStock : 99"
                        :disabled="isItemUnavailable(item)"
                        @input="handleQtyInput(item.variantId, $event, item.maxStock)"
                        @change="handleQtyBlur(item.variantId, $event, item.maxStock)"
                        @blur="handleQtyBlur(item.variantId, $event, item.maxStock)"
                        @keydown.enter="$event.target.blur()"
                    />

                    <button

                        type="button"

                        class="qty-pill-btn"

                        :disabled="isItemUnavailable(item) || (item.maxStock != null && item.quantity >= item.maxStock)"

                        @click="handleQtyChange(item.variantId, 1, item.quantity, item.maxStock)"

                    >+</button>

                  </div>

                </div>



                <!-- Tổng tiền + Nút xóa thùng rác -->

                <div class="col-cell col-total">

                  <span class="item-line-total">

                    {{ formatCurrency((item.discountPrice > 0 ? item.discountPrice : item.price) * item.quantity) }}

                  </span>

                  <button

                      type="button"

                      class="btn-trash-row"

                      title="Xóa sản phẩm khỏi giỏ hàng"

                      aria-label="Xóa sản phẩm khỏi giỏ hàng"

                      @click="handleRemove(item.variantId, item.productName)"

                  >

                    <svg class="trash-icon-svg" viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">

                      <path d="M3 6h18"></path>

                      <path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6"></path>

                      <path d="M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"></path>

                      <line x1="10" y1="11" x2="10" y2="17"></line>

                      <line x1="14" y1="11" x2="14" y2="17"></line>

                    </svg>

                  </button>

                </div>

              </div>

            </div>



            <!-- Footer: Link chọn thêm sản phẩm khác -->

            <div class="table-footer-row">

              <router-link to="/cua-hang" class="link-add-more">

                ← Chọn thêm sản phẩm khác

              </router-link>

            </div>

          </div>



          <!-- CARD TÓM TẮT ĐƠN HÀNG BÊN PHẢI -->

          <div class="cart-step-summary-card">

            <h3 class="summary-card-title">TÓM TẮT ĐƠN HÀNG</h3>

            <div class="summary-card-body">

              <div class="sum-row-item">

                <span class="sum-label">Tổng sản phẩm chọn:</span>

                <strong class="sum-val">{{ activeCheckoutItems.reduce((acc, it) => acc + it.quantity, 0) }}</strong>

              </div>

              <div class="sum-row-item">

                <span class="sum-label">Tổng tiền hàng:</span>

                <span class="sum-val font-semibold">{{ formatCurrency(selectedSubtotal) }}</span>

              </div>

              <div class="sum-card-sep"></div>

              <div class="sum-row-item sum-row-total">

                <span class="sum-total-label">Thành tiền</span>

                <strong class="sum-total-value">{{ formatCurrency(selectedSubtotal) }}</strong>

              </div>

              <button

                  type="button"

                  class="btn-action-proceed"

                  :disabled="activeCheckoutItems.length === 0"

                  @click="goToCheckoutStep"

              >

                TIẾN HÀNH THANH TOÁN

              </button>

            </div>

          </div>

        </div>

      </div>



      <!-- TRƯỜNG HỢP 3: BƯỚC 2 - TIẾN HÀNH THANH TOÁN (GIAO DIỆN HIỆN TẠI) -->

      <div v-else class="checkout-step-container">

        <!-- Thanh điều hướng quay lại Giỏ hàng -->

        <div class="checkout-back-bar" v-if="false">

          <button type="button" class="btn-step-back-cart" @click="backToCartStep">

            ← Quay lại giỏ hàng (Chỉnh sửa số lượng &amp; sản phẩm)

          </button>

          <div class="checkout-flow-breadcrumbs">

            <span class="flow-step clickable" @click="backToCartStep">1. Giỏ hàng</span>

            <span class="flow-sep">›</span>

            <span class="flow-step current">2. Tiến hành thanh toán</span>

          </div>

        </div>



        <div class="checkout-split-grid">

          <!-- ============================================== -->

          <!-- CỘT TRÁI: THÔNG TIN KHÁCH HÀNG & GIAO HÀNG & PHƯƠNG THỨC -->

          <!-- ============================================== -->

          <div class="left-delivery-column">

            <!-- 1. Banner tài khoản đăng nhập -->

            <div class="auth-helper-banner">

              <div v-if="isClientLoggedIn" class="logged-in-user-tag">

                <span class="user-icon">👤</span>

                <span>Đang đặt hàng với tài khoản: <strong>{{ currentClientUser?.name }}</strong> ({{ currentClientUser?.email || currentClientUser?.phone }})</span>

              </div>

              <div v-else class="guest-auth-actions">

                <span class="auth-ask">Đã có tài khoản?</span>

                <button type="button" class="btn-auth-link" @click="openLogin">Đăng nhập</button>

                <!-- hidden google button -->

                <button v-if="false" type="button" class="btn-google-cart-quick" @click="openGoogleLogin">

                  <svg viewBox="0 0 24 24" width="18" height="18">

                    <path fill="#4285F4" d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z"/>

                    <path fill="#34A853" d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z"/>

                    <path fill="#FBBC05" d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.06H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.94l2.85-2.22.81-.63z"/>

                    <path fill="#EA4335" d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.06l3.66 2.84c.87-2.6 3.3-4.52 6.16-4.52z"/>

                  </svg>

                  <span>Tiếp tục với Google</span>

                </button>

              </div>

            </div>



            <!-- 2. Form Thông tin người nhận hàng (Đầy đủ tiêu đề rõ ràng từng trường) -->

            <div class="section-card-panel">

              <div class="panel-header-with-action">

                <h3 class="panel-section-title">Thông tin giao hàng</h3>

                <button



                    type="button"

                    v-if="false"

                    class="btn-manage-addr-trigger"

                    @click="openAddressModal"

                    title="Xem và quản lý tất cả các địa chỉ đã lưu"

                >

                  📍 Sổ địa chỉ ({{ savedAddresses.length }})

                </button>

              </div>



              <div class="form-salutation-name-phone-row">

                <div class="form-group-field field-fullname">

                  <label class="checkout-field-label">Họ và tên <span class="req-star">*</span></label>

                  <input

                      type="text"

                      v-model="customerName"

                      placeholder="Nhập họ tên của bạn"

                      class="form-input-text"

                      :class="{ 'input-field-error': errors.customerName }"

                      @input="clearError('customerName')"

                  />

                  <span v-if="errors.customerName" class="field-error-text">{{ errors.customerName }}</span>

                </div>



                <div class="form-group-field field-phone">

                  <label class="checkout-field-label">Số điện thoại <span class="req-star">*</span></label>

                  <input

                      type="tel"

                      v-model="customerPhone"

                      placeholder="Nhập số điện thoại"

                      class="form-input-text"

                      :class="{ 'input-field-error': errors.customerPhone }"

                      @input="clearError('customerPhone')"

                  />

                  <span v-if="errors.customerPhone" class="field-error-text">{{ errors.customerPhone }}</span>

                </div>

              </div>



              <div class="form-group-field mt-3">

                <label class="checkout-field-label">Email <span class="req-star">*</span></label>

                <input

                    type="email"

                    v-model="customerEmail"

                    placeholder="Nhập email của bạn"

                    class="form-input-text"

                    :class="{ 'input-field-error': errors.customerEmail }"

                    @input="clearError('customerEmail')"

                />

                <span v-if="errors.customerEmail" class="field-error-text">{{ errors.customerEmail }}</span>

              </div>



              <!-- ĐỊA CHỈ GIAO HÀNG (Có tiêu đề rõ ràng từng ô) -->

              <div class="form-group-field mt-3">

                <label class="checkout-field-label">Địa chỉ chi tiết (Số nhà, ngõ, tên đường...) <span class="req-star">*</span></label>

                <input

                    type="text"

                    v-model="streetAddress"

                    placeholder="Nhập địa chỉ (số nhà, ngõ, tên đường...)"

                    class="form-input-text"

                    :class="{ 'input-field-error': errors.streetAddress }"

                    @input="clearError('streetAddress')"

                />

                <span v-if="errors.streetAddress" class="field-error-text">{{ errors.streetAddress }}</span>

              </div>



              <div class="form-grid-2 mt-3">

                <div class="form-group-field">

                  <label class="checkout-field-label">Tỉnh / Thành phố <span class="req-star">*</span></label>

                  <select

                      v-model="selectedProvince"

                      @change="onProvinceChange"

                      class="form-input-select"

                      :class="{ 'input-field-error': errors.selectedProvince }"

                  >

                    <option value="" disabled selected>-- Chọn Tỉnh / Thành phố --</option>

                    <option v-for="p in provincesList" :key="p.name || p" :value="p.name || p">

                      {{ p.name || p }}

                    </option>

                  </select>

                  <span v-if="errors.selectedProvince" class="field-error-text">{{ errors.selectedProvince }}</span>

                </div>



                <div class="form-group-field">

                  <label class="checkout-field-label">Phường / Xã <span class="req-star">*</span></label>

                  <select

                      v-model="selectedWard"

                      @change="clearError('selectedWard'); updateGhnShipping()"

                      class="form-input-select"

                      :disabled="!selectedProvince"

                      :class="{ 'input-field-error': errors.selectedWard }"

                  >

                    <option value="" disabled selected>-- Chọn Phường / Xã --</option>

                    <option v-for="w in currentWards" :key="w.name || w" :value="w.name || w">

                      {{ w.name || w }}

                    </option>

                  </select>

                  <span v-if="errors.selectedWard" class="field-error-text">{{ errors.selectedWard }}</span>

                </div>

              </div>





              <!-- THANH THAO TÁC ĐỊA CHỈ CHO KHÁCH HÀNG ĐÃ ĐĂNG NHẬP (CÓ NÚT THÊM ĐỊA CHỈ MỚI) -->

              <div v-if="isClientLoggedIn" class="address-book-toolbar mt-3">

                <div class="abt-left">

                <span v-if="savedAddresses.length > 0" class="abt-info">

                  <span class="abt-dot">✓</span> Địa chỉ đang chọn: <strong>{{ fullDeliveryAddress }}</strong>

                </span>

                  <span v-else class="abt-info text-muted">

                  Bạn chưa có địa chỉ nào được lưu

                </span>

                </div>

                <div class="abt-right">

                  <button

                      type="button"

                      v-if="false"

                      class="btn-add-new-addr-action"

                      @click="openAddAddressForm(); addressModalVisible = true"

                  >

                    + Thêm địa chỉ mới

                  </button>

                  <button



                      type="button"

                      class="btn-open-addr-list-action"

                      @click="openAddressModal"

                  >

                    Đổi địa chỉ{{ savedAddresses.length > 0 ? ` (${savedAddresses.length})` : '' }}

                  </button>

                </div>

              </div>

              <div v-if="false" class="delivery-schedule-notice mt-2">





              </div>

            </div>



            <!-- 3. Đơn vị vận chuyển (GHN Express thiết kế siêu gọn nhẹ) -->

            <div class="section-card-panel shipping-panel-slim mt-3">

              <h3 class="panel-section-title shipping-title-slim">Hình thức vận chuyển</h3>

              <div class="shipping-carrier-compact">

                <div class="scc-left">

                  <input type="radio" checked readonly class="scc-radio" />

                  <img src="/img/ghn-brand-logo.png" alt="GHN Express" class="scc-logo" />

                  <div class="scc-info-group">

                    <span class="scc-title">Giao Hàng Nhanh (GHN Express)</span>

                    <span v-if="ghnLeadTime" class="scc-leadtime-badge"> • {{ ghnLeadTime }}</span>

                  </div>

                </div>

                <div class="scc-right">

                <span class="scc-price">

                  <template v-if="ghnLoading">

                    <span class="scc-price-pending">Đang tính cước GHN...</span>

                  </template>

                  <template v-else-if="!hasEnteredAddress">

                    <span class="scc-price-pending">Chưa chọn địa chỉ</span>

                  </template>

                  <template v-else-if="shippingFee === 0">

                    MIỄN PHÍ

                  </template>

                  <template v-else>

                    {{ formatCurrency(shippingFee) }}

                  </template>

                </span>

                </div>

              </div>

            </div>



            <!-- 4. Phương thức thanh toán -->

            <div class="section-card-panel mt-4">

              <h3 class="panel-section-title">Phương thức thanh toán</h3>



              <div class="payment-methods-stack">

                <!-- Lựa chọn 1: COD -->

                <label class="payment-choice-card" :class="{ active: paymentMethod === 'COD' }">

                  <div class="choice-radio-wrap">

                    <input type="radio" value="COD" v-model="paymentMethod" name="payMethod" />

                  </div>

                  <div class="choice-icon-wrap">

                    <img src="/img/cod-truck.png" alt="COD" class="cod-truck-logo-img" />

                  </div>

                  <div class="choice-info-wrap">

                    <strong class="choice-title">Thanh toán khi nhận hàng (COD)</strong>

                    <span class="choice-desc">Quý khách thanh toán tiền mặt trực tiếp cho nhân viên giao nhận khi nhận hàng.</span>

                  </div>

                </label><div style="display:none"><div>

              </div>

              </div>

                <!-- Lựa chọn 4: MoMo mock, sẵn sàng thay bằng Sandbox thật -->
                <label class="payment-choice-card" :class="{ active: paymentMethod === 'MOMO' }">
                  <div class="choice-radio-wrap">
                    <input type="radio" value="MOMO" v-model="paymentMethod" name="payMethod" />
                  </div>
                  <div class="choice-icon-wrap" style="background:#a50064;color:#fff;border-radius:12px;font-weight:900;font-size:12px;">momo</div>
                  <div class="choice-info-wrap">
                    <div class="title-with-pill">
                      <strong class="choice-title">Thanh toán bằng Ví MoMo</strong>
                      <span class="pay-rec-badge" style="background:#fce7f3;color:#9d174d;">Thử nghiệm</span>
                    </div>
                    <span class="choice-desc">Mô phỏng cổng MoMo để kiểm thử dự án, không phát sinh tiền thật.</span>
                  </div>
                </label>



                <!-- Lựa chọn 2: VietQR (Napas 247) -->

                <label class="payment-choice-card" :class="{ active: paymentMethod === 'VIETQR' }">

                  <div class="choice-radio-wrap">

                    <input type="radio" value="VIETQR" v-model="paymentMethod" name="payMethod" />

                  </div>

                  <div class="choice-icon-wrap vietqr-badge-icon">

                    <span class="vietqr-mini-brand">VietQR</span>

                  </div>

                  <div class="choice-info-wrap">

                    <div class="title-with-pill">

                      <strong class="choice-title">Chuyển khoản VietQR (Napas 247)</strong>

                      <span class="pay-rec-badge">Khuyên dùng</span>

                    </div>

                    <span class="choice-desc">Quét mã QR qua ứng dụng Ngân hàng (MB, Techcombank, VCB,...) hoặc ví điện tử, tự động khớp lệnh tức thì.</span>

                  </div>

                </label>



                <!-- Lựa chọn 3: VNPAY -->

                <label class="payment-choice-card" :class="{ active: paymentMethod === 'VNPAY' }">

                  <div class="choice-radio-wrap">

                    <input type="radio" value="VNPAY" v-model="paymentMethod" name="payMethod" />

                  </div>

                  <div class="choice-icon-wrap">

                    <img src="https://sandbox.vnpayment.vn/paymentv2/Images/brands/logo.svg" alt="VNPAY" class="vnpay-logo-img" />

                  </div>

                  <div class="choice-info-wrap">

                    <strong class="choice-title">Cổng thanh toán trực tuyến VNPAY</strong>

                    <span class="choice-desc">Quét mã VNPAY-QR qua ứng dụng Ngân hàng hoặc thẻ ATM / Internet Banking / Visa.</span>

                  </div>

                </label><div style="display:none"><div>

              </div>

              </div>

              </div>

            </div>

          </div>



          <!-- ============================================== -->

          <!-- CỘT PHẢI: SẢN PHẨM GIỎ HÀNG & VOUCHER & TỔNG KẾT TÀI CHÍNH -->

          <!-- ============================================== -->

          <div class="right-summary-column">

            <!-- 1. Danh sách sản phẩm trong giỏ -->

            <div class="summary-section-box">

              <div class="cart-items-header-bar">

                <span class="checkout-items-title">Sản phẩm thanh toán ({{ activeCheckoutItems.length }})</span><div style="display:none">

                <input

                    type="checkbox"

                    :checked="isAllSelected"

                    @change="toggleSelectAll"

                />



              </div>

                <button type="button" class="btn-edit-cart-link" @click="backToCartStep" title="Quay lại giỏ hàng để chọn lại hoặc thay đổi">

                  ✏️ Thay đổi sản phẩm

                </button>

              </div>



              <div v-if="activeCheckoutItems.length > 0" class="cart-items-list-scroll">

                <div

                    v-for="item in activeCheckoutItems"

                    :key="item.variantId"

                    class="cart-item-row"

                >

                  <!-- Checkbox chọn item -->

                  <div class="item-checkbox" style="display:none">

                    <input

                        type="checkbox"

                        :value="item.variantId"

                        v-model="selectedItemIds"

                    />

                  </div>



                  <!-- Ảnh sản phẩm -->

                  <div class="item-thumb-box">

                    <img :src="resolveProductImg(item)" :alt="item.productName" @error="onImgError" />

                  </div>



                  <!-- Thông tin & Stepper -->

                  <div class="item-details-col">

                    <h4 class="item-product-name">{{ item.productName }}</h4>

                    <div class="item-variant-pill">

                      {{ item.color }} / Size {{ item.size }}

                    </div>



                    <div class="item-qty-price-row">

                      <!-- Nút số lượng -->

                      <span class="checkout-static-qty">Số lượng: <strong>{{ item.quantity }}</strong></span><div class="qty-stepper-box" style="display:none">

                      <button

                          type="button"

                          class="btn-step"

                          @click="handleQtyChange(item.variantId, -1, item.quantity, item.maxStock)"

                          :disabled="item.quantity <= 1"

                      >

                        -

                      </button>

                      <span class="qty-val">{{ item.quantity }}</span>

                      <button

                          type="button"

                          class="btn-step"

                          @click="handleQtyChange(item.variantId, 1, item.quantity, item.maxStock)"

                          :disabled="item.maxStock != null && item.quantity >= item.maxStock"

                      >

                        +

                      </button>

                    </div>



                      <!-- Giá tiền -->

                      <div class="item-price-val">

                        <strong class="price-current">

                          {{ formatCurrency((item.discountPrice > 0 ? item.discountPrice : item.price) * item.quantity) }}

                        </strong>

                        <span
                            v-if="item.discountPrice > 0 && item.price > item.discountPrice"
                            class="price-original-checkout"
                        >
                          {{ formatCurrency(item.price * item.quantity) }}
                        </span>

                      </div>

                    </div>

                  </div>



                  <!-- Nút xóa 1 dòng -->

                  <button

                      type="button"

                      class="btn-del-single" style="display:none !important;"

                      @click="handleRemove(item.variantId, item.productName)"

                      title="Xóa sản phẩm này"

                  >

                    ✕

                  </button>

                </div>

              </div>



              <!-- Khối trạng thái khi giỏ hàng trống (Match style Coolmate) -->

              <div v-else class="cart-empty-inline-box">

                <div class="cei-icon">🛒</div>

                <h4 class="cei-title">Chưa có sản phẩm nào để thanh toán</h4>

                <p class="cei-sub">Chưa có sản phẩm nào được chọn để thanh toán.</p>

                <div class="cei-buttons">

                  <router-link to="/cua-hang" class="btn-cei-shop">

                    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="#d2a764" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" class="btn-shop-svg-icon">

                      <path d="M6 2L3 6v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6l-3-4z"></path>

                      <line x1="3" y1="6" x2="21" y2="6"></line>

                      <path d="M16 10a4 4 0 0 1-8 0"></path>

                    </svg>

                    <span>Khám Phá Sản Phẩm Ngay</span>

                    <span class="btn-cei-arrow">&rarr;</span>

                  </router-link>



                </div>

              </div>

            </div>



            <!-- 2. Khối Mã giảm giá (Chỉ fill mã công khai) -->

            <div class="summary-section-box mt-3">

              <h4 class="box-mini-title">Mã giảm giá</h4>



              <!-- Ô nhập voucher thủ công -->

              <div class="voucher-input-action-row">

                <input

                    type="text"

                    v-model="voucherInput"

                    placeholder="Nhập mã giảm giá..."

                    class="form-input-text voucher-text-input"

                    @keyup.enter="handleApplyVoucher()"

                />

                <button

                    type="button"

                    class="btn-apply-voucher"

                    @click="handleApplyVoucher()"

                    :disabled="!voucherInput.trim()"

                >

                  Áp dụng

                </button>

              </div>



              <!-- GỢI Ý MÃ GIẢM GIÁ (Chỉ hiển thị khi có mã công khai từ Admin DB) -->

              <div v-if="false" class="suggested-vouchers-row">

                <span class="sv-label">Gợi ý mã:</span>

                <div class="sv-tags-wrap">

                  <button

                      v-for="code in suggestedCodes"

                      :key="code"

                      type="button"

                      class="btn-suggest-code-tag"

                      :class="{

                    active: appliedVoucher?.code === code,

                    'is-personal-tag': isVoucherPersonal(availableVouchers.find(v => v.maPhieuGiamGia === code))

                  }"

                      @click="applySuggestedCode(code)"

                  >

                    {{ code }}

                  </button>

                </div>

              </div>



              <!-- Badge khi đã áp dụng thành công -->
              <div v-if="appliedVoucher" class="applied-voucher-chip">
                <div class="av-left">
                  <span class="av-ico">🎟️</span>
                  <div>
                    <div class="av-code-badge-row">
                      <strong class="av-code-text">Mã: {{ appliedVoucher.code }}</strong>
                      <span v-if="getVoucherRankInfo(appliedVoucher.id)" class="av-best-badge">Tốt nhất</span>
                    </div>
                    <span class="av-disc">
                      Đã giảm -{{ formatCurrency(appliedVoucher.discount) }}
                      <template v-if="appliedVoucher.raw && (Number(appliedVoucher.raw.loaiPhieuGiamGia) === 1 || String(appliedVoucher.raw.loaiPhieuGiamGia) === '%' || String(appliedVoucher.raw.loaiPhieuGiamGia) === 'PHAN_TRAM') && Number(appliedVoucher.raw.giamToiDa || 0) > 0">
                        • Giảm tối đa {{ formatCurrency(appliedVoucher.raw.giamToiDa) }}
                      </template>
                    </span>
                  </div>
                </div>
                <button type="button" class="btn-remove-v" @click="handleRemoveVoucher" title="Bỏ áp dụng mã">
                  ✕
                </button>
              </div>

              <!-- Bộ lọc phân loại phiếu: Tất cả | Dành riêng cho bạn | Toàn sàn -->
              <div v-if="hasPersonalVouchers && allAccessibleVouchersSorted.length > 0" class="voucher-filter-tabs">
                <button
                    type="button"
                    class="btn-v-tab"
                    :class="{ active: voucherTab === 'ALL' }"
                    @click="voucherTab = 'ALL'"
                >
                  Tất cả ({{ allAccessibleVouchersSorted.length }})
                </button>
                <button
                    v-if="personalVouchersCount > 0"
                    type="button"
                    class="btn-v-tab btn-v-tab-personal"
                    :class="{ active: voucherTab === 'PERSONAL' }"
                    @click="voucherTab = 'PERSONAL'"
                >
                  Dành riêng cho bạn ({{ personalVouchersCount }})
                </button>
                <button
                    type="button"
                    class="btn-v-tab"
                    :class="{ active: voucherTab === 'PUBLIC' }"
                    @click="voucherTab = 'PUBLIC'"
                >
                  Toàn sàn ({{ publicVouchersCount }})
                </button>
              </div>

              <!-- Danh sách thẻ voucher (bao gồm cả mã đủ và chưa đủ điều kiện) -->
              <div v-if="sortedAvailableVouchers.length > 0" class="public-coupons-carousel">
                <div
                    v-for="v in sortedAvailableVouchers"
                    :key="v.id"
                    class="coupon-card-ticket"
                    :class="{
                      active: appliedVoucher?.id === v.id,
                      'is-ineligible': !isVoucherEligibleNow(v)
                    }"
                    @click="applyCouponDirectly(v)"
                >
                  <div class="ticket-left">
                    <div class="ticket-header-line">
                      <span class="ticket-code">{{ v.maPhieuGiamGia }}</span>
                      <span v-if="isVoucherEligibleNow(v) && getVoucherRankInfo(v.id)" class="av-best-badge">Tốt nhất</span>
                      <span v-if="isVoucherPersonal(v)" class="v-personal-tag">Dành riêng</span>
                    </div>

                    <div class="ticket-name">
                      {{ (Number(v.loaiPhieuGiamGia) === 1 || String(v.loaiPhieuGiamGia) === '%' || String(v.loaiPhieuGiamGia) === 'PHAN_TRAM') ? `Giảm ${v.giaTriGiamGia}%` : `Giảm ${formatCurrency(v.giaTriGiamGia)}` }}
                      <span v-if="(Number(v.loaiPhieuGiamGia) === 1 || String(v.loaiPhieuGiamGia) === '%' || String(v.loaiPhieuGiamGia) === 'PHAN_TRAM') && v.giamToiDa && Number(v.giamToiDa) > 0">
                        • Giảm tối đa {{ formatCurrency(v.giamToiDa) }}
                      </span>
                      <span v-if="v.hoaDonToiThieu && Number(v.hoaDonToiThieu) > 0">
                        • Đơn từ {{ formatCurrency(v.hoaDonToiThieu) }}
                      </span>
                    </div>

                    <div v-if="!isVoucherEligibleNow(v) && selectedSubtotal > 0 && getVoucherMissingAmount(v) > 0" class="ticket-ineligible-hint">
                      Mua thêm {{ formatCurrency(getVoucherMissingAmount(v)) }} để áp dụng
                    </div>

                    <div class="ticket-hsd" v-if="v.ngayKetThuc">
                      HSD: {{ formatDate(v.ngayKetThuc) }}
                    </div>
                  </div>

                  <div class="ticket-right">
                    <button
                      type="button"
                      class="btn-ticket-use"
                      :class="{
                        applied: appliedVoucher?.id === v.id,
                        ineligible: !isVoucherEligibleNow(v)
                      }"
                      :disabled="!isVoucherEligibleNow(v)"
                    >
                      {{ appliedVoucher?.id === v.id ? '✓ Đang dùng' : (isVoucherEligibleNow(v) ? 'Áp dụng' : 'Chưa đủ ĐK') }}
                    </button>
                  </div>
                </div>
              </div>

              <!-- Khi chưa chọn sản phẩm trong giỏ -->
              <div v-else-if="selectedSubtotal <= 0" class="voucher-empty-notice">
                <span class="v-empty-icon">🛒</span>
                <p>Tích chọn sản phẩm để hệ thống tự động tìm và áp dụng mã giảm giá tốt nhất cho bạn.</p>
              </div>

              <!-- Khi không có mã nào trên hệ thống -->
              <div v-else class="voucher-empty-notice">
                <span class="v-empty-icon">🏷️</span>
                <p>Hiện chưa có mã giảm giá nào khả dụng cho đơn hàng <strong>{{ formatCurrency(selectedSubtotal) }}</strong>.</p>
                <span class="v-empty-hint">💡 Mua thêm sản phẩm để đủ điều kiện áp dụng các ưu đãi giảm giá!</span>
              </div>

            </div>

            <!-- 4. Tóm tắt đơn hàng & Nút Mua ngay (Ảnh 4 & Ảnh 5) -->

            <div class="summary-section-box mt-3 final-totals-box">

              <h4 class="box-mini-title">Tóm tắt đơn hàng</h4>



              <div class="totals-lines">

                <div class="t-line">
                  <span>Tổng tiền hàng ({{ activeCheckoutItems.reduce((acc, it) => acc + (it.quantity || 1), 0) }} sản phẩm)</span>
                  <strong>{{ formatCurrency(selectedSubtotal) }}</strong>
                </div>

                <div v-if="voucherDiscount > 0" class="t-line discount-highlight">
                  <span>
                    <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="#ef4444" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" class="voucher-tag-svg" style="margin-right: 4px; vertical-align: middle;">
                      <path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z"></path>
                      <line x1="7" y1="7" x2="7.01" y2="7"></line>
                    </svg>
                    Giảm giá [{{ appliedVoucher?.code }}]:
                  </span>
                  <strong class="text-discount">-{{ formatCurrency(voucherDiscount) }}</strong>
                </div>

                <div class="t-line ghn-ship-line">
                  <span class="ghn-ship-label">
                    Phí vận chuyển
                    <img src="/img/ghn-brand-logo.png" alt="GHN" class="ghn-inline-brand-logo" />
                  </span>
                  <span class="ship-cost">
                    <template v-if="!hasEnteredAddress">
                      <span class="text-muted" style="font-size: 13px; font-weight: 500; font-style: italic;">Chưa chọn địa chỉ</span>
                    </template>
                    <template v-else-if="shippingFee === 0">
                      MIỄN PHÍ
                    </template>
                    <template v-else>
                      {{ formatCurrency(shippingFee) }}
                    </template>
                  </span>
                </div>



                <div class="t-line grand-total-line">

                  <span class="grand-label">TỔNG CỘNG:</span>

                  <strong class="grand-value text-gold">{{ formatCurrency(finalTotal) }}</strong>

                </div>

              </div>



              <!-- Nút hành động chính ĐẶT HÀNG chuẩn màu thương hiệu (Ảnh 1 & Ảnh 4) -->

              <button

                  type="button"

                  class="btn-place-order-main btn-gold-buy-now"

                  :disabled="submitting || activeCheckoutItems.length === 0"

                  @click="handlePlaceOrder"

              >

                <span v-if="submitting">Đang xử lý đơn hàng...</span>

                <span v-else>Đặt hàng</span>

              </button>





            </div>

          </div>

        </div>

      </div>



    </div>



    <!-- Modal Đăng nhập / Đăng ký nếu khách muốn đăng nhập -->

    <ModalDangNhap

        v-model="showLoginModal"

        :initial-view="authInitialView"

        @login-success="handleLoginSuccess"

    />

    <!-- Thông báo giá sản phẩm vừa thay đổi khi đang đặt hàng -->
    <Teleport to="body">
      <div v-if="showPriceChangeModal && priceChangeItems.length > 0" class="client-confirm-order-backdrop" @click.self="cancelPriceChangeModal">
        <div class="cart-voucher-warning-card animate-pop">
          <div class="cart-voucher-warning-head">
            <div>
              <h3>⚠ Thông báo: Giá sản phẩm đã thay đổi</h3>
              <p>Giá bán hoặc ưu đãi của một số sản phẩm trong đơn hàng vừa được cập nhật.</p>
            </div>
            <button class="confirm-close-btn" @click="cancelPriceChangeModal">&times;</button>
          </div>
          <div class="cart-voucher-warning-body">
            <div class="cart-voucher-notice">
              Đơn hàng chưa được tạo. Vui lòng kiểm tra lại giá mới bên dưới trước khi tiếp tục đặt hàng.
            </div>
            <div class="price-change-list">
              <div v-for="item in priceChangeItems" :key="item.variantId" class="price-change-item-row">
                <div class="pc-item-info">
                  <strong>{{ item.productName }}</strong>
                  <span>{{ item.color }} / Size {{ item.size }} × {{ item.quantity }}</span>
                </div>
                <div class="pc-item-prices">
                  <span class="pc-old-price">{{ formatCurrency(item.oldPrice) }}</span>
                  <span class="pc-arrow">→</span>
                  <strong class="pc-new-price">{{ formatCurrency(item.newPrice) }}</strong>
                </div>
              </div>
            </div>
            <div class="cart-voucher-diff">
              <span>Tổng tiền hàng (tạm tính)</span>
              <span>
                <s style="color:#94a3b8; margin-right: 6px;">{{ formatCurrency(priceChangeOldSubtotal) }}</s>
                <strong style="color:#0f172a;">{{ formatCurrency(priceChangeNewSubtotal) }}</strong>
              </span>
            </div>
          </div>
          <div class="cart-voucher-warning-actions">
            <button type="button" class="btn-warning-stay" @click="cancelPriceChangeModal">Quay lại kiểm tra</button>
            <button type="button" class="btn-warning-apply" @click="confirmPriceChangeAndContinue">Đồng ý giá mới &amp; Tiếp tục</button>
          </div>
        </div>
      </div>
    </Teleport>

    <!-- Voucher chỉ được đối chiếu tại thời điểm khách bấm đặt hàng -->
    <Teleport to="body">
      <div v-if="showCartVoucherWarning && cartVoucherWarning" class="client-confirm-order-backdrop" @click.self="cancelCartVoucherWarning">
        <div class="cart-voucher-warning-card animate-pop">
          <div class="cart-voucher-warning-head">
            <div>
              <h3>⚠ Cảnh báo: Phiếu giảm giá đã thay đổi</h3>
              <p>{{ cartVoucherWarning.reason }}</p>
            </div>
            <button class="confirm-close-btn" @click="cancelCartVoucherWarning">&times;</button>
          </div>
          <div class="cart-voucher-warning-body">
            <div class="cart-voucher-notice">
              Đơn hàng chưa được đặt. Nhấn Hủy để quay lại danh sách phiếu tốt nhất, hoặc áp dụng phiếu mới để tiếp tục.
            </div>
            <div class="cart-voucher-compare">
              <div class="cart-voucher-box old">
                <span>Phiếu trước đó</span>
                <template v-if="cartVoucherWarning.oldVoucher">
                  <strong>{{ cartVoucherWarning.oldVoucher.maPhieuGiamGia || appliedVoucher?.code }}</strong>
                  <small>{{ formatVoucherDiscountLabel(cartVoucherWarning.oldVoucher) }}</small>
                  <b>-{{ formatCurrency(cartVoucherWarning.oldDiscount) }}</b>
                </template>
                <em v-else>Chưa áp dụng phiếu</em>
              </div>
              <div class="cart-voucher-arrow">→</div>
              <div class="cart-voucher-box fresh">
                <span>Phiếu mới</span>
                <template v-if="cartVoucherWarning.newVoucher">
                  <strong>{{ cartVoucherWarning.newVoucher.maPhieuGiamGia }}</strong>
                  <small>{{ formatVoucherDiscountLabel(cartVoucherWarning.newVoucher) }}</small>
                  <b>-{{ formatCurrency(cartVoucherWarning.newDiscount) }}</b>
                </template>
                <strong v-else class="no-voucher">Không còn phiếu hợp lệ</strong>
              </div>
            </div>
            <div class="cart-voucher-diff">
              <span>Chênh lệch</span>
              <strong>{{ cartVoucherWarning.newDiscount - cartVoucherWarning.oldDiscount >= 0 ? '+' : '' }}{{ formatCurrency(cartVoucherWarning.newDiscount - cartVoucherWarning.oldDiscount) }}</strong>
            </div>
          </div>
          <div class="cart-voucher-warning-actions">
            <button type="button" class="btn-warning-stay" @click="cancelCartVoucherWarning">Hủy</button>
            <button type="button" class="btn-warning-apply" @click="applyCartVoucherWarning">
              {{ cartVoucherWarning.newVoucher ? 'Áp dụng thay đổi' : 'Gỡ phiếu không hợp lệ' }}
            </button>
          </div>
        </div>
      </div>
    </Teleport>



    <!-- POPUP XÁC NHẬN ĐƠN HÀNG TRƯỚC KHI ĐẶT (FORM CHUẨN THEO ẢNH 3) -->

    <Teleport to="body">

      <div v-if="showConfirmOrderModal" class="client-confirm-order-backdrop" @click.self="showConfirmOrderModal = false">

        <div class="client-confirm-order-card animate-pop">

          <!-- Header Modal -->

          <div class="confirm-modal-header">

            <h3 class="confirm-modal-title">Xác nhận thông tin đơn hàng</h3>

            <button class="confirm-close-btn" @click="showConfirmOrderModal = false" title="Đóng modal" aria-label="Đóng">&times;</button>

          </div>



          <!-- Body Modal -->

          <div class="confirm-modal-body custom-slim-scroll">

            <!-- Khối 1: Thông tin khách hàng & Giao hàng (Ảnh 3) -->

            <div class="confirm-info-box">

              <div class="confirm-meta-grid">

                <div class="confirm-meta-col">

                  <span class="c-lbl">Khách hàng:</span>

                  <strong class="c-val">{{ customerName || 'Khách vãng lai' }}</strong>

                </div>

                <div class="confirm-meta-col">

                  <span class="c-lbl">Số điện thoại:</span>

                  <strong class="c-val phone-text">{{ customerPhone || 'Chưa cung cấp' }}</strong>

                </div>



                <div class="confirm-meta-col">

                  <span class="c-lbl">Hình thức nhận:</span>

                  <strong class="c-val text-delivery">Giao hàng tận nơi</strong>

                </div>

                <div class="confirm-meta-col">

                  <span class="c-lbl">Địa chỉ giao:</span>

                  <span class="c-val addr-text">{{ fullDeliveryAddress || 'Chưa chọn địa chỉ' }}</span>

                </div>



                <div class="confirm-meta-col">

                  <span class="c-lbl">Thanh toán:</span>

                  <strong class="c-val text-primary-gold">

                    {{ paymentMethod === 'MOMO' ? 'Ví MoMo - Chế độ thử nghiệm' : (paymentMethod === 'VNPAY' ? 'Chuyển khoản (VNPay)' : (paymentMethod === 'VIETQR' ? 'Chuyển khoản VietQR (Napas 247)' : 'Tiền mặt khi nhận hàng (COD)')) }}

                  </strong>

                </div>

                <div class="confirm-meta-col" v-if="customerEmail">

                  <span class="c-lbl">Email:</span>

                  <span class="c-val">{{ customerEmail }}</span>

                </div>

                <div class="confirm-meta-col full-row" v-if="orderNote">

                  <span class="c-lbl">Ghi chú:</span>

                  <span class="c-val font-italic">"{{ orderNote }}"</span>

                </div>

              </div>

            </div>



            <!-- Khối 2: Bảng sản phẩm đặt mua (Ảnh 3) -->

            <div class="confirm-items-table-wrap custom-slim-scroll">

              <table class="confirm-table">

                <thead>

                <tr>

                  <th class="col-prod text-left">Sản phẩm</th>

                  <th class="col-qty text-center">Số lượng</th>

                  <th class="col-price text-right">Đơn giá</th>

                  <th class="col-total text-right">Thành tiền</th>

                </tr>

                </thead>

                <tbody>

                <tr v-for="item in activeCheckoutItems" :key="item.variantId">

                  <td class="col-prod">

                    <div class="confirm-prod-cell">

                      <div class="prod-thumb-container">

                        <img :src="resolveProductImg(item)" :alt="item.productName" class="confirm-prod-thumb" @error="onImgError" />

                      </div>

                      <div class="confirm-prod-info">

                        <div class="confirm-prod-title">{{ item.productName }}</div>

                        <div class="confirm-prod-sub" v-if="(item.color || item.colorName) || (item.size || item.sizeName)">

                          {{ item.color || item.colorName }} / Size {{ item.size || item.sizeName }}

                        </div>

                        <!-- Hiển thị đợt giảm giá & tag % -->
                        <div class="confirm-prod-tags" v-if="item.tenDotGiamGia || item.campaignName || (item.discountPrice > 0 && item.price > item.discountPrice)">
                            <span v-if="item.tenDotGiamGia || item.campaignName" class="badge-campaign-chip">
                              <svg class="campaign-tag-svg" viewBox="0 0 24 24" width="10" height="10" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
                                <path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z"></path>
                                <line x1="7" y1="7" x2="7.01" y2="7"></line>
                              </svg>
                              {{ item.tenDotGiamGia || item.campaignName }}
                            </span>
                          <span class="discount-percent-badge" v-if="item.discountPrice > 0 && item.price > item.discountPrice">
                              -{{ item.phanTramGiam || Math.round((item.price - item.discountPrice) / item.price * 100) }}%
                            </span>
                        </div>

                      </div>

                    </div>

                  </td>

                  <td class="col-qty text-center font-bold">{{ item.quantity }}</td>

                  <td class="col-price text-right">

                    <div class="confirm-price-main">{{ formatCurrency(item.discountPrice > 0 ? item.discountPrice : item.price) }}</div>
                    <div v-if="item.discountPrice > 0 && item.price > item.discountPrice" class="confirm-price-old">
                      {{ formatCurrency(item.price) }}
                    </div>

                  </td>

                  <td class="col-total text-right font-bold">

                    {{ formatCurrency((item.discountPrice > 0 ? item.discountPrice : item.price) * item.quantity) }}

                  </td>

                </tr>

                </tbody>

              </table>

            </div>



            <!-- Khối 3: Tóm tắt chi phí (Ảnh 3) -->

            <div class="confirm-cost-breakdown">

              <div class="cost-row">

                <span>Tổng tiền hàng ({{ activeCheckoutItems.reduce((acc, it) => acc + (it.quantity || 1), 0) }} sản phẩm):</span>

                <strong>{{ formatCurrency(selectedSubtotal) }}</strong>

              </div>

              <!-- Voucher giảm giá -->
              <div v-if="voucherDiscount > 0" class="cost-row discount-row voucher-row">

                <span class="inline-flex-label">
                  <svg class="voucher-tag-svg" viewBox="0 0 24 24" width="11" height="11" fill="none" stroke="#ef4444" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
                    <path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z"></path>
                    <line x1="7" y1="7" x2="7.01" y2="7"></line>
                  </svg>
                  Giảm giá [{{ appliedVoucher?.code }}]:
                </span>

                <strong class="text-discount">- {{ formatCurrency(voucherDiscount) }}</strong>

              </div>

              <div class="cost-row">

                <span class="shipping-label-with-ghn">Phí vận chuyển: <GhnLogoBadge :height="16" /></span>

                <strong>{{ shippingFee === 0 ? 'MIỄN PHÍ' : ('+ ' + formatCurrency(shippingFee || 0)) }}</strong>

              </div>

              <div class="cost-row total-highlight">

                <span class="total-label">Tổng thanh toán:</span>

                <strong class="total-big-val">{{ formatCurrency(finalTotal) }}</strong>

              </div>

            </div>

          </div>



          <!-- Footer Actions -->

          <div class="confirm-modal-footer">

            <button type="button" class="btn-confirm-cancel" :disabled="submitting" @click="showConfirmOrderModal = false">

              Hủy bỏ

            </button>

            <button type="button" class="btn-confirm-submit" :disabled="submitting" @click="executePlaceOrder">

              <span v-if="submitting">Đang xử lý đặt hàng...</span>

              <span v-else>Xác nhận đặt hàng</span>

            </button>

          </div>

        </div>

      </div>

    </Teleport>



    <!-- MODAL THANH TOÁN MOMO DEMO QUA ĐIỆN THOẠI -->
    <Teleport to="body">
      <div v-if="showMomoQrModal" class="client-qr-modal-backdrop">
        <div class="client-qr-modal momo-client-modal">
          <header class="client-qr-header">
            <div><span class="momo-client-badge">momo</span><strong>Thanh toán Ví MoMo</strong></div>
          </header>
          <div class="client-qr-content">
            <div class="client-qr-left">
              <img :src="momoQrImage" alt="QR thanh toán MoMo demo" />
              <strong>Quét bằng camera điện thoại</strong>
              <span>Điện thoại cần kết nối cùng mạng Wi-Fi với máy đang chạy website</span>
            </div>
            <div class="client-qr-right">
              <div class="client-waiting" :class="{ expired: momoRemainingSeconds <= 0 }"><i></i> {{ momoRemainingSeconds > 0 ? 'Hệ thống đang chờ xác nhận trên điện thoại...' : 'Phiên thanh toán đã hết hạn' }}</div>
              <div class="momo-countdown" :class="{ expired: momoRemainingSeconds <= 0 }">
                <span>Thời gian chuyển tiền còn lại</span>
                <strong>{{ momoCountdownText }}</strong>
              </div>
              <div class="client-payment-info">
                <div><span>Mã đơn hàng</span><strong>{{ momoOrderCode }}</strong></div>
                <div><span>Phương thức</span><strong>Ví MoMo · Demo</strong></div>
                <div><span>Số tài khoản</span><span class="momo-copy-value"><strong class="momo-account-number">0988888888</strong><button type="button" @click="copyText('0988888888', 'momo-account')">{{ copiedField === 'momo-account' ? '✓ Đã chép' : 'Sao chép' }}</button></span></div>
                <div><span>Tên chủ tài khoản</span><span class="momo-copy-value"><strong>FF T-SHIRT STORE</strong><button type="button" @click="copyText('FF T-SHIRT STORE', 'momo-owner')">{{ copiedField === 'momo-owner' ? '✓ Đã chép' : 'Sao chép' }}</button></span></div>
                <div><span>Số tiền</span><strong class="momo-money">{{ formatCurrency(momoAmount) }}</strong></div>
              </div>
              <p>Quét mã QR bằng điện thoại và xác nhận thanh toán trên trang được mở.</p>
              <div class="momo-modal-actions">
                <button type="button" class="momo-view-order" @click="viewMomoOrder">Xem đơn hàng</button>
                <button type="button" class="momo-dismiss" @click="dismissMomoQrModal">Đóng</button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </Teleport>

    <!-- MODAL THANH TOÁN VIETQR NAPAS 247 -->

    <Teleport to="body">

      <div v-if="showVietQrModal" class="vietqr-modal-backdrop animate-fade-in">

        <div class="vietqr-modal-card animate-pop">

          <!-- Header -->

          <div class="vietqr-header">

            <div class="vietqr-header-left">

              <span class="vietqr-header-title">Thanh toán Chuyển khoản VietQR</span>

              <small>Quét mã bằng ứng dụng ngân hàng hoặc ví điện tử</small>

            </div>

            <span class="vietqr-order-pill">Mã HĐ: {{ qrOrderCode }}</span>

            <button class="vietqr-close-x" @click="dismissVietQrModal" title="Đóng">&times;</button>

          </div>



          <!-- Body -->

          <div class="vietqr-body-grid">

            <!-- Left: QR Code box -->

            <div class="vietqr-left-col">

              <div class="vietqr-frame-box">

                <img

                    :src="vietQrData?.vietQrUrl || `https://img.vietqr.io/image/MB-0988888888-compact2.png?amount=${qrAmount}&addInfo=${encodeURIComponent(vietQrData?.noiDungChuyenKhoan || ('FFTSHIRT ' + qrOrderCode))}&accountName=FF%20TSHIRT%20VIETNAM`"

                    alt="VietQR Napas 247"

                    class="vietqr-img-tag"

                />

              </div>

              <div class="vietqr-scan-guide">

                <strong>FF T-SHIRT STORE</strong>
                <span>0988888888</span>
                <b>Số tiền: {{ formatCurrency(qrAmount) }}</b>

              </div>

            </div>



            <!-- Right: Account details & status -->

            <div class="vietqr-right-col">

              <div class="vietqr-status-bar" :class="{ expired: vietQrRemainingSeconds <= 0 }">

                <span class="pulse-indicator"></span>

                <span class="status-text">
                  {{ vietQrRemainingSeconds > 0 ? 'Hệ thống đang chờ giao dịch chuyển khoản...' : 'Mã thanh toán đã hết thời gian chờ' }}
                </span>
                <strong class="vietqr-countdown">{{ vietQrCountdownText }}</strong>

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

                  <div class="d-val-with-copy">
                    <span class="d-val font-semibold uppercase">{{ vietQrData?.tenChuTaiKhoan || 'FF TSHIRT VIETNAM' }}</span>
                    <button
                        type="button"
                        class="btn-copy-chip"
                        @click="copyText(vietQrData?.tenChuTaiKhoan || 'FF TSHIRT VIETNAM', 'vietqr-owner')"
                    >
                      {{ copiedField === 'vietqr-owner' ? '✓ Đã chép' : '📋 Sao chép' }}
                    </button>
                  </div>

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

              <div class="vietqr-client-summary">
                <div><span>Mã hóa đơn:</span><strong>{{ qrOrderCode }}</strong></div>
                <div><span>Tổng cần thanh toán:</span><strong>{{ formatCurrency(qrAmount) }}</strong></div>
                <div><span>Tiền chuyển khoản:</span><strong>{{ formatCurrency(qrAmount) }}</strong></div>
              </div>



              <div class="vietqr-warning-note">

                💡 <em>Quét QR và xác nhận trên điện thoại trước khi hết thời gian. Khi nhận được kết quả, màn hình sẽ tự chuyển sang đơn hàng.</em>

              </div>



              <div class="vietqr-action-buttons">

                <button

                    type="button"

                    class="btn-view-order-later"

                    @click="viewVietQrOrder"

                >

                  Xem đơn hàng

                </button>

                <button
                    type="button"
                    class="btn-dismiss-vietqr"
                    @click="dismissVietQrModal"
                >
                  Đóng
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



    <!-- MODAL QUẢN LÝ ĐỊA CHỈ KHÁCH HÀNG (GIỐNG 100% ẢNH MẪU 2 VÀ 3) -->

    <Teleport to="body">

      <div v-if="addressModalVisible" class="client-addr-modal-backdrop" @click.self="closeAddressModal">

        <div class="client-addr-modal-card animate-pop">

          <div class="client-addr-modal-header">

            <h3 class="client-addr-modal-title">

              Quản lý địa chỉ: {{ currentClientUser?.name }}

            </h3>

            <button class="client-addr-close-btn" @click="closeAddressModal" title="Đóng">&times;</button>

          </div>



          <div class="client-addr-modal-body">

            <!-- Thanh tác vụ trên: số lượng + nút Thêm địa chỉ mới -->

            <div class="addr-top-actions-bar">

              <span class="addr-total-count">

                Tổng cộng: {{ savedAddresses.length }} địa chỉ

              </span>

              <button

                  v-if="!showAddressForm"

                  type="button"

                  class="btn-primary-addr-sm"

                  @click="openAddAddressForm"

              >

                + Thêm địa chỉ mới

              </button>

            </div>



            <!-- FORM THÊM / SỬA ĐỊA CHỈ (ĐÚNG THEO ẢNH MẪU 3) -->

            <div v-if="showAddressForm" class="addr-inline-form-box">

              <h4 class="addr-form-box-title">

                {{ editingAddressId ? 'Chỉnh sửa địa chỉ' : 'Thêm địa chỉ mới' }}

              </h4>

              <div class="addr-form-grid-2">

                <div class="addr-form-field">

                  <label>Tỉnh / Thành phố <span class="req-star">*</span></label>

                  <select

                      v-model="addrForm.thanhPho"

                      @change="onAddrProvinceChange"

                      class="addr-form-select"

                  >

                    <option value="" disabled>-- Chọn Tỉnh / Thành phố --</option>

                    <option v-for="p in provincesList" :key="p.name || p" :value="p.name || p">

                      {{ p.name || p }}

                    </option>

                  </select>

                </div>



                <div class="addr-form-field">

                  <label>Phường / Xã <span class="req-star">*</span></label>

                  <select

                      v-model="addrForm.phuong"

                      :disabled="!addrForm.thanhPho"

                      class="addr-form-select"

                  >

                    <option value="" disabled>-- Chọn Phường / Xã --</option>

                    <option v-for="w in addrWardsList" :key="w.name || w" :value="w.name || w">

                      {{ w.name || w }}

                    </option>

                  </select>

                </div>



                <div class="addr-form-field full-width">

                  <label>Địa chỉ cụ thể <span class="req-star">*</span></label>

                  <input

                      v-model="addrForm.diaChiCuThe"

                      type="text"

                      placeholder="Số nhà, ngõ, tên đường..."

                      class="addr-form-input"

                  />

                </div>



                <div class="addr-form-field full-width">

                  <label class="addr-checkbox-label">

                    <input type="checkbox" v-model="addrForm.macDinh" />

                    <span>Đặt làm địa chỉ mặc định</span>

                  </label>

                </div>

              </div>



              <div class="addr-form-button-row">

                <button type="button" class="btn-cancel-addr" @click="cancelAddressForm">

                  Hủy

                </button>

                <button type="button" class="btn-save-addr" :disabled="savingAddress" @click="saveAddress">

                  {{ savingAddress ? 'Đang lưu...' : 'Lưu địa chỉ' }}

                </button>

              </div>

            </div>



            <!-- DANH SÁCH ĐỊA CHỈ HIỆN CÓ CỦA KHÁCH HÀNG (ĐÚNG THEO ẢNH MẪU 2) -->

            <div class="addr-items-scroll-list">

              <div v-if="loadingAddresses" class="addr-empty-state">

                Đang tải danh sách địa chỉ...

              </div>

              <div v-else-if="!savedAddresses.length && !showAddressForm" class="addr-empty-state">

                Khách hàng chưa có địa chỉ nào. Nhấn "+ Thêm địa chỉ mới" để tạo.

              </div>

              <div

                  v-for="addr in savedAddresses"

                  :key="addr.id"

                  class="addr-item-card"

                  :class="{ 'is-default': addr.macDinh, 'is-active-choice': selectedAddressId === addr.id }"

              >

                <div class="addr-card-main-col">

                  <div class="addr-card-header-row">

                    <span v-if="addr.macDinh" class="addr-default-badge">Mặc định</span>

                    <span class="addr-code-tag">{{ addr.maDiaChi }}</span>

                    <span v-if="selectedAddressId === addr.id" class="addr-active-choice-badge">✓ Đang chọn nhận hàng</span>

                  </div>

                  <div class="addr-card-address-text">

                    <strong>{{ addr.diaChiCuThe }}</strong>, {{ [addr.phuong, addr.huyen, addr.thanhPho].filter(Boolean).join(', ') }}

                  </div>

                </div>



                <div class="addr-card-btn-actions">

                  <button

                      type="button"

                      class="btn-text-act btn-select-addr"

                      @click="selectAddressForCheckout(addr); closeAddressModal()"

                  >

                    Giao đến đây

                  </button>

                  <button

                      v-if="!addr.macDinh"

                      type="button"

                      class="btn-text-act btn-set-default"

                      @click="setAsDefault(addr.id)"

                  >

                    Đặt làm mặc định

                  </button>

                  <button

                      type="button"

                      class="btn-text-act btn-edit-addr"

                      @click="editAddress(addr)"

                  >

                    Sửa

                  </button>

                  <button

                      v-if="!addr.macDinh"

                      type="button"

                      class="btn-text-act btn-del-addr"

                      @click="deleteAddress(addr.id)"

                  >

                    Xóa

                  </button>

                </div>

              </div>

            </div>

          </div>

        </div>

      </div>

    </Teleport>

  </div>

</template>



<style scoped>

.cart-checkout-page {

  background-color: #f8fafc;

  min-height: 100vh;

  padding-bottom: 70px;

  font-family: 'Be Vietnam Pro', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;

  color: #1e293b;

}



.container-client {

  max-width: 1400px;

  margin: 0 auto;

  padding: 0 1.5rem;

}



/* Cart step styling */



/* ======================================================== */

/* BƯỚC 1: GIAO DIỆN GIỎ HÀNG CHUẨN THIẾT KẾ ẢNH MẪU        */

/* ======================================================== */

.cart-step-wrapper {

  margin-top: 10px;

}



.cart-step-hero {

  text-align: center;

  margin-bottom: 30px;

}



.cart-fancy-title {

  font-family: 'Be Vietnam Pro', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;

  font-size: 26px;

  font-weight: 700;

  color: #1e293b;

  letter-spacing: -0.3px;

  margin: 0 0 6px;

  line-height: 1.15;

}



.cart-fancy-sub {

  font-size: 14px;

  color: #64748b;

  margin: 0;

}



.cart-step-layout {

  display: grid;

  grid-template-columns: 1fr 340px;

  gap: 28px;

  align-items: start;

}



@media (max-width: 1080px) {

  .cart-step-layout {

    grid-template-columns: 1fr;

  }

}



.cart-step-table-card {

  background: #ffffff;

  border: 1px solid #e2e8f0;

  border-radius: 12px;

  box-shadow: 0 4px 18px rgba(0, 0, 0, 0.02);

  overflow: hidden;

}



.table-header-row {

  display: grid;

  grid-template-columns: 2.2fr 1fr 0.9fr 1fr 1.1fr;

  align-items: center;

  padding: 16px 20px;

  border-bottom: 1px solid #e2e8f0;

  background: #f8fafc;

  font-size: 12.5px;

  font-weight: 800;

  color: #475569;

  letter-spacing: 0.5px;

}



.table-header-row .col-head {

  display: flex;

  align-items: center;

}



.col-prod {

  gap: 12px;

}



.col-price {

  justify-content: flex-start;

}



.col-discount {

  justify-content: center;

}



.col-qty {

  justify-content: center;

}



.col-total {

  justify-content: flex-end;

}



.custom-checkbox-label {

  display: inline-flex;

  align-items: center;

  cursor: pointer;

  user-select: none;

}

.custom-checkbox-label.is-disabled {

  cursor: not-allowed;

}



.custom-checkbox-label input {

  display: none;

}

.custom-checkbox-label input:disabled + .custom-check-box {

  background: #f1f5f9;

  border-color: #cbd5e1;

  opacity: 0.55;

  cursor: not-allowed;

}



.custom-check-box {

  width: 19px;

  height: 19px;

  border: 2px solid #cbd5e1;

  border-radius: 4px;

  background: #ffffff;

  display: flex;

  align-items: center;

  justify-content: center;

  transition: all 0.2s;

}



.custom-checkbox-label input:checked + .custom-check-box {

  background: #496883;

  border-color: #496883;

}



.custom-checkbox-label input:checked + .custom-check-box::after {

  content: '✓';

  color: #ffffff;

  font-size: 13px;

  font-weight: 800;

  line-height: 1;

}



.table-items-body {

  display: flex;

  flex-direction: column;

}



.cart-item-table-row {

  display: grid;

  grid-template-columns: 2.2fr 1fr 0.9fr 1fr 1.1fr;

  align-items: center;

  padding: 20px;

  border-bottom: 1px solid #f1f5f9;

  transition: background 0.2s;

}



.cart-item-table-row:hover {

  background: #f8fafc;

}



.cart-item-table-row:last-child {

  border-bottom: none;

}



.col-cell {

  display: flex;

  align-items: center;

}



.col-cell.col-prod {

  gap: 14px;

}



.prod-table-pic {

  width: 76px;

  height: 76px;

  border-radius: 8px;

  object-fit: cover;

  border: 1px solid #eef2f6;

  background: #f8fafc;

  flex-shrink: 0;

}



.prod-table-details {

  display: flex;

  flex-direction: column;

  gap: 4px;

}



.prod-table-name {

  margin: 0;

  font-size: 14.5px;

  font-weight: 700;

  color: #1e293b;

  line-height: 1.35;

}



.prod-table-badges {

  display: flex;

  gap: 6px;

}



.badge-size-tag {

  display: inline-block;

  padding: 2px 7px;

  font-size: 12px;

  background: #f1f5f9;

  color: #475569;

  border: 1px solid #e2e8f0;

  border-radius: 4px;

  font-weight: 600;

}



.prod-table-stock {

  font-size: 12px;

  color: #94a3b8;

}



.price-stack {

  display: flex;

  flex-direction: column;

  gap: 2px;

}



.price-sale {

  font-size: 14.5px;

  font-weight: 700;

  color: #0f172a;

}



.price-origin {

  font-size: 12px;

  color: #94a3b8;

  text-decoration: line-through;

}



.discount-percent-badge {

  display: inline-flex;

  align-items: center;

  gap: 4px;

  padding: 3px 8px;

  background: #ecfdf5;

  color: #15803d;

  border: 1px solid #bbf7d0;

  border-radius: 5px;

  font-size: 12.5px;

  font-weight: 700;

}



.text-dash {

  color: #d6d3d1;

  font-size: 14px;

}



.qty-pill-box {

  display: inline-flex;

  align-items: center;

  border: 1px solid #cbd5e1;

  border-radius: 6px;

  background: #ffffff;

  overflow: hidden;

}



.qty-pill-btn {

  width: 28px;

  height: 28px;

  background: #f8fafc;

  border: none;

  font-size: 15px;

  font-weight: 600;

  color: #475569;

  cursor: pointer;

  display: flex;

  align-items: center;

  justify-content: center;

  transition: all 0.15s;

}



.qty-pill-btn:hover:not(:disabled) {

  background: #e2e8f0;

  color: #0f172a;

}



.qty-pill-btn:disabled {

  opacity: 0.35;

  cursor: not-allowed;

}



.qty-pill-input {
  width: 44px;
  height: 28px;
  text-align: center;
  font-size: 13.5px;
  font-weight: 700;
  color: #0f172a;
  border: none;
  background: transparent;
  outline: none;
  padding: 0;
  -moz-appearance: textfield;
}

.qty-pill-input::-webkit-outer-spin-button,
.qty-pill-input::-webkit-inner-spin-button {
  -webkit-appearance: none;
  margin: 0;
}

.qty-pill-input:focus {
  background: #f1f5f9;
}

.qty-pill-val {

  width: 32px;

  text-align: center;

  font-size: 13.5px;

  font-weight: 700;

  color: #0f172a;

}



.col-cell.col-total {

  gap: 14px;

  justify-content: flex-end;

}



.item-line-total {

  font-size: 15px;

  font-weight: 800;

  color: #c2410c;

}



.btn-trash-row {

  width: 36px;

  height: 36px;

  display: inline-flex;

  align-items: center;

  justify-content: center;

  border: 1px solid #e2e8f0;

  border-radius: 10px;

  background: #ffffff;

  color: #94a3b8;

  cursor: pointer;

  transition: all 0.22s cubic-bezier(0.4, 0, 0.2, 1);

  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);

}



.btn-trash-row:hover {

  background: #fee2e2;

  border-color: #fca5a5;

  color: #ef4444;

  transform: translateY(-2px) scale(1.06);

  box-shadow: 0 4px 12px -2px rgba(239, 68, 68, 0.25);

}



.btn-trash-row:active {

  transform: scale(0.94);

}



.btn-trash-row .trash-icon-svg {

  transition: transform 0.2s ease;

}



.btn-trash-row:hover .trash-icon-svg {

  transform: rotate(-6deg) scale(1.1);

}



.table-footer-row {

  padding: 16px 20px;

  background: #ffffff;

  border-top: 1px solid #f5f1ed;

}



.link-add-more {

  display: inline-flex;

  align-items: center;

  gap: 6px;

  font-size: 13.5px;

  font-weight: 600;

  color: #64748b;

  text-decoration: none;

  transition: color 0.15s;

}



.link-add-more:hover {

  color: #475569;

  text-decoration: underline;

}



.cart-step-summary-card {

  background: #ffffff;

  border: 1px solid #e2e8f0;

  border-radius: 12px;

  padding: 24px;

  box-shadow: 0 4px 18px rgba(0, 0, 0, 0.02);

  position: sticky;

  top: 90px;

}



.summary-card-title {

  margin: 0 0 18px;

  font-size: 15px;

  font-weight: 800;

  color: #0f172a;

  letter-spacing: 0.5px;

  border-bottom: 1px solid #e2e8f0;

  padding-bottom: 12px;

}



.summary-card-body {

  display: flex;

  flex-direction: column;

  gap: 14px;

}



.sum-row-item {

  display: flex;

  justify-content: space-between;

  align-items: center;

  font-size: 14px;

  color: #64748b;

}



.sum-val {

  color: #0f172a;

}



.sum-card-sep {

  height: 1px;

  background: #f1f5f9;

  margin: 4px 0;

}



.sum-row-total {

  font-size: 15px;

}



.sum-total-label {

  font-weight: 700;

  color: #1e293b;

}



.sum-total-value {

  font-size: 21px;

  font-weight: 800;

  color: #c2410c;

}



.btn-action-proceed {

  width: 100%;

  padding: 15px 20px;

  background: #496883;

  color: #ffffff;

  border: none;

  border-radius: 6px;

  font-size: 14px;

  font-weight: 800;

  letter-spacing: 0.6px;

  cursor: pointer;

  margin-top: 10px;

  transition: all 0.2s;

  box-shadow: 0 4px 12px rgba(73, 104, 131, 0.25);

}



.btn-action-proceed:hover:not(:disabled) {

  background: #34485e;

  transform: translateY(-1px);

  box-shadow: 0 6px 16px rgba(73, 104, 131, 0.35);

}



.btn-action-proceed:disabled {

  opacity: 0.5;

  cursor: not-allowed;

  box-shadow: none;

}



.checkout-back-bar {

  display: flex;

  justify-content: space-between;

  align-items: center;

  margin-bottom: 22px;

  padding: 14px 20px;

  background: #ffffff;

  border: 1px solid #e2e8f0;

  border-radius: 10px;

  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.02);

  flex-wrap: wrap;

  gap: 12px;

}



.btn-step-back-cart {

  background: none;

  border: none;

  font-size: 13.5px;

  font-weight: 700;

  color: #6d4c41;

  cursor: pointer;

  display: inline-flex;

  align-items: center;

  gap: 6px;

  padding: 0;

  transition: color 0.15s;

}



.btn-step-back-cart:hover {

  color: #1e293b;

  letter-spacing: -0.3px;

  text-decoration: underline;

}



.checkout-flow-breadcrumbs {

  display: flex;

  align-items: center;

  gap: 8px;

  font-size: 13px;

}



.flow-step {

  color: #94a3b8;

  font-weight: 600;

}



.flow-step.clickable {

  color: #6d4c41;

  cursor: pointer;

}



.flow-step.clickable:hover {

  text-decoration: underline;

}



.flow-step.current {

  color: #1e293b;

  font-weight: 800;

}



.flow-sep {

  color: #cbd5e1;

}



@media (max-width: 768px) {

  .table-header-row {

    display: none;

  }

  .cart-item-table-row {

    grid-template-columns: 1fr;

    gap: 12px;

    padding: 16px;

  }

  .col-cell.col-price,

  .col-cell.col-discount,

  .col-cell.col-qty,

  .col-cell.col-total {

    justify-content: space-between;

  }

  .col-cell.col-price::before {

    content: 'Đơn giá:';

    font-size: 13px;

    color: #64748b;

  }

  .col-cell.col-discount::before {

    content: 'Giảm giá:';

    font-size: 13px;

    color: #64748b;

  }

  .col-cell.col-qty::before {

    content: 'Số lượng:';

    font-size: 13px;

    color: #64748b;

  }

  .col-cell.col-total::before {

    content: 'Tổng tiền:';

    font-size: 13px;

    color: #64748b;

  }

}



/* 1. Header Banner màu sắc thương hiệu website */

.page-hero-banner {

  background: linear-gradient(135deg, #0f172a 0%, #1e293b 50%, #2b394a 100%);

  color: #ffffff;

  padding: 38px 0 34px;

  text-align: center;

  border-bottom: 2px solid #ecd8af;

}



.hero-title {

  font-size: 28px;

  font-weight: 800;

  margin: 0 0 6px;

  color: #ffffff;

}



.hero-subtitle {

  color: #cbd5e1;

  font-size: 14px;

  margin: 0;

}



.page-body-container {

  margin-top: 28px;

}



/* 2. Trường hợp giỏ hàng trống */

.empty-cart-card {

  background: #ffffff;

  border: 1px solid #e2e8f0;

  border-radius: 14px;

  padding: 60px 20px;

  text-align: center;

  box-shadow: 0 2px 8px rgba(0,0,0,0.03);

}



.empty-icon {

  font-size: 56px;

  margin-bottom: 14px;

}



.empty-title {

  font-size: 22px;

  font-weight: 800;

  color: #0f172a;

  margin: 0 0 8px;

}



.empty-desc {

  font-size: 14px;

  color: #64748b;

  margin-bottom: 24px;

}



.btn-goto-shop {

  display: inline-block;

  background: #d2a764;

  color: #0f172a;

  font-weight: 800;

  font-size: 15px;

  padding: 13px 32px;

  border-radius: 10px;

  text-decoration: none;

  box-shadow: 0 4px 14px rgba(210, 167, 100, 0.4);

  transition: all 0.25s;

}



.btn-goto-shop:hover {

  background: #e0b875;

  transform: translateY(-2px);

}



.recom-section {

  margin-top: 50px;

  text-align: left;

  border-top: 1px solid #e2e8f0;

  padding-top: 30px;

}



.recom-title {

  font-size: 18px;

  font-weight: 800;

  color: #0f172a;

  margin-bottom: 18px;

}



.recom-grid {

  display: grid;

  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));

  gap: 20px;

}



/* 3. Bố cục 2 cột chính */

.checkout-split-grid {

  display: grid;

  grid-template-columns: 1.2fr 0.8fr;

  gap: 28px;

  align-items: start;

}



@media (max-width: 1024px) {

  .checkout-split-grid {

    grid-template-columns: 1fr;

  }

}



/* CỘT TRÁI */

.left-delivery-column {

  display: flex;

  flex-direction: column;

  gap: 20px;

}



.auth-helper-banner {

  background: #ffffff;

  border: 1px solid #e2e8f0;

  border-radius: 12px;

  padding: 14px 18px;

  box-shadow: 0 2px 6px rgba(0,0,0,0.02);

}



.logged-in-user-tag {

  display: flex;

  align-items: center;

  gap: 8px;

  font-size: 13.5px;

  color: #334155;

}



.guest-auth-actions {

  display: flex;

  align-items: center;

  gap: 10px;

  font-size: 13.5px;

  flex-wrap: wrap;

}



.btn-auth-link {

  background: none;

  border: none;

  color: #0284c7;

  font-weight: 700;

  cursor: pointer;

  padding: 0;

  text-decoration: underline;

}



.section-card-panel {

  background: #ffffff;

  border: 1px solid #e2e8f0;

  border-radius: 14px;

  padding: 24px;

  box-shadow: 0 2px 8px rgba(0,0,0,0.02);

}



.panel-section-title {

  font-size: 17px;

  font-weight: 800;

  color: #0f172a;

  margin: 0 0 18px;

  padding-bottom: 12px;

  border-bottom: 1px solid #f1f5f9;

}



.form-grid-2 {

  display: grid;

  grid-template-columns: 1fr 1fr;

  gap: 16px;

}



@media (max-width: 640px) {

  .form-grid-2 {

    grid-template-columns: 1fr;

  }

}



.form-group-field {

  display: flex;

  flex-direction: column;

  gap: 6px;

}



.form-group-field label {

  font-size: 13px;

  font-weight: 700;

  color: #334155;

}



.req {

  color: #ef4444;

}



.form-input-text,

.form-input-select {

  width: 100%;

  padding: 11px 14px;

  font-size: 14px;

  border: 1px solid #cbd5e1;

  border-radius: 8px;

  background-color: #ffffff;

  color: #0f172a;

  transition: all 0.2s;

  box-sizing: border-box;

}



.form-input-text:focus,

.form-input-select:focus {

  outline: none;

  border-color: #d2a764;

  box-shadow: 0 0 0 3px rgba(210, 167, 100, 0.2);

}



.input-field-error {

  border-color: #ef4444 !important;

  background-color: #fffaf0;

}



.field-error-text {

  font-size: 11.5px;

  color: #ef4444;

  font-weight: 600;

}



.mt-2 { margin-top: 8px; }

.mt-3 { margin-top: 14px; }

.mt-4 { margin-top: 20px; }



/* Tùy chọn mở rộng */

.form-checkbox-options {

  border-top: 1px dashed #e2e8f0;

  padding-top: 16px;

}



.checkbox-line-item {

  display: flex;

  align-items: center;

  gap: 8px;

  font-size: 13.5px;

  color: #334155;

  cursor: pointer;

  font-weight: 600;

}



.sub-field-expand {

  margin-top: 10px;

  margin-left: 24px;

}



/* PHƯƠNG THỨC THANH TOÁN */

.payment-methods-stack {

  display: flex;

  flex-direction: column;

  gap: 12px;

}



.payment-choice-card {

  display: flex;

  align-items: center;

  gap: 14px;

  padding: 16px 18px;

  border: 1.5px solid #e2e8f0;

  border-radius: 12px;

  cursor: pointer;

  transition: all 0.2s;

  background: #ffffff;

}



.payment-choice-card:hover {

  border-color: #cbd5e1;

  background: #f8fafc;

}



.payment-choice-card.active {

  border-color: #d2a764;

  background: #fffdfa;

  box-shadow: 0 2px 10px rgba(210, 167, 100, 0.15);

}



.choice-radio-wrap input {

  width: 18px;

  height: 18px;

  cursor: pointer;

  accent-color: #d2a764;

}



.choice-icon-wrap {

  font-size: 24px;

  display: flex;

  align-items: center;

}



.vnpay-logo-img {

  height: 22px;

  object-fit: contain;

}



.choice-info-wrap {

  display: flex;

  flex-direction: column;

  gap: 2px;

}



.choice-title {

  font-size: 14.5px;

  font-weight: 700;

  color: #0f172a;

}



.choice-desc {

  font-size: 12.5px;

  color: #64748b;

}



/* CỘT PHẢI */

.right-summary-column {

  display: flex;

  flex-direction: column;

  gap: 18px;

}



.summary-section-box {

  background: #ffffff;

  border: 1px solid #e2e8f0;

  border-radius: 14px;

  padding: 20px;

  box-shadow: 0 2px 8px rgba(0,0,0,0.02);

}



.box-mini-title {

  font-size: 15.5px;

  font-weight: 800;

  color: #0f172a;

  margin: 0 0 14px;

}



/* Danh sách sản phẩm trong giỏ */

.cart-items-header-bar {

  display: flex;

  justify-content: space-between;

  align-items: center;

  padding-bottom: 12px;

  border-bottom: 1px solid #f1f5f9;

  margin-bottom: 14px;

}



.select-all-label {

  display: flex;

  align-items: center;

  gap: 8px;

  font-size: 13.5px;

  font-weight: 700;

  color: #0f172a;

  cursor: pointer;

}



.btn-clear-all {

  background: none;

  border: none;

  color: #94a3b8;

  font-size: 12.5px;

  font-weight: 600;

  cursor: pointer;

  transition: color 0.2s;

}



.checkout-items-title {

  font-size: 14.5px;

  font-weight: 800;

  color: #0f172a;

}



.btn-edit-cart-link {

  background: none;

  border: none;

  color: #b88d4c;

  font-size: 12.5px;

  font-weight: 700;

  cursor: pointer;

  display: inline-flex;

  align-items: center;

  gap: 4px;

  padding: 4px 8px;

  border-radius: 6px;

  transition: all 0.2s;

}



.checkout-static-qty {

  font-size: 13px;

  color: #475569;

  background: #f8fafc;

  border: 1px solid #e2e8f0;

  padding: 3px 10px;

  border-radius: 6px;

  font-weight: 600;

  display: inline-flex;

  align-items: center;

  gap: 4px;

}



.checkout-static-qty strong {

  color: #0f172a;

  font-weight: 800;

}



.btn-edit-cart-link:hover {

  color: #93652b;

  background-color: #fefce8;

}



.btn-clear-all:hover {

  color: #ef4444;

}



.cart-empty-inline-box {

  padding: 36px 20px;

  text-align: center;

  background: #f8fafc;

  border-radius: 12px;

  border: 1px dashed #cbd5e1;

  margin: 10px 0;

}

.cei-icon {

  font-size: 38px;

  margin-bottom: 8px;

}

.cei-title {

  font-size: 16px;

  font-weight: 800;

  color: #0f172a;

  margin: 0 0 6px;

}

.cei-sub {

  font-size: 13px;

  color: #64748b;

  margin: 0 0 16px;

}

.cei-buttons {

  display: flex;

  flex-direction: column;

  gap: 10px;

  align-items: center;

}

.btn-cei-shop {

  display: inline-flex;

  align-items: center;

  justify-content: center;

  gap: 8px;

  padding: 10px 22px;

  background: #0f172a;

  color: #ffffff;

  font-size: 13px;

  font-weight: 700;

  border-radius: 8px;

  text-decoration: none;

  transition: all 0.2s ease;

  box-shadow: 0 2px 6px rgba(15, 23, 42, 0.12);

}

.btn-cei-shop:hover {

  background: #1e293b;

  transform: translateY(-1px);

  box-shadow: 0 4px 10px rgba(15, 23, 42, 0.2);

}

.btn-shop-svg-icon {

  stroke: #d2a764;

  flex-shrink: 0;

}

.btn-cei-arrow {

  color: #d2a764;

  font-weight: 800;

  margin-left: 2px;

  transition: transform 0.2s;

}

.btn-cei-shop:hover .btn-cei-arrow {

  transform: translateX(3px);

}

.btn-cei-sample {

  padding: 9px 18px;

  background: linear-gradient(135deg, #d2a764 0%, #b88d4c 100%);

  color: #0f172a;

  font-size: 13px;

  font-weight: 800;

  border: none;

  border-radius: 8px;

  cursor: pointer;

  box-shadow: 0 2px 8px rgba(210, 167, 100, 0.35);

  transition: all 0.2s;

}

.btn-cei-sample:hover {

  transform: translateY(-1px);

  box-shadow: 0 4px 12px rgba(210, 167, 100, 0.45);

}



.cart-items-list-scroll {

  display: flex;

  flex-direction: column;

  gap: 14px;

  max-height: 380px;

  overflow-y: auto;

  padding-right: 4px;

}



.cart-item-row {

  display: flex;

  align-items: center;

  gap: 12px;

  padding-bottom: 12px;

  border-bottom: 1px dashed #e2e8f0;

}



.cart-item-row:last-child {

  border-bottom: none;

  padding-bottom: 0;

}



.item-checkbox input {

  width: 17px;

  height: 17px;

  cursor: pointer;

  accent-color: #d2a764;

}



.item-thumb-box img {

  width: 58px;

  height: 64px;

  object-fit: cover;

  border-radius: 8px;

  border: 1px solid #e2e8f0;

}



.item-details-col {

  flex: 1;

  display: flex;

  flex-direction: column;

  gap: 4px;

}



.item-product-name {

  font-size: 13.5px;

  font-weight: 700;

  color: #0f172a;

  margin: 0;

  line-height: 1.35;

}



.item-variant-pill {

  font-size: 11.5px;

  color: #64748b;

  background: #f1f5f9;

  padding: 2px 7px;

  border-radius: 4px;

  display: inline-block;

  width: fit-content;

}



.item-qty-price-row {

  display: flex;

  justify-content: space-between;

  align-items: center;

  margin-top: 4px;

}



.qty-stepper-box {

  display: inline-flex;

  align-items: center;

  border: 1px solid #cbd5e1;

  border-radius: 6px;

  background: #ffffff;

}



.btn-step {

  width: 26px;

  height: 26px;

  border: none;

  background: none;

  cursor: pointer;

  font-weight: 700;

  font-size: 14px;

  color: #334155;

  transition: background 0.15s;

}



.btn-step:hover:not(:disabled) {

  background: #f1f5f9;

}



.btn-step:disabled {

  opacity: 0.3;

  cursor: not-allowed;

}



.qty-val {

  min-width: 26px;

  text-align: center;

  font-size: 13px;

  font-weight: 700;

  color: #0f172a;

}



.price-current {

  font-size: 14px;

  font-weight: 800;

  color: #0f172a;

}

.item-price-val {

  display: flex;

  flex-direction: column;

  align-items: flex-end;

  line-height: 1.2;

}

.price-original-checkout {

  margin-top: 4px;

  font-size: 12px;

  font-weight: 500;

  color: #94a3b8;

  text-decoration: line-through;

}



.btn-del-single {

  background: none;

  border: none;

  color: #cbd5e1;

  font-size: 16px;

  cursor: pointer;

  transition: color 0.2s;

  padding: 4px;

}



.btn-del-single:hover {

  color: #ef4444;

}



/* VOUCHER / MÃ GIẢM GIÁ */

.voucher-input-action-row {

  display: flex;

  gap: 8px;

  margin-bottom: 12px;

  align-items: stretch;

}



.voucher-text-input {

  flex: 1;

  height: 38px;

  padding: 0 12px !important;

  font-size: 13.5px !important;

  font-weight: 600;

  border: 1px solid #cbd5e1;

  border-radius: 6px;

  color: #0f172a;

  text-transform: uppercase;

  box-sizing: border-box;

}



.voucher-text-input::placeholder {

  text-transform: none;

  font-weight: 400;

  color: #94a3b8;

  letter-spacing: normal;

}



.btn-apply-voucher {

  height: 38px;

  background: #425b76;

  color: #ffffff;

  border: none;

  padding: 0 16px;

  border-radius: 6px;

  font-weight: 600;

  font-size: 13px;

  cursor: pointer;

  transition: all 0.2s;

  white-space: nowrap;

  display: inline-flex;

  align-items: center;

  justify-content: center;

}



.btn-apply-voucher:hover:not(:disabled) {

  background: #34485e;

}



.btn-apply-voucher:disabled {

  background: #94a3b8;

  opacity: 0.6;

  cursor: not-allowed;

}



.old-voucher-input-row {

  display: flex;

  gap: 8px;

  margin-bottom: 12px;

}



.old-voucher-text-input {

  flex: 1;

  text-transform: uppercase;

  font-weight: 700;

  letter-spacing: 0.5px;

}



.old-btn-apply-voucher {

  background: #1e293b;

  color: #ffffff;

  border: none;

  padding: 0 18px;

  border-radius: 8px;

  font-weight: 800;

  font-size: 12.5px;

  cursor: pointer;

  transition: all 0.2s;

  white-space: nowrap;

}



.btn-apply-voucher:hover:not(:disabled) {

  background: #0f172a;

}



.btn-apply-voucher:disabled {

  opacity: 0.5;

  cursor: not-allowed;

}



.applied-voucher-chip {
  display: flex;
  justify-content: space-between;
  align-items: center;
  background: #f0fdf4;
  border: 1px solid #bbf7d0;
  padding: 8px 12px;
  border-radius: 8px;
  margin-bottom: 10px;
}

.av-left {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
}

.av-ico {
  font-size: 18px;
}

.av-code-badge-row {
  display: flex;
  align-items: center;
  gap: 6px;
  line-height: 1.2;
}

.av-code-text {
  font-size: 12.5px;
  font-weight: 800;
  color: #0f172a;
}

.av-disc {
  display: block;
  font-size: 11.5px;
  color: #15803d;
  font-weight: 700;
  margin-top: 1px;
}

.btn-remove-v {
  background: none;
  border: none;
  color: #ef4444;
  font-size: 14px;
  cursor: pointer;
  font-weight: 700;
  padding: 2px 6px;
}

.btn-remove-v:hover {
  color: #dc2626;
}

/* CAROUSEL THẺ VOUCHER CÔNG KHAI - GỌN GÀNG, ĐẸP MẮT */
.public-coupons-carousel {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 220px;
  overflow-y: auto;
  padding-right: 2px;
}

.coupon-card-ticket {
  display: flex;
  justify-content: space-between;
  align-items: center;
  border: 1px dashed #cbd5e1;
  border-radius: 8px;
  padding: 8px 12px;
  background: #fafafa;
  cursor: pointer;
  transition: all 0.2s ease;
}

.coupon-card-ticket:hover {
  background: #f8fafc;
  border-color: #d2a764;
}

.coupon-card-ticket.active {
  background: #fffdf5;
  border: 1.5px solid #d2a764;
}

.coupon-card-ticket.is-ineligible {
  background: #f8fafc;
  border-color: #e2e8f0;
  opacity: 0.78;
}

.coupon-card-ticket.is-ineligible:hover {
  border-color: #cbd5e1;
  background: #f1f5f9;
}

.ticket-ineligible-hint {
  font-size: 10.5px;
  color: #b45309;
  font-weight: 600;
  line-height: 1.25;
}

.ticket-left {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.ticket-header-line {
  display: flex;
  align-items: center;
  gap: 6px;
}

.ticket-code {
  font-size: 12.5px;
  font-weight: 800;
  color: #0f172a;
  letter-spacing: 0.5px;
}

.av-best-badge {
  background: #e8f5e9;
  color: #2e7d32;
  font-size: 10.5px;
  font-weight: 700;
  padding: 1px 6px;
  border-radius: 4px;
  border: 1px solid #bbf7d0;
  line-height: 1.2;
}

.v-personal-tag {
  font-size: 10px;
  font-weight: 700;
  color: #7c3aed;
  background: #f3e8ff;
  border: 1px solid #d8b4fe;
  padding: 1px 5px;
  border-radius: 4px;
  line-height: 1.2;
}

.ticket-name {
  font-size: 11.5px;
  color: #475569;
  font-weight: 600;
  line-height: 1.3;
}

.ticket-hsd {
  font-size: 10.5px;
  color: #94a3b8;
  line-height: 1.2;
}

.ticket-right {
  display: flex;
  align-items: center;
  margin-left: 8px;
  flex-shrink: 0;
}

.btn-ticket-use {
  background: #f1f5f9;
  border: 1px solid #cbd5e1;
  color: #1e293b;
  font-size: 11px;
  font-weight: 700;
  padding: 4px 10px;
  border-radius: 6px;
  cursor: pointer;
  transition: all 0.2s;
  white-space: nowrap;
}

.btn-ticket-use:hover {
  background: #e2e8f0;
}

.btn-ticket-use.applied {
  background: #10b981;
  color: #ffffff;
  border-color: #10b981;
}

.btn-ticket-use.ineligible,
.btn-ticket-use:disabled {
  background: #e2e8f0;
  color: #64748b;
  border-color: #cbd5e1;
  cursor: not-allowed;
}

/* Empty notice */
.voucher-empty-notice {
  background: #f8fafc;
  border: 1px dashed #cbd5e1;
  border-radius: 8px;
  padding: 12px 10px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
}

.v-empty-icon {
  font-size: 20px;
}

.voucher-empty-notice p {
  margin: 0;
  font-size: 12px;
  color: #475569;
}

.v-empty-hint {
  font-size: 11px;
  color: #0284c7;
  font-weight: 600;
}

/* GHN VẬN CHUYỂN */

.ghn-official-badge {

  display: flex;

  align-items: center;

  gap: 12px;

}

.ghn-official-logo {

  height: 38px;

  width: auto;

  object-fit: contain;

  border-radius: 6px;

  background: #ffffff;

  padding: 2px 4px;

  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.08);

}

.ghn-title-group {

  display: flex;

  flex-direction: column;

}

.ghn-brand-main {

  font-size: 14px;

  font-weight: 800;

  color: #00467f;

  letter-spacing: 0.3px;

  line-height: 1.2;

}

.ghn-brand-sub {

  font-size: 11px;

  color: #ea580c;

  font-weight: 600;

  margin-top: 2px;

}



.ghn-shipping-summary {

  background: #f8fafc;

}



.ghn-brand-row {

  display: flex;

  justify-content: space-between;

  align-items: center;

  flex-wrap: wrap;

  gap: 8px;

}



.ghn-badge-tag {

  font-size: 12.5px;

  font-weight: 800;

  color: #ff6600;

}



.ghn-leadtime-badge {

  font-size: 12.5px;

  color: #0f172a;

}



.ghn-note-text {

  font-size: 11.5px;

  color: #64748b;

  margin: 4px 0 0;

}



/* TỔNG KẾT TÀI CHÍNH */

.totals-lines {

  display: flex;

  flex-direction: column;

  gap: 10px;

  border-bottom: 1px solid #f1f5f9;

  padding-bottom: 16px;

  margin-bottom: 18px;

}



.t-line {

  display: flex;

  justify-content: space-between;

  align-items: center;

  font-size: 14px;

  color: #475569;

}



.ship-cost {

  font-weight: 700;

  color: #0f172a;

}



.text-green {

  color: #15803d;

}



.grand-total-line {

  margin-top: 6px;

  padding-top: 10px;

  border-top: 1px dashed #cbd5e1;

}



.grand-label {

  font-size: 15px;

  font-weight: 800;

  color: #0f172a;

}



.grand-value {

  font-size: 20px;

  font-weight: 900;

}



.text-gold {

  color: #c59b27;

}



.btn-place-order-main {

  width: 100%;

  padding: 16px 0;

  background: #d2a764;

  border: none;

  color: #0f172a;

  font-size: 15.5px;

  font-weight: 800;

  border-radius: 10px;

  cursor: pointer;

  transition: all 0.25s;

  box-shadow: 0 4px 14px rgba(210, 167, 100, 0.4);

  letter-spacing: 0.3px;

}



.btn-place-order-main:hover:not(:disabled) {

  background: #e0b875;

  transform: translateY(-2px);

  box-shadow: 0 6px 18px rgba(210, 167, 100, 0.5);

}



.btn-place-order-main:disabled {

  opacity: 0.5;

  cursor: not-allowed;

}



.security-commitment {

  text-align: center;

  margin-top: 12px;

  font-size: 12px;

  color: #64748b;

}



/* MODAL ĐẶT HÀNG THÀNH CÔNG */

.order-success-modal-backdrop {

  position: fixed;

  inset: 0;

  background: rgba(15, 23, 42, 0.7);

  display: flex;

  align-items: center;

  justify-content: center;

  z-index: 9999;

  padding: 20px;

  backdrop-filter: blur(4px);

}



.order-success-card {

  background: #ffffff;

  border-radius: 16px;

  max-width: 580px;

  width: 100%;

  padding: 36px 30px;

  text-align: center;

  box-shadow: 0 20px 40px rgba(0,0,0,0.25);

  animation: popIn 0.3s cubic-bezier(0.16, 1, 0.3, 1);

}



@keyframes popIn {

  from { opacity: 0; transform: scale(0.92); }

  to { opacity: 1; transform: scale(1); }

}



.success-icon-badge {

  width: 60px;

  height: 60px;

  background: #10b981;

  color: #ffffff;

  border-radius: 50%;

  display: flex;

  align-items: center;

  justify-content: center;

  font-size: 32px;

  margin: 0 auto 16px;

  box-shadow: 0 6px 20px rgba(16, 185, 129, 0.35);

}



.success-title {

  font-size: 24px;

  font-weight: 800;

  color: #0f172a;

  margin: 0 0 8px;

}



.success-sub {

  font-size: 14px;

  color: #475569;

  margin: 0 0 24px;

  line-height: 1.5;

}



.success-summary-box {

  background: #f8fafc;

  border: 1px solid #e2e8f0;

  border-radius: 12px;

  padding: 18px 20px;

  text-align: left;

  margin-bottom: 24px;

}



.code-copy-row {

  display: flex;

  justify-content: space-between;

  align-items: center;

  padding-bottom: 12px;

  border-bottom: 1px dashed #cbd5e1;

  margin-bottom: 12px;

}



.code-val {

  font-size: 15px;

  color: #0284c7;

  margin-left: 6px;

}



.btn-copy-mini {

  background: #ffffff;

  border: 1px solid #cbd5e1;

  padding: 4px 10px;

  border-radius: 6px;

  font-size: 12px;

  font-weight: 700;

  cursor: pointer;

}



.email-sent-success-box {

  margin-top: 14px;

  background: #f0fdf4;

  border: 1px solid #bbf7d0;

  border-radius: 10px;

  padding: 12px 16px;

  display: flex;

  align-items: center;

  gap: 12px;

  font-size: 13.5px;

  color: #166534;

  line-height: 1.5;

}

.ess-icon {

  font-size: 20px;

  flex-shrink: 0;

}

.summary-meta-grid {

  display: flex;

  flex-direction: column;

  gap: 8px;

  font-size: 13.5px;

}



.meta-row {

  display: flex;

  justify-content: space-between;

}



.m-label {

  color: #64748b;

}



.m-val {

  color: #0f172a;

  text-align: right;

  max-width: 65%;

}



.meta-total-row {

  margin-top: 6px;

  padding-top: 8px;

  border-top: 1px dashed #cbd5e1;

}



.success-actions-row {

  display: flex;

  gap: 14px;

}



.btn-primary-action {

  flex: 1;

  padding: 13px 0;

  background: #d2a764;

  color: #0f172a;

  border: none;

  font-weight: 800;

  font-size: 14px;

  border-radius: 8px;

  cursor: pointer;

  transition: all 0.2s;

}



.btn-primary-action:hover {

  background: #e0b875;

}



.btn-secondary-action {

  flex: 1;

  padding: 13px 0;

  background: #f1f5f9;

  color: #334155;

  text-decoration: none;

  font-weight: 800;

  font-size: 14px;

  border-radius: 8px;

  display: flex;

  align-items: center;

  justify-content: center;

  transition: all 0.2s;

}



.btn-secondary-action:hover {

  background: #e2e8f0;

}



/* Freeship Progress Bar (Ảnh 2) */

.freeship-progress-card {

  background: #fffdfa;

  border: 1px solid #ecd8af;

  border-radius: 12px;

  padding: 14px 18px;

  margin-bottom: 16px;

  box-shadow: 0 1px 3px rgba(0,0,0,0.02);

}



.freeship-info-line {

  display: flex;

  align-items: center;

  gap: 10px;

  font-size: 14px;

  color: #1e293b;

  margin-bottom: 8px;

}



.fs-truck-icon {

  font-size: 18px;

}



.fs-bold {

  color: #0f172a;

  font-weight: 800;

  text-decoration: underline;

}



.fs-success {

  color: #166534;

  font-weight: 700;

}



.freeship-track {

  width: 100%;

  height: 6px;

  background-color: #f1f5f9;

  border-radius: 999px;

  overflow: hidden;

}



.freeship-bar {

  height: 100%;

  background: linear-gradient(90deg, #d4a373 0%, #3e5c76 100%);

  border-radius: 999px;

  transition: width 0.4s ease;

}



/* Bằng chứng xã hội / Social Proof (Ảnh 5) */

.social-proof-banner {

  display: flex;

  align-items: center;

  gap: 8px;

  font-size: 12.5px;

  color: #475569;

  padding: 10px 0 2px;

  font-style: italic;

}



.sp-icon {

  font-size: 15px;

}



/* Gợi ý mã giảm giá (Ảnh 3) */

.suggested-vouchers-row {

  display: flex;

  align-items: center;

  flex-wrap: wrap;

  gap: 8px;

  margin-top: 8px;

  margin-bottom: 12px;

}



.sv-label {

  font-size: 13px;

  color: #3e5c76;

  font-weight: 600;

}



.sv-tags-wrap {

  display: flex;

  align-items: center;

  flex-wrap: wrap;

  gap: 8px;

}



.btn-suggest-code-tag {

  background: #f0f7ff;

  border: 1px dashed #60a5fa;

  border-radius: 6px;

  padding: 3px 10px;

  font-size: 12.5px;

  font-weight: 700;

  color: #1d4ed8;

  letter-spacing: 0.3px;

  cursor: pointer;

  transition: all 0.2s ease;

}



.btn-suggest-code-tag:hover {

  background: #dbeafe;

  border-color: #2563eb;

  transform: translateY(-1px);

}



.btn-suggest-code-tag.active {

  background: #1d4ed8;

  border-color: #1d4ed8;

  color: #ffffff;

}



.referral-code-link-row {

  margin-top: 10px;

  text-align: right;

}



.referral-link {

  font-size: 12.5px;

  color: #0284c7;

  font-weight: 600;

  text-decoration: none;

}



.referral-link:hover {

  text-decoration: underline;

}



/* Form bổ sung chuẩn Coolmate */

.user-policy-consent-row {

  padding-bottom: 14px;

  border-bottom: 1px solid #f1f5f9;

  margin-bottom: 14px;

}



.consent-checkbox-label {

  display: flex;

  align-items: flex-start;

  gap: 8px;

  font-size: 12.5px;

  color: #475569;

  cursor: pointer;

  line-height: 1.4;

}



.consent-checkbox-label input {

  margin-top: 2px;

  accent-color: #d2a764;

}



.link-privacy-inline {

  color: #0284c7;

  text-decoration: underline;

  font-weight: 600;

}



.form-salutation-name-phone-row {

  display: flex;

  gap: 12px;

  align-items: flex-start;

}



.field-salutation {

  width: 95px;

  flex-shrink: 0;

}



.select-salutation-box {

  padding: 11px 10px;

  font-weight: 700;

}



.field-fullname {

  flex: 1;

}



.field-phone {

  flex: 1;

}



@media (max-width: 640px) {

  .form-salutation-name-phone-row {

    flex-direction: column;

  }

  .field-salutation {

    width: 100%;

  }

}



.field-sub-label {

  font-size: 13px;

  font-weight: 700;

  color: #334155;

  margin-bottom: 4px;

  display: block;

}



.delivery-schedule-notice {

  display: flex;

  align-items: center;

  gap: 6px;

  font-size: 12px;

  color: #64748b;

  margin-top: 8px;

}



.link-detail-sub {

  color: #0284c7;

  text-decoration: underline;

  font-weight: 600;

}



.gender-radio-row {

  display: flex;

  gap: 18px;

  align-items: center;

  margin-bottom: 6px;

}



.radio-inline {

  display: flex;

  align-items: center;

  gap: 6px;

  font-size: 13.5px;

  color: #334155;

  cursor: pointer;

  font-weight: 600;

}



.radio-inline input {

  accent-color: #d2a764;

}



.vat-info-icon {

  font-size: 12px;

  cursor: help;

}



.vat-fields-box {

  background: #f8fafc;

  padding: 14px;

  border-radius: 8px;

  border: 1px solid #e2e8f0;

}



.mb-2 {

  margin-bottom: 8px;

}



/* Nút Mua ngay (Ảnh 4) */

.btn-gold-buy-now {

  background: #d4a373 !important;

  color: #0f172a !important;

  font-weight: 800 !important;

  font-size: 17px !important;

  border-radius: 12px !important;

  box-shadow: 0 4px 14px rgba(212, 163, 115, 0.4) !important;

  letter-spacing: 0.5px !important;

}



.btn-gold-buy-now:hover:not(:disabled) {

  background: #e0b875 !important;

  transform: translateY(-2px);

  box-shadow: 0 6px 18px rgba(212, 163, 115, 0.55) !important;

}



.auth-sep-pipe {

  color: #cbd5e1;

  font-size: 14px;

  margin: 0 4px;

}



.btn-google-cart-quick {

  display: inline-flex;

  align-items: center;

  gap: 8px;

  background-color: #ffffff;

  border: 1.5px solid #cbd5e1;

  border-radius: 8px;

  padding: 6px 14px;

  font-size: 13.5px;

  font-weight: 600;

  color: #1e293b;

  cursor: pointer;

  transition: all 0.2s ease;

  box-shadow: 0 1px 2px rgba(0,0,0,0.04);

}



.btn-google-cart-quick:hover {

  background-color: #f8fafc;

  border-color: #94a3b8;

  box-shadow: 0 2px 6px rgba(0,0,0,0.08);

}



.cod-truck-badge-icon {

  width: 44px;

  height: 44px;

  border-radius: 10px;

  background-color: #f8fafc;

  border: 1px solid #cbd5e1;

  display: flex;

  align-items: center;

  justify-content: center;

}



.ghn-price-line {

  display: flex;

  justify-content: space-between;

  align-items: center;

  margin-top: 8px;

  padding-top: 8px;

  border-top: 1px dashed #e2e8f0;

}



.ghn-price-label {

  font-size: 13px;

  color: #475569;

}



.ghn-price-val {

  font-size: 14px;

  color: #0f172a;

  font-weight: 800;

}





.ghn-ship-line {

  display: flex;

  align-items: center;

  justify-content: space-between;

}



.ghn-ship-label {

  display: inline-flex;

  align-items: center;

  gap: 8px;

  color: #475569;

  font-size: 14px;

}



.ghn-inline-brand-logo {

  height: 16px;

  width: auto;

  object-fit: contain;

  vertical-align: middle;

}



.cod-truck-logo-img {

  width: 38px;

  height: 28px;

  object-fit: contain;

  display: block;

}





/* TIÊU ĐỀ TRƯỜNG NHẬP (LABELS) */

.checkout-field-label {

  display: block;

  font-size: 13px;

  font-weight: 700;

  color: #1e293b;

  margin-bottom: 6px;

  letter-spacing: -0.1px;

}

.req-star {

  color: #ef4444;

  margin-left: 2px;

  font-weight: 800;

}



/* ĐƠN VỊ VẬN CHUYỂN SIÊU GỌN NHẸ, TỐI GIẢN CHUẨN THƯƠNG HIỆU GHN */

.shipping-panel-slim {

  padding: 13px 18px !important;

}

.shipping-title-slim {

  font-size: 14.5px !important;

  margin-bottom: 8px !important;

  font-weight: 800;

}

.shipping-carrier-compact {

  display: flex;

  align-items: center;

  justify-content: space-between;

  padding: 7px 12px;

  border: 1px solid #e2e8f0;

  border-radius: 8px;

  background: #ffffff;

  transition: all 0.2s ease;

}

.shipping-carrier-compact:hover {

  border-color: #cbd5e1;

}

.scc-left {

  display: flex;

  align-items: center;

  gap: 10px;

}

.scc-info-group {

  display: flex;

  align-items: center;

  gap: 6px;

  flex-wrap: wrap;

}

.scc-leadtime-badge {

  font-size: 11.5px;

  color: #059669;

  font-weight: 700;

  background: #ecfdf5;

  padding: 1px 7px;

  border-radius: 6px;

  border: 1px solid #d1fae5;

}

.scc-radio {

  accent-color: #0f172a;

  width: 15px;

  height: 15px;

  cursor: pointer;

  margin: 0;

}

.scc-logo {

  height: 18px;

  width: auto;

  object-fit: contain;

}

.scc-title {

  font-size: 12.5px;

  font-weight: 600;

  color: #1e293b;

}

.scc-right {

  display: flex;

  align-items: center;

}

.scc-price {

  font-size: 13px;

  font-weight: 700;

  color: #0f172a;

}

.scc-price-pending {

  font-size: 12px;

  font-weight: 500;

  color: #94a3b8;

  font-style: italic;

}

.av-personal-badge {

  font-size: 11px;

  font-weight: 700;

  color: #7c3aed;

  background: #f3e8ff;

  border: 1px solid #ddd6fe;

  padding: 2px 8px;

  border-radius: 4px;

  margin-left: 6px;

  display: inline-flex;

  align-items: center;

  gap: 3px;

}



/* Tabs phân loại voucher */

.voucher-filter-tabs {

  display: flex;

  align-items: center;

  gap: 6px;

  margin-top: 10px;

  margin-bottom: 8px;

  overflow-x: auto;

  padding-bottom: 4px;

}



.btn-v-tab {

  background: #f1f5f9;

  border: 1px solid #e2e8f0;

  border-radius: 20px;

  padding: 4px 12px;

  font-size: 12px;

  font-weight: 600;

  color: #64748b;

  cursor: pointer;

  white-space: nowrap;

  transition: all 0.2s ease;

}



.btn-v-tab:hover {

  background: #e2e8f0;

  color: #1e293b;

}



.btn-v-tab.active {

  background: #1e293b;

  color: #ffffff;

  border-color: #1e293b;

}



.btn-v-tab-personal {

  color: #7c3aed;

  border-color: #ddd6fe;

  background: #fdf4ff;

}



.btn-v-tab-personal:hover {

  background: #fae8ff;

  color: #6b21a8;

}



.btn-v-tab-personal.active {

  background: #7c3aed;

  color: #ffffff;

  border-color: #7c3aed;

}



.btn-suggest-code-tag.is-personal-tag {

  border-color: #c084fc;

  color: #7c3aed;

  background: #faf5ff;

}



.btn-suggest-code-tag.is-personal-tag:hover {

  background: #f3e8ff;

  border-color: #a855f7;

}



.av-best-badge {

  font-size: 11px;

  font-weight: 700;

  color: #166534;

  background: #dcfce7;

  padding: 2px 6px;

  border-radius: 4px;

  margin-left: 6px;

}



/* =========================================================

   STYLE CHO SỔ ĐỊA CHỈ & MODAL QUẢN LÝ ĐỊA CHỈ KHÁCH HÀNG

   ========================================================= */

.panel-header-with-action {

  display: block;

  margin-bottom: 12px;

}



.panel-header-with-action .panel-section-title {

  margin-bottom: 0;

}



.btn-manage-addr-trigger {

  background: #f1f5f9;

  border: 1px solid #cbd5e1;

  border-radius: 8px;

  padding: 6px 14px;

  font-size: 0.84rem;

  font-weight: 600;

  color: #334155;

  cursor: pointer;

  transition: all 0.2s ease;

  display: inline-flex;

  align-items: center;

  gap: 5px;

}



.btn-manage-addr-trigger:hover {

  background: #e2e8f0;

  color: #0f172a;

}



.address-book-toolbar {

  display: flex;

  justify-content: space-between;

  align-items: center;

  flex-wrap: wrap;

  gap: 10px;

  background: #f8fafc;

  border: 1px dashed #94a3b8;

  border-radius: 10px;

  padding: 10px 14px;

}



.abt-left {

  font-size: 0.85rem;

  color: #334155;

}



.abt-dot {

  color: #16a34a;

  font-weight: 700;

  margin-right: 3px;

}



.btn-add-new-addr-action {

  background: #425b76;

  color: #ffffff;

  border: none;

  border-radius: 6px;

  padding: 6px 14px;

  font-size: 0.83rem;

  font-weight: 600;

  cursor: pointer;

  transition: background 0.2s;

}



.btn-add-new-addr-action:hover {

  background: #34485e;

}



.btn-open-addr-list-action {

  background: #ffffff;

  color: #425b76;

  border: 1px solid #cbd5e1;

  border-radius: 6px;

  padding: 6px 12px;

  font-size: 0.83rem;

  font-weight: 600;

  cursor: pointer;

  margin-left: 8px;

  transition: all 0.2s;

}



.btn-open-addr-list-action:hover {

  background: #f1f5f9;

}



/* Modal Quản lý địa chỉ khách hàng (Teleport) */

.client-addr-modal-backdrop {

  position: fixed;

  inset: 0;

  z-index: 999999;

  background-color: rgba(15, 23, 42, 0.6);

  backdrop-filter: blur(4px);

  display: flex;

  align-items: center;

  justify-content: center;

  padding: 16px;

}



.client-addr-modal-card {

  width: 100%;

  max-width: 680px;

  max-height: 90vh;

  background: #ffffff;

  border-radius: 16px;

  box-shadow: 0 25px 50px -12px rgba(0, 0, 0, 0.25);

  display: flex;

  flex-direction: column;

  overflow: hidden;

  animation: modalScaleIn 0.25s cubic-bezier(0.16, 1, 0.3, 1);

}



@keyframes modalScaleIn {

  from {

    opacity: 0;

    transform: scale(0.95);

  }

  to {

    opacity: 1;

    transform: scale(1);

  }

}



.client-addr-modal-header {

  display: flex;

  justify-content: space-between;

  align-items: center;

  padding: 18px 24px;

  border-bottom: 1px solid #f1ece4;

  background-color: #fcfbf9;

}



.client-addr-modal-title {

  font-size: 1.15rem;

  font-weight: 700;

  color: #2c445a;

  margin: 0;

}



.client-addr-close-btn {

  background: none;

  border: none;

  font-size: 1.7rem;

  line-height: 1;

  color: #94a3b8;

  cursor: pointer;

  padding: 4px;

  border-radius: 6px;

  transition: all 0.2s;

}



.client-addr-close-btn:hover {

  color: #0f172a;

  background: #f1f5f9;

}



.client-addr-modal-body {

  padding: 20px 24px;

  overflow-y: auto;

}



.addr-top-actions-bar {

  display: flex;

  justify-content: space-between;

  align-items: center;

  margin-bottom: 16px;

}



.addr-total-count {

  font-size: 0.95rem;

  font-weight: 600;

  color: #475569;

}



.btn-primary-addr-sm {

  background: #425b76;

  color: #ffffff;

  border: none;

  border-radius: 8px;

  padding: 8px 16px;

  font-size: 0.88rem;

  font-weight: 600;

  cursor: pointer;

  transition: all 0.2s;

}



.btn-primary-addr-sm:hover {

  background: #34485e;

}



/* Box form thêm/sửa địa chỉ */

.addr-inline-form-box {

  background-color: #fdfbf7;

  border: 1px solid #eedecb;

  border-radius: 12px;

  padding: 18px;

  margin-bottom: 20px;

}



.addr-form-box-title {

  font-size: 1rem;

  font-weight: 700;

  color: #2c445a;

  margin: 0 0 14px 0;

}



.addr-form-grid-2 {

  display: grid;

  grid-template-columns: 1fr 1fr;

  gap: 14px;

}



.addr-form-field {

  display: flex;

  flex-direction: column;

}



.addr-form-field.full-width {

  grid-column: span 2;

}



.addr-form-field label {

  font-size: 0.84rem;

  font-weight: 600;

  color: #334155;

  margin-bottom: 6px;

}



.addr-form-select,

.addr-form-input {

  width: 100%;

  height: 42px;

  border: 1px solid #cbd5e1;

  border-radius: 8px;

  padding: 0 12px;

  font-size: 0.92rem;

  color: #0f172a;

  background-color: #ffffff;

  outline: none;

  transition: border-color 0.2s;

  box-sizing: border-box;

}



.addr-form-select:focus,

.addr-form-input:focus {

  border-color: #425b76;

}



.addr-checkbox-label {

  display: inline-flex;

  align-items: center;

  gap: 8px;

  font-size: 0.88rem;

  font-weight: 600;

  color: #334155;

  cursor: pointer;

  margin-top: 4px;

}



.addr-checkbox-label input[type='checkbox'] {

  width: 16px;

  height: 16px;

  accent-color: #425b76;

}



.addr-form-button-row {

  display: flex;

  justify-content: flex-end;

  gap: 10px;

  margin-top: 16px;

}



.btn-cancel-addr {

  height: 38px;

  padding: 0 18px;

  border-radius: 8px;

  border: 1px solid #cbd5e1;

  background-color: #ffffff;

  color: #475569;

  font-size: 0.88rem;

  font-weight: 600;

  cursor: pointer;

  transition: all 0.2s;

}



.btn-cancel-addr:hover {

  background-color: #f1f5f9;

}



.btn-save-addr {

  height: 38px;

  padding: 0 20px;

  border-radius: 8px;

  border: none;

  background-color: #425b76;

  color: #ffffff;

  font-size: 0.88rem;

  font-weight: 600;

  cursor: pointer;

  transition: all 0.2s;

}



.btn-save-addr:hover {

  background-color: #34485e;

}



.btn-save-addr:disabled {

  opacity: 0.6;

  cursor: not-allowed;

}



/* Danh sách địa chỉ dạng thẻ */

.addr-items-scroll-list {

  display: flex;

  flex-direction: column;

  gap: 12px;

}



.addr-empty-state {

  text-align: center;

  padding: 32px 16px;

  color: #64748b;

  font-size: 0.92rem;

}



.addr-item-card {

  display: flex;

  justify-content: space-between;

  align-items: center;

  gap: 14px;

  padding: 14px 18px;

  border: 1px solid #e2e8f0;

  border-radius: 12px;

  background-color: #ffffff;

  transition: all 0.2s;

}



.addr-item-card.is-default {

  border-color: #425b76;

  background-color: #f8fafc;

}



.addr-item-card.is-active-choice {

  box-shadow: 0 0 0 2px #3b82f6;

}



.addr-card-main-col {

  flex: 1;

}



.addr-card-header-row {

  display: flex;

  align-items: center;

  gap: 8px;

  margin-bottom: 5px;

}



.addr-default-badge {

  background-color: #e0f2fe;

  color: #0369a1;

  border: 1px solid #7dd3fc;

  border-radius: 4px;

  font-size: 0.72rem;

  font-weight: 700;

  padding: 2px 7px;

}



.addr-code-tag {

  font-size: 0.82rem;

  color: #94a3b8;

  font-weight: 600;

}



.addr-active-choice-badge {

  background-color: #dcfce7;

  color: #15803d;

  border: 1px solid #86efac;

  border-radius: 4px;

  font-size: 0.72rem;

  font-weight: 700;

  padding: 2px 7px;

}



.addr-card-address-text {

  font-size: 0.92rem;

  color: #334155;

  line-height: 1.45;

}



.addr-card-btn-actions {

  display: flex;

  align-items: center;

  gap: 6px;

  flex-shrink: 0;

}



.btn-text-act {

  background: none;

  border: none;

  font-size: 0.84rem;

  font-weight: 600;

  cursor: pointer;

  padding: 4px 8px;

  border-radius: 6px;

  transition: background 0.15s;

}



.btn-select-addr {

  background-color: #eff6ff;

  color: #2563eb;

}



.btn-select-addr:hover {

  background-color: #dbeafe;

}



.btn-set-default {

  color: #425b76;

}



.btn-set-default:hover {

  background-color: #f1f5f9;

}



.btn-edit-addr {

  color: #425b76;

}



.btn-edit-addr:hover {

  background-color: #f1f5f9;

}



.btn-del-addr {

  color: #dc2626;

}



.btn-del-addr:hover {

  background-color: #fee2e2;

}



/* ======================================================== */

/* MODAL XÁC NHẬN ĐƠN HÀNG (POPUP TRƯỚC KHI ĐẶT) */

/* ======================================================== */

/* ========================================================

   MODAL XÁC NHẬN THÔNG TIN ĐƠN HÀNG (CHUẨN FORM ẢNH 3)

   ======================================================== */

.client-confirm-order-backdrop {

  position: fixed;

  inset: 0;

  z-index: 999999;

  background-color: rgba(15, 23, 42, 0.65);

  backdrop-filter: blur(8px);

  -webkit-backdrop-filter: blur(8px);

  display: flex;

  align-items: center;

  justify-content: center;

  padding: 16px;

}



.client-confirm-order-card {

  width: 100%;

  max-width: 680px;

  max-height: 92vh;

  background: #ffffff;

  border-radius: 14px;

  border: 1px solid rgba(226, 232, 240, 0.9);

  box-shadow: 0 25px 65px -12px rgba(15, 23, 42, 0.35);

  display: flex;

  flex-direction: column;

  overflow: hidden;

  animation: modalScaleIn 0.25s cubic-bezier(0.16, 1, 0.3, 1);

}



.confirm-modal-header {

  display: flex;

  justify-content: space-between;

  align-items: center;

  padding: 16px 22px;

  border-bottom: 1px solid #edf2f7;

  background-color: #fafbfc;

}



.confirm-modal-title {

  font-size: 1.15rem;

  font-weight: 700;

  color: #0f172a;

  margin: 0;

}



.confirm-close-btn {

  background: none;

  border: none;

  font-size: 1.5rem;

  line-height: 1;

  color: #94a3b8;

  cursor: pointer;

  padding: 2px 6px;

  border-radius: 6px;

  transition: all 0.15s ease;

}



.confirm-close-btn:hover {

  background: #f1f5f9;

  color: #0f172a;

}



/* Custom Slim Scrollbars */

.custom-slim-scroll::-webkit-scrollbar {

  width: 6px;

  height: 6px;

}

.custom-slim-scroll::-webkit-scrollbar-track {

  background: transparent;

}

.custom-slim-scroll::-webkit-scrollbar-thumb {

  background: #cbd5e1;

  border-radius: 999px;

}

.custom-slim-scroll::-webkit-scrollbar-thumb:hover {

  background: #94a3b8;

}



.confirm-modal-body {

  padding: 18px 22px;

  overflow-y: auto;

  display: flex;

  flex-direction: column;

  gap: 14px;

  max-height: calc(90vh - 135px);

}



/* Khối 1: Thông tin khách hàng & Giao hàng */

.confirm-info-box {

  background: #f8fafc;

  border: 1px solid #e2e8f0;

  border-radius: 10px;

  padding: 14px 18px;

}



.confirm-meta-grid {

  display: grid;

  grid-template-columns: 1fr 1fr;

  gap: 12px 18px;

}



.confirm-meta-col {

  display: flex;

  flex-direction: column;

  gap: 2px;

}



.confirm-meta-col.full-row {

  grid-column: span 2;

}



.confirm-meta-col .c-lbl {

  font-size: 0.78rem;

  color: #64748b;

  font-weight: 600;

}



.confirm-meta-col .c-val {

  font-size: 0.92rem;

  color: #1e293b;

  word-break: break-word;

}



.confirm-meta-col .text-delivery {

  color: #0369a1;

  font-weight: 700;

}



.confirm-meta-col .text-primary-gold {

  color: #0f172a;

  font-weight: 700;

}



.confirm-meta-col .phone-text {

  font-weight: 700;

  color: #0f172a;

}



.confirm-meta-col .addr-text {

  font-weight: 500;

  color: #1e293b;

  line-height: 1.4;

}



.confirm-meta-col .font-italic {

  font-style: italic;

  color: #475569;

}



/* Khối 2: Bảng sản phẩm - Kéo xuống xem tất cả sản phẩm */

.confirm-items-table-wrap {

  border: 1px solid #e2e8f0;

  border-radius: 10px;

  max-height: 220px;

  overflow-y: auto;

  overflow-x: hidden;

  background: #ffffff;

  position: relative;

  scrollbar-width: thin;

  scrollbar-color: #cbd5e1 transparent;

}



.confirm-items-table-wrap::-webkit-scrollbar {

  width: 6px;

}



.confirm-items-table-wrap::-webkit-scrollbar-track {

  background: #f8fafc;

}



.confirm-items-table-wrap::-webkit-scrollbar-thumb {

  background: #cbd5e1;

  border-radius: 6px;

}



.confirm-items-table-wrap::-webkit-scrollbar-thumb:hover {

  background: #94a3b8;

}



.confirm-table {

  width: 100%;

  border-collapse: collapse;

  font-size: 0.88rem;

}



.confirm-table th {

  position: sticky;

  top: 0;

  z-index: 5;

  background: #f1f5f9;

  padding: 10px 14px;

  font-weight: 600;

  color: #475569;

  font-size: 0.82rem;

  border: none;

  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.05);

}



.confirm-table td {

  padding: 10px 14px;

  border-top: 1px solid #e2e8f0;

  color: #334155;

  vertical-align: middle;

}



.confirm-prod-cell {

  display: flex;

  align-items: center;

  gap: 12px;

}



.confirm-prod-thumb {

  width: 42px;

  height: 42px;

  object-fit: cover;

  border-radius: 6px;

  border: 1px solid #e2e8f0;

  background: #f8fafc;

  flex-shrink: 0;

}



.confirm-prod-info {

  flex: 1;

  min-width: 0;

}



.confirm-prod-title {

  font-weight: 600;

  color: #0f172a;

  font-size: 0.88rem;

  line-height: 1.35;

}



.confirm-prod-sub {

  font-size: 0.78rem;

  color: #64748b;

  margin-top: 2px;

}



/* Khối 3: Tóm tắt chi phí */

.confirm-cost-breakdown {

  display: flex;

  flex-direction: column;

  gap: 8px;

  background: #fafafa;

  padding: 14px 18px;

  border-radius: 10px;

  border: 1px solid #e5e7eb;

}



.cost-row {

  display: flex;

  justify-content: space-between;

  align-items: center;

  font-size: 0.88rem;

  color: #4b5563;

}



.cost-row.discount-row {
  color: #374151;
}

.cost-row.discount-row .campaign-tag-svg,
.cost-row.discount-row .voucher-tag-svg {
  color: #ef4444;
}

.text-discount {
  color: #ef4444 !important;
  font-weight: 700;
}



.cost-row.total-highlight {

  border-top: 1.5px dashed #cbd5e1;

  padding-top: 10px;

  margin-top: 4px;

  font-size: 1rem;

  color: #0f172a;

}



.cost-row .total-label {

  font-size: 1rem;

  font-weight: 700;

  color: #0f172a;

}



.total-big-val {

  font-size: 1.3rem;

  font-weight: 800;

  color: #b45309;

}



/* Footer Modal */

.confirm-modal-footer {

  display: flex;

  justify-content: flex-end;

  align-items: center;

  gap: 12px;

  padding: 14px 22px;

  border-top: 1px solid #edf2f7;

  background-color: #fafbfc;

}



.btn-confirm-cancel {

  height: 40px;

  padding: 0 20px;

  border-radius: 8px;

  border: 1px solid #cbd5e1;

  background-color: #ffffff;

  color: #475569;

  font-size: 0.88rem;

  font-weight: 600;

  cursor: pointer;

  transition: all 0.2s ease;

}



.btn-confirm-cancel:hover:not(:disabled) {

  background-color: #f1f5f9;

  color: #0f172a;

  border-color: #94a3b8;

}



.btn-confirm-submit {

  height: 40px;

  padding: 0 24px;

  border-radius: 8px;

  border: none;

  background: #c27836;

  color: #ffffff;

  font-size: 0.9rem;

  font-weight: 700;

  cursor: pointer;

  transition: all 0.2s ease;

  box-shadow: 0 3px 10px rgba(194, 120, 54, 0.3);

}



.btn-confirm-submit:hover:not(:disabled) {

  background: #b56e2e;

  transform: translateY(-1px);

  box-shadow: 0 5px 14px rgba(194, 120, 54, 0.4);

}



.btn-confirm-submit:active:not(:disabled) {

  transform: translateY(0);

}



.btn-confirm-submit:disabled,

.btn-confirm-cancel:disabled {

  opacity: 0.55;

  cursor: not-allowed;

  transform: none;

  box-shadow: none;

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





.row-discontinued {

  background-color: #f8fafc !important;

  opacity: 0.72;

}



.badge-discontinued-tag {

  display: inline-block;

  background-color: #fee2e2;

  color: #dc2626;

  font-size: 11px;

  font-weight: 700;

  padding: 2px 8px;

  border-radius: 4px;

  border: 1px solid #fecaca;

  margin-top: 4px;

  width: fit-content;

}




/* CLIENT QR DEMO: MOMO */
.client-qr-modal-backdrop{position:fixed;inset:0;z-index:10020;background:rgba(15,23,42,.72);display:flex;align-items:center;justify-content:center;padding:20px;backdrop-filter:blur(5px)}.client-qr-modal{width:min(860px,96vw);background:#fff;border-radius:20px;overflow:hidden;box-shadow:0 28px 80px rgba(0,0,0,.35)}.client-qr-header{display:flex;align-items:center;padding:16px 20px;background:linear-gradient(135deg,#211827,#3a1830);color:#fff}.client-qr-header>div{display:flex;align-items:center;gap:12px}.momo-client-badge{background:linear-gradient(145deg,#a50064,#d10a7b);border-radius:9px;padding:8px 11px;font-weight:900;box-shadow:0 6px 14px rgba(165,0,100,.28)}.client-qr-content{display:grid;grid-template-columns:350px 1fr;gap:22px;padding:24px}.client-qr-left{display:flex;flex-direction:column;align-items:center;text-align:center;border:1px solid #eadde6;border-radius:16px;padding:17px;background:#fffafd}.client-qr-left img{display:block;width:100%;aspect-ratio:1;object-fit:contain;image-rendering:pixelated}.client-qr-left strong{margin-top:9px}.client-qr-left span{font-size:12px;color:#718096;margin-top:4px}.client-qr-right{display:flex;flex-direction:column;gap:13px}.client-waiting{padding:11px;border:1px solid #f5cf83;background:#fff8e8;color:#a45b05;border-radius:10px;font-weight:700;font-size:13px}.client-waiting i{display:inline-block;width:9px;height:9px;border-radius:50%;background:#f59e0b;margin-right:6px;animation:pulse 1s infinite}.client-payment-info{border:1px solid #e8dce4;border-radius:13px;padding:4px 14px}.client-payment-info div{display:flex;align-items:center;justify-content:space-between;gap:15px;padding:12px 0;border-bottom:1px dashed #e4d9e0}.client-payment-info div:last-child{border:0}.client-payment-info span{color:#718096}.client-payment-info strong{text-align:right}.momo-account-number{font-family:ui-monospace,SFMono-Regular,Menlo,monospace;letter-spacing:.5px;color:#7f1d58}.momo-money{color:#a50064;font-size:20px}.client-qr-right p{margin:0;padding:12px;background:#fff1f7;color:#8c185f;border-radius:10px;line-height:1.5;font-size:13px}.momo-open-payment{display:block;text-align:center;border:1px solid #a50064;border-radius:10px;padding:10px;color:#a50064;background:#fff;text-decoration:none;font-weight:800}.client-close-payment{margin-top:auto;border:0;border-radius:11px;padding:14px;background:linear-gradient(135deg,#a50064,#c60073);color:#fff;font-weight:800;cursor:pointer;box-shadow:0 9px 22px rgba(165,0,100,.2)}.vietqr-img-tag{image-rendering:pixelated}@media(max-width:700px){.client-qr-modal-backdrop{align-items:flex-start;padding:10px}.client-qr-modal{width:100%;max-height:calc(100vh - 20px);overflow:auto;border-radius:16px}.client-qr-header{position:sticky;top:0;z-index:2;padding:14px 16px}.client-qr-content{grid-template-columns:1fr;gap:14px;padding:14px}.client-qr-left{padding:12px}.client-qr-left img{width:min(260px,78vw)}.client-payment-info div{padding:10px 0;font-size:13px}.client-close-payment{position:sticky;bottom:8px;width:100%;min-height:50px}}
.momo-client-modal{width:min(980px,96vw)}.momo-client-modal .client-qr-content{grid-template-columns:420px 1fr}.momo-copy-value{display:flex;align-items:center;justify-content:flex-end;gap:8px}.momo-copy-value button{border:1px solid #e7bfd5;border-radius:7px;padding:5px 8px;color:#a50064;background:#fff5fa;font-size:11px;font-weight:800;cursor:pointer;white-space:nowrap}.momo-copy-value button:hover{background:#fce7f3}@media(max-width:700px){.momo-client-modal .client-qr-content{grid-template-columns:1fr}.momo-copy-value{flex-wrap:wrap}.momo-copy-value button{padding:4px 7px}}
.momo-countdown{display:flex;align-items:center;justify-content:space-between;gap:14px;padding:11px 14px;border:1px solid #e7bfd5;border-radius:11px;background:#fff5fa;color:#7f1d58}.momo-countdown span{font-size:13px;font-weight:700}.momo-countdown strong{font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:23px;letter-spacing:1px;color:#a50064}.momo-countdown.expired{border-color:#fecaca;background:#fff1f2;color:#b91c1c}.momo-countdown.expired strong{color:#b91c1c}.client-waiting.expired{border-color:#fecaca;background:#fff1f2;color:#b91c1c}.client-waiting.expired i{background:#ef4444}.momo-modal-actions{display:grid;grid-template-columns:1fr auto;gap:10px;margin-top:auto}.momo-modal-actions button{min-height:45px;border-radius:10px;padding:0 18px;font-weight:800;cursor:pointer}.momo-view-order{border:0;background:linear-gradient(135deg,#a50064,#c60073);color:#fff;box-shadow:0 8px 18px rgba(165,0,100,.18)}.momo-dismiss{border:1px solid #d8dee8;background:#fff;color:#475569}@media(max-width:700px){.momo-modal-actions{grid-template-columns:1fr 1fr;position:sticky;bottom:6px;padding-top:5px;background:#fff}.momo-modal-actions button{padding:0 10px}.momo-countdown strong{font-size:20px}}

/* VIETQR CARD & MODAL STYLES */
.choice-icon-wrap.vietqr-badge-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 48px;
  height: 34px;
  background: #e11d48;
  border-radius: 6px;
}

.vietqr-mini-brand {
  color: #ffffff;
  font-weight: 900;
  font-size: 0.82rem;
  letter-spacing: 0.5px;
}

.title-with-pill {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.pay-rec-badge {
  font-size: 0.72rem;
  font-weight: 700;
  color: #e11d48;
  background: #ffe4e6;
  border: 1px solid #fecdd3;
  padding: 1px 6px;
  border-radius: 999px;
}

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

/* THUMBNAIL DISCOUNT TAG & CAMPAIGN CHIP */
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

.badge-campaign-chip {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  background: #fef2f2;
  color: #dc2626;
  border: 1px solid #fecaca;
  font-size: 11px;
  font-weight: 600;
  padding: 1px 6px;
  border-radius: 4px;
}

.c-prod-campaign {
  font-size: 11px;
  color: #dc2626;
  font-weight: 600;
  margin-top: 2px;
}


.campaign-tag-svg,
.discount-badge-svg {
  display: inline-block;
  vertical-align: -1.5px;
  flex-shrink: 0;
}

.confirm-prod-tags {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-top: 4px;
}
.confirm-price-main {
  font-weight: 600;
  color: #1e293b;
}
.confirm-price-old {
  font-size: 11px;
  color: #94a3b8;
  text-decoration: line-through;
  margin-top: 2px;
}
.text-campaign-discount {
  color: #ef4444 !important;
  font-weight: 700;
}
.inline-flex-label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.campaign-tag-svg,
.voucher-tag-svg {
  display: inline-block;
  vertical-align: -1px;
  flex-shrink: 0;
}

.cart-voucher-warning-card { width: min(700px, calc(100vw - 28px)); background: #fff; border-radius: 16px; overflow: hidden; box-shadow: 0 24px 70px rgba(15,23,42,.3); }
.cart-voucher-warning-head { display: flex; justify-content: space-between; gap: 16px; padding: 19px 22px; background: #fffbeb; border-bottom: 1px solid #f5d68a; }
.cart-voucher-warning-head h3 { margin: 0; color: #b45309; font-size: 18px; }
.cart-voucher-warning-head p { margin: 5px 0 0; color: #92400e; font-size: 13px; }
.cart-voucher-warning-body { padding: 20px 22px; }
.cart-voucher-notice { padding: 11px 13px; border: 1px solid #fde68a; background: #fffaf0; color: #92400e; border-radius: 9px; font-size: 13px; }
.cart-voucher-compare { display: grid; grid-template-columns: 1fr 34px 1fr; align-items: center; gap: 10px; margin-top: 15px; }
.cart-voucher-box { min-height: 130px; display: flex; flex-direction: column; gap: 7px; padding: 14px; border: 1px solid #e2e8f0; border-radius: 11px; }
.cart-voucher-box.old { background: #f8fafc; color: #64748b; }
.cart-voucher-box.fresh { background: #f0fdf4; border-color: #86efac; color: #166534; }
.cart-voucher-box > span { font-size: 11px; font-weight: 800; text-transform: uppercase; }
.cart-voucher-box > strong { font-size: 16px; }
.cart-voucher-box > b { margin-top: auto; font-size: 17px; }
.cart-voucher-box .no-voucher { color: #b91c1c; }
.cart-voucher-arrow { color: #d97706; text-align: center; font-size: 23px; font-weight: 800; }
.cart-voucher-diff { display: flex; justify-content: space-between; padding: 11px 14px; margin-top: 13px; background: #f8fafc; border-radius: 9px; }
.cart-voucher-diff strong { color: #15803d; }
.cart-voucher-warning-actions { display: flex; justify-content: flex-end; gap: 10px; padding: 15px 22px 20px; border-top: 1px solid #f1f5f9; }
.btn-warning-stay, .btn-warning-apply { padding: 10px 17px; border-radius: 9px; font-weight: 700; cursor: pointer; }
.btn-warning-stay { background: #fff; color: #64748b; border: 1px solid #cbd5e1; }
.btn-warning-apply { background: #b45309; color: #fff; border: 1px solid #b45309; }
.price-change-list { display: flex; flex-direction: column; gap: 8px; margin-top: 14px; max-height: 220px; overflow-y: auto; }
.price-change-item-row { display: flex; justify-content: space-between; align-items: center; gap: 12px; padding: 10px 12px; border: 1px solid #e2e8f0; border-radius: 9px; background: #f8fafc; }
.pc-item-info { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.pc-item-info strong { font-size: 13.5px; color: #0f172a; }
.pc-item-info span { font-size: 12px; color: #64748b; }
.pc-item-prices { display: flex; align-items: center; gap: 6px; white-space: nowrap; flex-shrink: 0; }
.pc-old-price { font-size: 12.5px; color: #94a3b8; text-decoration: line-through; }
.pc-arrow { color: #d97706; font-weight: 800; }
.pc-new-price { font-size: 14px; color: #dc2626; }
@media (max-width: 600px) { .cart-voucher-compare { grid-template-columns: 1fr; } .cart-voucher-arrow { transform: rotate(90deg); } .cart-voucher-warning-actions { flex-direction: column-reverse; } }

/* Card mobile kiểu sàn thương mại điện tử: không ép bảng desktop vào màn nhỏ. */
@media (max-width: 768px) {
  .page-hero-banner {
    padding: 24px 0 22px;
  }

  .hero-title {
    font-size: 23px;
  }

  .page-body-container {
    margin-top: 14px;
  }

  .cart-step-layout,
  .checkout-split-grid {
    grid-template-columns: minmax(0, 1fr) !important;
    gap: 14px;
  }

  .cart-step-table-card,
  .cart-step-summary-card,
  .section-card-panel,
  .summary-section-box {
    min-width: 0;
    border-radius: 12px;
  }

  .cart-item-table-row {
    display: grid;
    grid-template-columns: minmax(0, 1fr) !important;
    gap: 8px;
    margin: 10px;
    padding: 14px;
    border: 1px solid #e2e8f0;
    border-radius: 12px;
    background: #fff;
  }

  .col-cell {
    min-width: 0;
  }

  .col-cell.col-product {
    align-items: flex-start;
  }

  .prod-thumb-container,
  .prod-table-pic {
    width: 76px !important;
    height: 92px !important;
    flex: 0 0 76px;
  }

  .prod-table-pic {
    object-fit: contain;
  }

  .prod-table-details,
  .prod-table-name {
    min-width: 0;
    word-break: normal;
    overflow-wrap: break-word;
  }

  .col-cell.col-price,
  .col-cell.col-discount,
  .col-cell.col-qty,
  .col-cell.col-total {
    min-height: 30px;
    padding-top: 7px;
    border-top: 1px dashed #edf2f7;
  }

  .col-cell.col-total {
    font-size: 15px;
  }

  .table-footer-row {
    flex-wrap: wrap;
    gap: 10px;
    padding: 14px;
  }

  .cart-step-summary-card {
    position: static !important;
  }

  .form-grid-2,
  .addr-form-grid-2,
  .confirm-meta-grid,
  .vietqr-body-grid {
    grid-template-columns: minmax(0, 1fr) !important;
  }

  .client-confirm-order-card,
  .client-addr-modal-card,
  .vietqr-modal-card,
  .vnpay-waiting-modal-card {
    width: calc(100vw - 20px) !important;
    max-height: calc(100dvh - 20px) !important;
    overflow-y: auto;
  }

  .confirm-items-table-wrap {
    overflow-x: auto;
  }

  .checkout-step-container {
    padding-bottom: 78px;
  }

  .checkout-flow-breadcrumbs {
    overflow-x: auto;
    justify-content: flex-start;
    scrollbar-width: none;
    white-space: nowrap;
  }

  .checkout-flow-breadcrumbs::-webkit-scrollbar {
    display: none;
  }

  .section-card-panel,
  .summary-section-box {
    padding: 16px 14px;
    box-shadow: none;
  }

  .payment-choice-card {
    padding: 12px;
    gap: 10px;
  }

  .cart-items-list-scroll .cart-item-row {
    display: grid;
    grid-template-columns: 68px minmax(0, 1fr);
    gap: 10px;
    align-items: start;
    padding: 12px 0;
  }

  .cart-items-list-scroll .item-thumb-box {
    width: 68px;
    height: 82px;
  }

  .cart-items-list-scroll .item-thumb-box img {
    width: 100%;
    height: 100%;
    object-fit: contain;
  }

  .cart-items-list-scroll .item-details-col,
  .cart-items-list-scroll .item-product-name {
    min-width: 0;
  }

  .cart-items-list-scroll .item-product-name {
    display: -webkit-box;
    -webkit-line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
    line-height: 1.4;
  }

  .cart-items-list-scroll .item-qty-price-row {
    align-items: flex-end;
    gap: 8px;
    flex-wrap: wrap;
  }

  .final-totals-box {
    margin-bottom: 0;
  }

  .final-totals-box .grand-total-line {
    position: fixed;
    z-index: 1001;
    left: 0;
    bottom: 0;
    width: 47%;
    height: 68px;
    margin: 0;
    padding: 8px 8px 8px 12px;
    background: #fff;
    border-top: 1px solid #e2e8f0;
    display: flex;
    flex-direction: column;
    justify-content: center;
    align-items: flex-end;
    gap: 2px;
  }

  .final-totals-box .grand-label {
    font-size: 10px;
    color: #64748b;
  }

  .final-totals-box .grand-value {
    font-size: clamp(16px, 4.6vw, 20px);
    white-space: nowrap;
  }

  .final-totals-box .btn-place-order-main {
    position: fixed;
    z-index: 1001;
    right: 0;
    bottom: 0;
    width: 53%;
    height: 68px;
    padding: 0 12px;
    border-radius: 0;
    box-shadow: none;
  }

  .payment-methods-stack { gap: 9px; }

  .payment-choice-card {
    display: grid !important;
    grid-template-columns: 20px 42px minmax(0, 1fr);
    align-items: start !important;
    gap: 10px !important;
    padding: 12px !important;
    border-radius: 10px !important;
    min-height: 0;
  }

  .payment-choice-card.active {
    border-color: #ee4d2d !important;
    background: #fff8f6 !important;
    box-shadow: inset 3px 0 0 #ee4d2d !important;
  }

  .choice-radio-wrap {
    display: flex;
    justify-content: center;
    padding-top: 10px;
  }

  .choice-radio-wrap input {
    width: 17px;
    height: 17px;
    margin: 0;
    accent-color: #ee4d2d;
  }

  .choice-icon-wrap {
    width: 42px !important;
    height: 42px !important;
    min-width: 42px;
    justify-content: center;
    overflow: hidden;
    border-radius: 8px !important;
    background: #f8fafc;
  }

  .cod-truck-logo-img,
  .vnpay-logo-img {
    max-width: 34px;
    max-height: 24px;
    object-fit: contain;
  }

  .choice-info-wrap {
    min-width: 0;
    gap: 4px;
    text-align: left !important;
  }

  .title-with-pill {
    display: flex;
    align-items: center;
    justify-content: flex-start;
    flex-wrap: wrap;
    gap: 5px;
  }

  .choice-title {
    display: block;
    font-size: 13px !important;
    line-height: 1.35;
    text-align: left !important;
  }

  .choice-desc {
    display: -webkit-box;
    -webkit-line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
    font-size: 11px !important;
    line-height: 1.4;
    text-align: left !important;
  }

  .pay-rec-badge {
    font-size: 9px !important;
    padding: 2px 6px !important;
  }

  .final-totals-box .grand-total-line {
    width: 56%;
    height: 62px;
    padding: 7px 10px 7px 14px;
    align-items: flex-start;
    border-top: 1px solid #e5e7eb;
    box-shadow: 0 -4px 14px rgba(15, 23, 42, 0.08);
  }

  .final-totals-box .grand-value {
    color: #ee4d2d !important;
    font-size: clamp(17px, 5vw, 21px);
  }

  .final-totals-box .btn-place-order-main {
    width: 44%;
    height: 62px;
    background: #ee4d2d !important;
    color: #fff !important;
    font-size: 15px;
  }

  .final-totals-box .btn-place-order-main:disabled {
    background: #f6a38e !important;
  }
}

</style>

<style scoped>
/* VietQR client đồng bộ giao diện thanh toán tại quầy */
.vietqr-modal-backdrop{padding:18px;background:rgba(15,23,42,.68);backdrop-filter:blur(3px)}
.vietqr-modal-card{width:min(1080px,97vw);max-width:none;max-height:96vh;border-radius:18px;background:#f8fafc;border:1px solid #cbd5e1;box-shadow:0 28px 80px rgba(0,0,0,.38)}
.vietqr-header{position:relative;display:flex;align-items:center;padding:20px 26px 16px;background:#f8fafc;color:#17324d;border-bottom:1px solid #dce4ec}
.vietqr-header-left{display:flex;flex-direction:column;align-items:flex-start;gap:4px}
.vietqr-header-title{font-size:22px;font-weight:850;color:#07549a}
.vietqr-header-left small{font-size:13px;color:#718198}
.vietqr-order-pill{margin-left:auto;margin-right:44px;padding:8px 13px;border-radius:9px;background:#e7edf4;color:#24364b;font-size:12px;font-weight:800;white-space:nowrap}
.vietqr-close-x{position:absolute;right:18px;top:14px;color:#64748b;font-size:28px}
.vietqr-body-grid{grid-template-columns:470px 1fr;gap:24px;padding:22px}
.vietqr-left-col{gap:10px;background:#fff;border:1px solid #ccd8e5;border-radius:15px;padding:14px}
.vietqr-frame-box{width:100%;padding:0;border:0;border-radius:9px;box-shadow:none;overflow:hidden}
.vietqr-img-tag{width:100%;max-width:none;aspect-ratio:1;object-fit:contain}
.vietqr-scan-guide{width:100%;display:flex;flex-direction:column;align-items:center;gap:3px;padding:8px;border:0;background:#fff;color:#52647a;text-align:center;font-size:12px}
.vietqr-scan-guide strong,.vietqr-scan-guide b{color:#17324d}
.vietqr-right-col{gap:12px}
.vietqr-status-bar{padding:11px 13px;border-radius:10px;font-size:13px}
.vietqr-status-bar.expired{background:#fff1f2;border-color:#fecdd3;color:#be123c}
.vietqr-status-bar.expired .pulse-indicator{background:#e11d48;animation:none;box-shadow:none}
.vietqr-status-bar .status-text{flex:1}
.vietqr-countdown{min-width:54px;text-align:right;font-variant-numeric:tabular-nums;font-size:15px;color:inherit}
.vietqr-details-table,.vietqr-client-summary{background:#fff;border:1px solid #d8e1ea;border-radius:13px;padding:6px 15px}
.vietqr-details-table{gap:0}
.vietqr-detail-row,.vietqr-client-summary>div{display:flex;align-items:center;justify-content:space-between;gap:18px;padding:11px 0;border-bottom:1px dashed #d6dee7;font-size:13px}
.vietqr-detail-row:last-child,.vietqr-client-summary>div:last-child{border-bottom:0}
.highlight-amount-row .price-val{font-size:20px}
.vietqr-client-summary span{color:#718096}.vietqr-client-summary strong{text-align:right;color:#24364b}.vietqr-client-summary>div:last-child strong{color:#dc2626}
.vietqr-warning-note{margin-top:auto;padding:13px;background:#fff5d9;border-left:4px solid #f5a623;border-radius:7px;color:#9a5b08;font-size:12px;line-height:1.5}
.vietqr-action-buttons{display:grid;grid-template-columns:1fr 1fr;gap:10px;margin-top:0}
.btn-view-order-later,.btn-dismiss-vietqr{min-height:42px;border-radius:8px;font-weight:750;cursor:pointer}
.btn-view-order-later{background:#0756a5;border:1px solid #0756a5;color:#fff}
.btn-dismiss-vietqr{background:#fff;border:1px solid #cbd5e1;color:#475569}
.btn-view-order-later:hover{background:#064887}
.btn-dismiss-vietqr:hover{background:#f1f5f9}
@media(max-width:820px){.vietqr-modal-card{max-height:94vh;overflow:auto}.vietqr-body-grid{grid-template-columns:1fr}.vietqr-left-col{width:min(470px,100%);margin:auto}.vietqr-order-pill{display:none}}
.shipping-label-with-ghn{display:inline-flex;align-items:center;gap:6px;flex-wrap:nowrap}
</style>

