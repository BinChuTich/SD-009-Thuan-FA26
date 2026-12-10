<script setup>

import { ref, computed, onMounted, onUnmounted, watch } from 'vue'

import { useRoute, useRouter } from 'vue-router'

import api from '@/api'

import { formatCurrency } from '@/utils/dinhDang.js'

import { addToCart, setCheckoutItems, cartItems, cartCount, saveCart, NEUTRAL_PRODUCT_PLACEHOLDER, resolveProductImageUrl } from '@/utils/luuTruGioHang.js'

import { getProductById, MOCK_PRODUCTS_CATALOG, getProductSalesMap, getVariantSalesMap, attachSalesCountToProducts, getMergedProducts } from '@/utils/danhMucSanPham.js'

import ThuVienHinhAnh from '@/components/ChiTietSanPham/ThuVienHinhAnh.vue'

import ThongTinMoTa from '@/components/ChiTietSanPham/ThongTinMoTa.vue'

import SanPhamLienQuan from '@/components/ChiTietSanPham/SanPhamLienQuan.vue'
import { showAppToast } from '@/utils/thongBaoDialog.js'



const route = useRoute()

const router = useRouter()



const loading = ref(true)

const product = ref(null)

const variants = ref([])

const relatedProducts = ref([])



// Lựa chọn biến thể

const selectedColorId = ref(null)

const selectedSizeId = ref(null)

const quantity = ref(1)

const activeImgIndex = ref(0)

const allImages = ref([])
const colorImageIndexMap = ref(new Map())



// Toast notification

const toastMessage = ref('')

const showToast = ref(false)

const showAddedModal = ref(false)



const triggerToast = (msg) => {
  showAppToast(msg, 'warning')

}



const loadProductData = async (id, { silent = false } = {}) => {

  if (!silent) {

    loading.value = true

  }

  try {

    let prodData = null

    let varData = []

    try {

      const [resProd, resVar] = await Promise.all([

        api.get(`/api/san-pham/${id}`, { params: { _ts: Date.now() } }),

        api.get(`/api/chi-tiet-san-pham/by-san-pham/${id}`, { params: { _ts: Date.now() } })

      ])

      prodData = resProd.data

      varData = resVar.data || []

    } catch (e) {

      console.warn('Lỗi tải sản phẩm từ API:', e)

    }



    if (!prodData) {

      prodData = getProductById(id)

      if (prodData && prodData.variants) {

        varData = prodData.variants

      }

    }



    try {

      const [salesMap, variantSalesMap] = await Promise.all([
        getProductSalesMap(true),
        getVariantSalesMap(true)
      ])

      if (prodData && prodData.id) {

        const prodSold = Number(salesMap[prodData.id] ?? salesMap[String(prodData.id)] ?? 0)

        prodData.daBan = prodSold

        prodData.soLuongDaBan = prodSold

      }

      if (Array.isArray(varData)) {

        varData.forEach(v => {

          if (v && v.id != null) {

            v.daBan = Number(variantSalesMap[v.id] ?? variantSalesMap[String(v.id)] ?? 0)

          }

        })

      }

    } catch (e) {}



    product.value = prodData

    variants.value = varData



    try {

      const [resProdMap, resVarMap] = await Promise.allSettled([api.get('/api/dot-giam-gia/active-products-map'), api.get('/api/dot-giam-gia/active-variants-map')])

      const activeProdMap = (resProdMap.status === 'fulfilled' && resProdMap.value?.data) ? resProdMap.value.data : {}

      const activeVarMap = (resVarMap.status === 'fulfilled' && resVarMap.value?.data) ? resVarMap.value.data : {}

      const dot = activeProdMap[id] || activeProdMap[Number(id)] || activeProdMap[String(id)]

      if (dot && prodData) {

        prodData.coGiamGia = true

        prodData.tenDotGiamGia = dot.tenDotGiamGia || prodData.tenDotGiamGia

        prodData.phanTramGiam = dot.phanTramGiam != null ? dot.phanTramGiam : prodData.phanTramGiam

        prodData.ngayKetThucDotGiamGia = dot.ngayKetThuc || prodData.ngayKetThucDotGiamGia

        if (prodData.minGia && (!prodData.minGiaSauGiam || prodData.minGiaSauGiam >= prodData.minGia)) {

          prodData.minGiaSauGiam = Math.round(prodData.minGia * (100 - (prodData.phanTramGiam || 0)) / 100)

        }

      }

      if (Array.isArray(varData)) {

        varData.forEach(v => {

          const vDiscount = activeVarMap[v.id] || activeVarMap[Number(v.id)] || activeVarMap[String(v.id)]

          const basePrice = Number(v.giaBan || v.gia || 0)

          if (vDiscount && (vDiscount.giaSauGiam != null || vDiscount.phanTramGiam || vDiscount.giaTriGiam)) {

            v.coGiamGia = true

            if (vDiscount.giaSauGiam != null) {

              v.giaSauGiam = Number(vDiscount.giaSauGiam)

            } else if (vDiscount.loaiGiamGia === 2 && vDiscount.giaTriGiam) {

              v.giaSauGiam = Math.max(0, basePrice - Number(vDiscount.giaTriGiam))

            } else {

              v.giaSauGiam = Math.round(basePrice * (100 - Number(vDiscount.phanTramGiam || 0)) / 100)

            }

            v.phanTramGiam = (basePrice > 0 && v.giaSauGiam < basePrice) ? Math.round((basePrice - v.giaSauGiam) / basePrice * 100) : Number(vDiscount.phanTramGiam || 0)

            v.tenDotGiamGia = vDiscount.tenDotGiamGia || (prodData?.tenDotGiamGia || '')

          } else if (v.coGiamGia && v.giaSauGiam && Number(v.giaSauGiam) < basePrice) {

            v.coGiamGia = true

          } else {

            v.coGiamGia = false

            v.phanTramGiam = 0

            v.giaSauGiam = basePrice

            v.tenDotGiamGia = ''

          }

        })

      }

      product.value = prodData

      variants.value = varData

      // Đồng bộ lại tồn kho và trạng thái ngừng kinh doanh cho các biến thể của sản phẩm này đang có trong giỏ hàng
      if (Array.isArray(varData) && varData.length > 0 && Array.isArray(cartItems.value) && cartItems.value.length > 0) {
        let cartSynced = false
        const prodStopped = prodData && prodData.trangThai != null && Number(prodData.trangThai) === 0
        varData.forEach(v => {
          const cartItem = cartItems.value.find(c => String(c.variantId) === String(v.id))
          if (cartItem) {
            const freshStock = Number(v.soLuongTon != null ? v.soLuongTon : (v.soLuong != null ? v.soLuong : 0))
            const varStopped = v.trangThai != null && Number(v.trangThai) === 0
            const stopped = prodStopped || varStopped
            if (cartItem.maxStock !== freshStock) {
              cartItem.maxStock = freshStock
              cartSynced = true
            }
            if (Boolean(cartItem.isDiscontinued) !== stopped) {
              cartItem.isDiscontinued = stopped
              cartSynced = true
            }
            if (freshStock > 0 && cartItem.quantity > freshStock) {
              cartItem.quantity = freshStock
              cartSynced = true
            }
          }
        })
        if (cartSynced) saveCart()
      }

      if (campaignTimer) clearInterval(campaignTimer)

      updateCampaignTimer()

      if (true) {

        campaignTimer = setInterval(updateCampaignTimer, 1000)

      }

      /* old discount

        const dot = resActive.data[id]

        if (prodData) {

          prodData.coGiamGia = true

          prodData.tenDotGiamGia = dot.tenDotGiamGia

          prodData.phanTramGiam = dot.phanTramGiam

          prodData.ngayKetThucDotGiamGia = dot.ngayKetThuc

        }

      }

      */

    } catch (e) {}



    // Chuẩn bị ảnh: CHỈ LẤY ĐÚNG 1 ẢNH CHO MỖI MÀU SẮC (Không lấy ảnh size)
    const colorMap = new Map() // idMauSac -> url

    // 1. Quét từ hinhAnhs nếu admin đã gán theo cú pháp 'idMauSac|url'
    if (Array.isArray(prodData?.hinhAnhs)) {
      prodData.hinhAnhs.forEach(item => {
        if (typeof item === 'string' && item.includes('|')) {
          const parts = item.split('|', 2)
          const cId = Number(parts[0]) || parts[0]
          const url = parts[1].trim()
          if (cId && url && !colorMap.has(cId)) {
            colorMap.set(cId, url)
          }
        }
      })
    }

    // 2. Với các màu chưa có ảnh từ hinhAnhs, lấy biến thể đầu tiên của màu đó có ảnh đại diện
    if (Array.isArray(varData)) {
      varData.forEach(v => {
        if (v.idMauSac && v.anhDaiDien && !colorMap.has(v.idMauSac)) {
          colorMap.set(v.idMauSac, v.anhDaiDien)
        }
      })
    }

    // 3. Gallery chỉ lấy ảnh hiện tại của biến thể theo màu.
    // Không trộn anhDaiDien/hinhAnhs cũ của sản phẩm vì chúng có thể là ảnh trước khi cập nhật.
    const imgs = []
    const colorToImgIndex = new Map()

    const addImage = (rawUrl) => {
      if (!rawUrl) return -1
      const cleanUrl = String(rawUrl).includes('|') ? String(rawUrl).split('|', 2)[1].trim() : String(rawUrl).trim()
      if (!cleanUrl) return -1
      let idx = imgs.indexOf(cleanUrl)
      if (idx === -1) {
        imgs.push(cleanUrl)
        idx = imgs.length - 1
      }
      return idx
    }

    const distinctColorIds = []
    if (Array.isArray(varData)) {
      varData.forEach(v => {
        if (v.idMauSac && !distinctColorIds.includes(v.idMauSac)) {
          distinctColorIds.push(v.idMauSac)
        }
      })
    }

    distinctColorIds.forEach(cId => {
      const variantForColor = Array.isArray(varData)
        ? varData.find(v => v.idMauSac === cId && Number(v.trangThai ?? 1) === 1 && v.anhDaiDien)
        : null
      const imgUrl = variantForColor?.anhDaiDien || colorMap.get(cId)
      if (imgUrl) {
        const idx = addImage(imgUrl)
        if (idx >= 0) colorToImgIndex.set(cId, idx)
      }
    })

    // Chỉ fallback ảnh sản phẩm khi dữ liệu thực sự không có bất kỳ ảnh biến thể/màu nào.
    if (imgs.length === 0) {
      if (prodData?.anhDaiDien) imgs.push(prodData.anhDaiDien)
      else imgs.push(NEUTRAL_PRODUCT_PLACEHOLDER)
    }

    allImages.value = imgs
    colorImageIndexMap.value = colorToImgIndex
    if (!silent) {
      activeImgIndex.value = 0
    }



    // Mặc định chọn biến thể: Khi silent refresh, giữ nguyên màu/size hiện tại để không làm mất trạng thái biến thể đang xem
    if (varData.length > 0) {
      const keepCurrentSelection = silent
        && selectedColorId.value != null
        && selectedSizeId.value != null
        && varData.some(v => v.idMauSac === selectedColorId.value && v.idKichCo === selectedSizeId.value)

      if (!keepCurrentSelection) {
        const activeVars = varData.filter(v => Number(v.trangThai ?? 1) === 1)
        const targetColorParam = route.query.color || route.query.mauSac
        let chosenVar = null

        if (targetColorParam) {
          const normalizedTarget = String(targetColorParam).trim().toLowerCase()
          const varsForColor = activeVars.filter(v => {
            const cName = (v.tenMauSac || v.mauSac || '').toLowerCase()
            return cName.includes(normalizedTarget) || normalizedTarget.includes(cName)
          })
          if (varsForColor.length > 0) {
            chosenVar = varsForColor.find(v => (v.soLuongTon || v.soLuong || 0) > 0) || varsForColor[0]
          }
        }

        if (!chosenVar) {
          chosenVar = activeVars.find(v => (v.soLuongTon || v.soLuong || 0) > 0) || activeVars[0] || varData[0]
        }

        selectedColorId.value = chosenVar.idMauSac
        selectedSizeId.value = chosenVar.idKichCo

        if (colorToImgIndex.has(chosenVar.idMauSac)) {
          activeImgIndex.value = colorToImgIndex.get(chosenVar.idMauSac)
        } else if (chosenVar.anhDaiDien) {
          const foundIdx = allImages.value.indexOf(chosenVar.anhDaiDien)
          if (foundIdx !== -1) activeImgIndex.value = foundIdx
        }
      }
    }



    // Tải sản phẩm liên quan

    try {

      const resRelated = await api.get('/api/san-pham', {

        params: { page: 0, size: 6, trangThai: 1, conHang: true, _ts: Date.now() }

      })

      const relatedList = resRelated.data?.content || (Array.isArray(resRelated.data) ? resRelated.data : [])

      relatedProducts.value = getMergedProducts(relatedList).filter(p => p.id != id)

      try { await attachSalesCountToProducts(relatedProducts.value) } catch (e) {}

    } catch (e) {

      relatedProducts.value = MOCK_PRODUCTS_CATALOG.filter(p => p.id != id).slice(0, 4)

    }

  } catch (err) {

    console.error('Lỗi khởi tạo chi tiết sản phẩm:', err)

  } finally {

    loading.value = false

  }

}



// Biến thể hiện tại

const currentVariant = computed(() => {

  if (!variants.value.length) return null

  return variants.value.find(

      v => v.idMauSac === selectedColorId.value && v.idKichCo === selectedSizeId.value

  ) || null

})



// Trạng thái ngừng kinh doanh

const isProductDiscontinued = computed(() => {

  return product.value && product.value.trangThai != null && Number(product.value.trangThai) === 0

})

const totalAvailableStock = computed(() => {
  if (variants.value.length > 0) {
    return variants.value
      .filter(v => Number(v.trangThai ?? 1) === 1)
      .reduce((sum, v) => sum + Number(v.soLuongTon ?? v.soLuong ?? 0), 0)
  }
  return Number(product.value?.tongSoLuong ?? product.value?.soLuongTon ?? 0)
})

const isProductHiddenOutOfStock = computed(() => {
  return Boolean(product.value && !isProductDiscontinued.value && totalAvailableStock.value <= 0)
})



const isCurrentVariantDiscontinued = computed(() => {

  if (isProductDiscontinued.value) return true

  if (currentVariant.value && currentVariant.value.trangThai != null && Number(currentVariant.value.trangThai) === 0) {

    return true

  }

  return false

})



// Số lượng tồn

const currentStock = computed(() => {

  if (!currentVariant.value) return 0

  return currentVariant.value.soLuongTon != null

      ? currentVariant.value.soLuongTon

      : (currentVariant.value.soLuong || 0)

})

const currentVariantInCart = computed(() => {
  if (!currentVariant.value?.id) return null
  return cartItems.value.find(item => String(item.variantId) === String(currentVariant.value.id)) || null
})

const quantityAlreadyInCart = computed(() => Number(currentVariantInCart.value?.quantity || 0))
const remainingCanAdd = computed(() => Math.max(0, Number(currentStock.value || 0) - quantityAlreadyInCart.value))
const currentVariantSoldCount = computed(() => {
  if (!currentVariant.value) return 0
  return Number(currentVariant.value.daBan || 0)
})



// Giá bán

const currentPrice = computed(() => {

  if (currentVariant.value) {

    if (currentVariant.value.coGiamGia && currentVariant.value.giaSauGiam) {

      return currentVariant.value.giaSauGiam

    }

    return currentVariant.value.giaBan || currentVariant.value.gia || 0

  }

  return product.value?.minGiaSauGiam || product.value?.minGia || product.value?.giaBan || 0

})



const originalPrice = computed(() => {

  if (currentVariant.value) {

    return currentVariant.value.giaBan || currentVariant.value.gia || 0

  }

  return product.value?.minGia || product.value?.giaBan || 0

})



const hasDiscount = computed(() => {

  if (currentVariant.value) {

    return (!!currentVariant.value.coGiamGia && (originalPrice.value > currentPrice.value)) || (originalPrice.value > currentPrice.value)

  }

  return product.value?.coGiamGia === true || (originalPrice.value > currentPrice.value)

})





const campaignRemainingTime = ref('')

let campaignTimer = null



const updateCampaignTimer = () => {

  const dateStr = product.value?.ngayKetThucDotGiamGia

  if (!dateStr) {

    campaignRemainingTime.value = ''

    return

  }

  const target = new Date(dateStr).getTime()

  const diff = target - Date.now()

  if (diff <= 0) {

    campaignRemainingTime.value = 'Đã kết thúc'

    return

  }

  const d = Math.floor(diff / (1000 * 60 * 60 * 24))

  const h = Math.floor((diff % (1000 * 60 * 60 * 24)) / (1000 * 60 * 60))

  const m = Math.floor((diff % (1000 * 60 * 60)) / (1000 * 60))

  const s = Math.floor((diff % (1000 * 60)) / 1000)



  if (d > 0) {

    campaignRemainingTime.value = `${d} ngày ${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`

  } else {

    campaignRemainingTime.value = `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`

  }

}



const discountPercent = computed(() => {

  if (currentVariant.value) {

    if (currentVariant.value.coGiamGia && currentVariant.value.phanTramGiam) return Math.round(currentVariant.value.phanTramGiam)

    if (originalPrice.value > currentPrice.value) return Math.round(((originalPrice.value - currentPrice.value) / originalPrice.value) * 100)

    return 0

  }

  if (product.value?.phanTramGiam) return Math.round(product.value.phanTramGiam)

  if (originalPrice.value > currentPrice.value) {

    return Math.round(((originalPrice.value - currentPrice.value) / originalPrice.value) * 100)

  }

  return 0

})

const activeDiscountPercentForGallery = computed(() => {
  // Chỉ những sản phẩm / biến thể trong đợt giảm giá mới hiện ở ảnh
  if (currentVariant.value) {
    if (currentVariant.value.coGiamGia && currentVariant.value.phanTramGiam && currentVariant.value.phanTramGiam > 0) {
      return Math.round(currentVariant.value.phanTramGiam)
    }
    if (originalPrice.value > currentPrice.value && originalPrice.value > 0) {
      return Math.round(((originalPrice.value - currentPrice.value) / originalPrice.value) * 100)
    }
    // Biến thể này không trong đợt giảm giá -> không hiện ở ảnh
    return 0
  }
  if (product.value?.coGiamGia && product.value?.phanTramGiam && product.value.phanTramGiam > 0) {
    return Math.round(product.value.phanTramGiam)
  }
  return 0
})



// Danh sách màu sắc và kích cỡ có sẵn

const availableColors = computed(() => {

  const map = new Map()

  variants.value.forEach(v => {

    if (v.idMauSac && !map.has(v.idMauSac)) {

      map.set(v.idMauSac, {

        id: v.idMauSac,

        name: v.tenMauSac || 'Màu tiêu chuẩn',

        code: v.maMau || '#496883'

      })

    }

  })

  return Array.from(map.values())

})



const availableSizes = computed(() => {

  const map = new Map()

  variants.value.forEach(v => {

    if (v.idKichCo && !map.has(v.idKichCo)) {

      const matchVariant = variants.value.find(

          item => item.idKichCo === v.idKichCo && item.idMauSac === selectedColorId.value

      )

      const stock = matchVariant ? (matchVariant.soLuongTon ?? matchVariant.soLuong ?? 0) : 0

      const isStopped = isProductDiscontinued.value || (matchVariant && matchVariant.trangThai != null && Number(matchVariant.trangThai) === 0)

      map.set(v.idKichCo, {

        id: v.idKichCo,

        name: v.tenKichCo || 'Freesize',

        stock,

        isDiscontinued: isStopped

      })

    }

  })

  return Array.from(map.values())

})



watch(currentStock, (newStock) => {

  if (newStock <= 0) {

    quantity.value = 0

  } else if (quantity.value <= 0) {

    quantity.value = 1

  } else if (quantity.value > newStock) {

    quantity.value = newStock

  }

}, { immediate: true })



const increaseQty = () => {

  if (currentStock.value <= 0) return

  if (quantity.value < currentStock.value) {

    quantity.value++

  } else {
    triggerToast(`Số lượng tồn kho tối đa là ${currentStock.value}`)
  }

}



const decreaseQty = () => {

  if (currentStock.value <= 0) {

    quantity.value = 0

    return

  }

  if (quantity.value > 1) {

    quantity.value--

  }

}

const handleQtyInput = (event) => {
  if (currentStock.value <= 0) {
    quantity.value = 0
    return
  }
  const raw = event.target.value
  if (raw === '' || raw === null) return
  let val = parseInt(raw, 10)
  if (isNaN(val) || val < 1) val = 1
  if (val > currentStock.value) {
    val = currentStock.value
    event.target.value = currentStock.value
    triggerToast(`Số lượng tồn kho tối đa là ${currentStock.value}`)
  }
  quantity.value = val
}

const handleQtyBlur = (event) => {
  if (currentStock.value <= 0) {
    quantity.value = 0
    event.target.value = 0
    return
  }
  let val = parseInt(event.target.value, 10)
  if (isNaN(val) || val < 1) val = 1
  if (val > currentStock.value) {
    val = currentStock.value
    triggerToast(`Số lượng tồn kho tối đa là ${currentStock.value}`)
  }
  event.target.value = val
  quantity.value = val
}



const showCartSuccessModal = ref(false)

let cartSuccessTimer = null



const closeCartSuccess = () => {

  showCartSuccessModal.value = false

  if (cartSuccessTimer) clearTimeout(cartSuccessTimer)

}

const addedItemInfo = ref({
  name: '',
  variant: '',
  price: 0,
  originalPrice: 0,
  image: '',
  quantity: 1
})



const selectedColorName = computed(() => {

  const c = availableColors.value.find(c => c.id === selectedColorId.value)

  return c?.name || currentVariant.value?.tenMauSac || ''

})



const selectedSizeName = computed(() => {

  const s = availableSizes.value.find(s => s.id === selectedSizeId.value)

  return s?.name || currentVariant.value?.tenKichThuoc || ''

})



const addingToCart = ref(false)

const refreshAndValidateCurrentVariantForCart = async () => {
  if (!product.value || !currentVariant.value) {
    triggerToast('Vui lòng chọn màu sắc và kích cỡ!')
    return null
  }

  try {
    const [resProd, resVar] = await Promise.all([
      api.get(`/api/san-pham/${product.value.id}`, { params: { _ts: Date.now() } }),
      api.get(`/api/chi-tiet-san-pham/${currentVariant.value.id}`, { params: { _ts: Date.now() } })
    ])
    const freshProd = resProd.data
    const freshVar = resVar.data

    if (freshProd && freshProd.trangThai != null) {
      product.value.trangThai = freshProd.trangThai
    }
    if (freshVar) {
      const target = variants.value.find(v => String(v.id) === String(freshVar.id))
      if (target) {
        if (freshVar.trangThai != null) target.trangThai = freshVar.trangThai
        if (freshVar.soLuong != null) {
          target.soLuong = freshVar.soLuong
          target.soLuongTon = freshVar.soLuong
        }
        if (freshVar.giaBan != null) target.giaBan = freshVar.giaBan
        if (freshVar.coGiamGia != null) target.coGiamGia = freshVar.coGiamGia
        if (freshVar.giaSauGiam != null) target.giaSauGiam = freshVar.giaSauGiam
        if (freshVar.phanTramGiam != null) target.phanTramGiam = freshVar.phanTramGiam
        if (freshVar.tenDotGiamGia != null) target.tenDotGiamGia = freshVar.tenDotGiamGia
      }
      if (freshVar.trangThaiSanPham != null) {
        product.value.trangThai = freshVar.trangThaiSanPham
      }
    }
  } catch (e) {
    // Nếu mạng tạm gián đoạn, tiếp tục kiểm tra theo dữ liệu hiện có trên màn hình
  }

  if (isCurrentVariantDiscontinued.value) {
    const existingInCart = cartItems.value.find(item => String(item.variantId) === String(currentVariant.value.id))
    if (existingInCart) {
      existingInCart.isDiscontinued = true
      saveCart()
    }
    triggerToast('Sản phẩm hoặc biến thể này đã ngừng kinh doanh!')
    return null
  }

  const rawStock = currentVariant.value.soLuongTon != null
    ? currentVariant.value.soLuongTon
    : (currentVariant.value.soLuong != null ? currentVariant.value.soLuong : 0)
  const freshStock = Math.max(0, Number(rawStock))
  const existingInCart = cartItems.value.find(item => String(item.variantId) === String(currentVariant.value.id))

  if (freshStock <= 0) {
    if (existingInCart) {
      existingInCart.maxStock = 0
      saveCart()
    }
    quantity.value = 0
    triggerToast('Biến thể này hiện đã hết hàng trong kho!')
    return null
  }

  if (existingInCart) {
    existingInCart.maxStock = freshStock
    if (existingInCart.quantity > freshStock) {
      existingInCart.quantity = freshStock
      saveCart()
      quantity.value = Math.min(Math.max(1, Number(quantity.value) || 1), freshStock)
      triggerToast(`Số lượng tồn kho vừa thay đổi, hiện chỉ còn ${freshStock} sản phẩm. Số lượng trong giỏ hàng đã được cập nhật về tối đa ${freshStock} sản phẩm.`)
      return null
    }
    saveCart()
    if (existingInCart.quantity >= freshStock) {
      triggerToast(`Kho hiện còn ${freshStock} sản phẩm và trong giỏ hàng của bạn đã có đủ ${freshStock} sản phẩm của màu và size này.`)
      return null
    }
  }

  const existingQty = Number(existingInCart?.quantity || 0)
  const requestedQty = Math.max(1, Number(quantity.value) || 1)
  const canAdd = Math.max(0, freshStock - existingQty)
  if (existingQty + requestedQty > freshStock) {
    quantity.value = Math.max(1, canAdd)
    triggerToast(`Kho hiện còn ${freshStock} sản phẩm (trong giỏ đã có ${existingQty}). Bạn chỉ có thể thêm tối đa ${canAdd} sản phẩm nữa.`)
    return null
  }

  return { freshStock, requestedQty }
}

const handleAddToCart = async () => {

  if (addingToCart.value) return
  addingToCart.value = true

  try {

    const check = await refreshAndValidateCurrentVariantForCart()
    if (!check) return

    const ok = addToCart(product.value, currentVariant.value, check.requestedQty)
    if (ok) {
      const colName = selectedColorName.value || currentVariant.value?.tenMauSac || ''
      const sizeName = selectedSizeName.value || currentVariant.value?.tenKichThuoc || ''

      // Lấy số lượng thực tế của biến thể này trong giỏ hàng sau khi ấn thêm
      const inCart = cartItems.value.find(item => String(item.variantId) === String(currentVariant.value.id))
      const currentQtyInCart = inCart ? inCart.quantity : check.requestedQty

      addedItemInfo.value = {
        name: product.value?.tenSanPham || 'Sản phẩm',
        variant: colName && sizeName ? `${colName} / ${sizeName}` : (colName || sizeName || 'Tiêu chuẩn'),
        price: currentPrice.value,
        originalPrice: originalPrice.value,
        image: currentVariant.value?.anhDaiDien || activeImage.value || '',
        quantity: currentQtyInCart
      }

      // Hiển thị modal và kéo dài timer tự đóng khi người dùng ấn thêm liên tục
      showCartSuccessModal.value = true
      if (cartSuccessTimer) clearTimeout(cartSuccessTimer)
      cartSuccessTimer = setTimeout(() => {
        showCartSuccessModal.value = false
      }, 3500)
    }

  } finally {
    addingToCart.value = false
  }

}



const handleBuyNow = async () => {

  if (addingToCart.value) return
  addingToCart.value = true

  try {

    const check = await refreshAndValidateCurrentVariantForCart()
    if (!check) return

    addToCart(product.value, currentVariant.value, check.requestedQty)

    const itemToBuy = cartItems.value.find(i => String(i.variantId) === String(currentVariant.value.id))

    if (itemToBuy) {

      setCheckoutItems([{

        ...itemToBuy,

        quantity: check.requestedQty

      }])

    }

    router.push('/thanh-toan')

  } finally {
    addingToCart.value = false
  }

}



const activeImage = computed(() => allImages.value[activeImgIndex.value] || '')



const handleSelectColor = (colorObj) => {
  if (!colorObj || !colorObj.id) return
  selectedColorId.value = colorObj.id
  if (colorObj.name) {
    router.replace({
      query: { ...route.query, color: colorObj.name }
    }).catch(() => {})
  }
}

watch(selectedColorId, (newColorId) => {
  if (newColorId) {
    if (colorImageIndexMap.value && colorImageIndexMap.value.has(newColorId)) {
      activeImgIndex.value = colorImageIndexMap.value.get(newColorId)
    }
    if (variants.value && variants.value.length) {
      const cur = variants.value.find(v => v.idMauSac === newColorId && v.idKichCo === selectedSizeId.value)
      if (!cur || (cur.soLuongTon || cur.soLuong || 0) <= 0) {
        const varsForColor = variants.value.filter(v => v.idMauSac === newColorId && Number(v.trangThai ?? 1) === 1)
        const available = varsForColor.find(v => (v.soLuongTon || v.soLuong || 0) > 0) || varsForColor[0]
        if (available) {
          selectedSizeId.value = available.idKichCo
        }
      }
    }
  }
})

watch(() => route.query.color, (newColor) => {
  if (newColor && variants.value && variants.value.length) {
    const normalizedTarget = String(newColor).trim().toLowerCase()
    const activeVars = variants.value.filter(v => Number(v.trangThai ?? 1) === 1)
    const varsForColor = activeVars.filter(v => {
      const cName = (v.tenMauSac || v.mauSac || '').toLowerCase()
      return cName.includes(normalizedTarget) || normalizedTarget.includes(cName)
    })
    if (varsForColor.length > 0) {
      const chosenVar = varsForColor.find(v => (v.soLuongTon || v.soLuong || 0) > 0) || varsForColor[0]
      selectedColorId.value = chosenVar.idMauSac
      selectedSizeId.value = chosenVar.idKichCo
      if (colorImageIndexMap.value && colorImageIndexMap.value.has(chosenVar.idMauSac)) {
        activeImgIndex.value = colorImageIndexMap.value.get(chosenVar.idMauSac)
      }
    }
  }
})

watch(activeImgIndex, (newIdx) => {
  if (colorImageIndexMap.value) {
    for (const [cId, idx] of colorImageIndexMap.value.entries()) {
      if (idx === newIdx) {
        selectedColorId.value = cId
        break
      }
    }
  }
})



watch(() => route.params.id, (newId) => {

  if (newId) {

    loadProductData(newId)

    window.scrollTo({ top: 0, behavior: 'smooth' })

  }

})

let lastAutoRefreshAt = 0
let productLivePollTimer = null

const refreshProductAfterAdminUpdate = () => {
  if (document.visibilityState !== 'visible' || !route.params.id) return
  const now = Date.now()
  // focus và visibilitychange thường chạy liền nhau, chỉ cần tải lại một lần.
  if (now - lastAutoRefreshAt < 1000) return
  lastAutoRefreshAt = now
  loadProductData(route.params.id, { silent: true })
}



onMounted(() => {

  if (route.params.id) {

    loadProductData(route.params.id)

  }

  window.addEventListener('focus', refreshProductAfterAdminUpdate)
  document.addEventListener('visibilitychange', refreshProductAfterAdminUpdate)
  productLivePollTimer = setInterval(() => {
    if (document.visibilityState === 'visible' && route.params.id && !showCartSuccessModal.value && !addingToCart.value) {
      loadProductData(route.params.id, { silent: true })
    }
  }, 5000)

})

onUnmounted(() => {

  if (campaignTimer) clearInterval(campaignTimer)
  if (productLivePollTimer) {
    clearInterval(productLivePollTimer)
    productLivePollTimer = null
  }

  window.removeEventListener('focus', refreshProductAfterAdminUpdate)
  document.removeEventListener('visibilitychange', refreshProductAfterAdminUpdate)

})

</script>



<template>

  <div class="product-detail-page">

    <!-- Toast Popup thông báo -->

    <div v-if="showToast" class="toast-popup">

      <span class="t-check">✓</span>

      <span>{{ toastMessage }}</span>

    </div>



    <div class="container-client page-inner">

      <div class="top-back-row">

        <button class="btn-back-catalog" @click="router.push('/cua-hang')">

          &larr; Quay lại danh sách sản phẩm

        </button>

      </div>



      <div v-if="loading" class="detail-loading-box">

        <div class="spinner"></div>

        <p>Đang tải thông tin chi tiết sản phẩm...</p>

      </div>



      <div v-else-if="isProductHiddenOutOfStock" class="product-hidden-wrap">
        <div class="product-hidden-state">
          <div class="hidden-state-badge">TẠM HẾT HÀNG</div>
          <h2>Sản phẩm hiện tạm hết hàng</h2>
          <p>
            Sản phẩm này đã được tạm ẩn khỏi cửa hàng do hết tồn kho và sẽ tự động hiển thị lại ngay khi cửa hàng cập nhật thêm hàng.
          </p>
          <button type="button" class="btn-back-to-shop" @click="router.push('/cua-hang')">
            Quay lại cửa hàng
          </button>
        </div>
        <SanPhamLienQuan v-if="relatedProducts.length" :related-products="relatedProducts" />
      </div>

      <div v-else-if="product" class="product-main-view">

        <div class="detail-grid-layout">

          <!-- 1. CỘT TRÁI: KHUNG ẢNH (COMPONENT THƯ VIỆN HÌNH ẢNH) -->

          <ThuVienHinhAnh

              :images="allImages"

              v-model:active-index="activeImgIndex"

              :product-name="product.tenSanPham"

              :discount-percent="activeDiscountPercentForGallery"

          />



          <!-- 2. CỘT PHẢI: THÔNG TIN SẢN PHẨM & CHỌN BIẾN THỂ -->

          <div class="product-meta-col">

            <h1 class="meta-product-title">{{ product.tenSanPham }}</h1>



            <!-- Cảnh báo ngừng kinh doanh nếu có -->

            <div v-if="isCurrentVariantDiscontinued" class="discontinued-alert-banner">

              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">

                <circle cx="12" cy="12" r="10"></circle>

                <line x1="4.93" y1="4.93" x2="19.07" y2="19.07"></line>

              </svg>

              <span>Sản phẩm này hiện đang <strong>Ngừng kinh doanh</strong>. Không thể thêm vào giỏ hàng hoặc mua online!</span>

            </div>



            <div class="sku-brand-line">

              <span>Thương hiệu: <strong>{{ product.tenThuongHieu || 'FF T-Shirt' }}</strong></span>

              <span class="sep">|</span>

              <span class="sold-stat-highlight">Đã bán: <strong>{{ product?.daBan || product?.soLuongDaBan || 0 }}</strong></span>

              <template v-if="currentVariant">

                <span class="sep">|</span>

                <span class="sold-stat-highlight">Phân loại này đã bán: <strong>{{ currentVariantSoldCount }}</strong></span>

              </template>

            </div>







            <!-- Banner Đợt Giảm Giá Đang Hoạt Động -->

            <div class="flash-deal-banner" v-if="hasDiscount">

              <div class="flash-left">

                <span class="flash-fire">🔥</span>

                <span class="flash-camp-name">{{ currentVariant?.tenDotGiamGia || product?.tenDotGiamGia || 'ƯU ĐÃI ĐẶC BIỆT' }}</span>

                <span class="flash-tag" v-if="discountPercent > 0">-{{ discountPercent }}%</span>

              </div>

              <div class="flash-right" v-if="campaignRemainingTime && campaignRemainingTime !== 'Đã kết thúc'">

                <span class="flash-clock">⏰</span>

                <span>Kết thúc trong: <strong>{{ campaignRemainingTime }}</strong></span>

              </div>

            </div>



            <div class="pricing-headline">

              <span class="main-red-price">{{ formatCurrency(currentPrice) }}</span>

              <template v-if="hasDiscount && originalPrice > currentPrice">

                <span class="struck-price">{{ formatCurrency(originalPrice) }}</span>

                <span v-if="discountPercent > 0" class="discount-tag-box">-{{ discountPercent }}%</span>

              </template>

            </div>



            <!-- Khối tùy chọn biến thể -->

            <div class="options-grey-box">

              <div class="option-row">

                <label class="option-label">Màu Sắc</label>

                <div class="pill-group">

                  <button

                      v-for="c in availableColors"

                      :key="c.id"

                      class="option-pill"

                      :class="{ selected: selectedColorId === c.id }"

                      @click="handleSelectColor(c)"

                  >

                    {{ c.name }}

                  </button>

                </div>

              </div>



              <div class="option-row">

                <label class="option-label">Kích Cỡ</label>

                <div class="pill-group">

                  <button

                      v-for="s in availableSizes"

                      :key="s.id"

                      class="option-pill"

                      :class="{

                      selected: selectedSizeId === s.id,

                      'out-stock': s.stock <= 0

                    }"

                      :disabled="s.stock <= 0"

                      @click="selectedSizeId = s.id"

                  >

                    {{ s.name }}

                  </button>

                </div>

              </div>



              <div class="option-row align-center">

                <label class="option-label">Số Lượng</label>

                <div class="quantity-stepper-box" :class="{ 'stepper-disabled': currentStock <= 0 }">

                  <button class="step-btn" :disabled="currentStock <= 0 || quantity <= 1" @click="decreaseQty">-</button>

                  <input
                      type="number"
                      class="qty-input"
                      :value="currentStock <= 0 ? 0 : quantity"
                      min="1"
                      :max="currentStock > 0 ? currentStock : 1"
                      :disabled="currentStock <= 0 || isCurrentVariantDiscontinued"
                      @input="handleQtyInput"
                      @change="handleQtyBlur"
                      @blur="handleQtyBlur"
                      @keydown.enter="$event.target.blur()"
                  />

                  <button class="step-btn" :disabled="currentStock <= 0 || quantity >= currentStock" @click="increaseQty">+</button>

                </div>

                <span class="stock-helper-text" :class="{ 'out-of-stock-text': currentStock <= 0 }">

                  {{ !currentVariant ? 'Vui lòng chọn màu và size' : (currentStock > 0 ? `Còn ${currentStock} sản phẩm` : 'Đã hết hàng') }}

                </span>

                <span v-if="currentVariant && quantityAlreadyInCart > 0" class="in-cart-helper">
                  Trong giỏ: <strong>{{ quantityAlreadyInCart }}</strong>
                  <template v-if="remainingCanAdd > 0"> · Có thể thêm {{ remainingCanAdd }}</template>
                  <template v-else> · Đã đạt tối đa</template>
                </span>

              </div>

            </div>



            <!-- Nút Thao tác: Thêm vào giỏ hàng cao cấp chuẩn thương hiệu -->

            <div class="action-buttons-single">

              <button

                  class="btn-add-to-cart-primary"

                  :disabled="isCurrentVariantDiscontinued || currentStock <= 0"

                  :class="{ 'btn-discontinued': isCurrentVariantDiscontinued }"

                  @click="handleAddToCart"

              >

                <svg v-if="!isCurrentVariantDiscontinued" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">

                  <circle cx="9" cy="20" r="1.5"></circle>

                  <circle cx="18" cy="20" r="1.5"></circle>

                  <path d="M1 1h4l2.68 12.8a2 2 0 0 0 2 1.6h9.72a2 2 0 0 0 2-1.6L23 5H6"></path>

                </svg>

                <svg v-else width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">

                  <circle cx="12" cy="12" r="10"></circle>

                  <line x1="4.93" y1="4.93" x2="19.07" y2="19.07"></line>

                </svg>

                <span>{{ isCurrentVariantDiscontinued ? 'NGỪNG KINH DOANH' : (currentStock <= 0 ? 'TẠM HẾT HÀNG' : 'THÊM VÀO GIỎ HÀNG') }}</span>

              </button>

            </div>

          </div>

        </div>



        <!-- 3. TABS MÔ TẢ CHI TIẾT (COMPONENT THÔNG TIN MÔ TẢ) -->

        <ThongTinMoTa :product="product" />



        <!-- 4. SẢN PHẨM LIÊN QUAN (COMPONENT SẢN PHẨM LIÊN QUAN) -->

        <SanPhamLienQuan :related-products="relatedProducts" />

      </div>

    </div>



    <!-- ======================================================== -->

    <!-- MODAL THÔNG BÁO THÊM GIỎ HÀNG THÀNH CÔNG (Chuẩn Ảnh 4)    -->

    <!-- ======================================================== -->

    <Teleport to="body">

      <transition name="csc-slide">

        <div

            v-if="showCartSuccessModal"

            class="csc-backdrop"

            @mouseenter="clearTimeout(cartSuccessTimer)"

            @mouseleave="cartSuccessTimer = setTimeout(() => { showCartSuccessModal = false }, 2500)"

        >

          <div class="csc-modal-card">

            <!-- Header: Tiêu đề + Nút đóng ✕ -->

            <div class="csc-header">

              <div class="csc-success-heading">
                <span class="csc-check-icon">✓</span>
                <div>
                  <h3 class="csc-title">Đã thêm vào giỏ hàng</h3>
                  <p>Sản phẩm đang chờ bạn thanh toán</p>
                </div>
              </div>

              <button class="csc-close-btn" @click="closeCartSuccess" aria-label="Đóng">✕</button>

            </div>



            <div class="csc-divider"></div>



            <!-- Body: Chi tiết sản phẩm vừa thêm -->

            <div class="csc-body">

              <div class="csc-thumb-wrapper" style="position: relative;">

                <img

                    :src="addedItemInfo.image || activeImage"

                    :alt="addedItemInfo.name"

                    class="csc-thumb-img"

                />

                <!-- Tag đợt giảm giá ở đầu ảnh khi thêm vào giỏ hàng -->

                <span

                    v-if="addedItemInfo.originalPrice && addedItemInfo.originalPrice > addedItemInfo.price"

                    class="csc-thumb-discount-tag"

                >

                  -{{ Math.round((addedItemInfo.originalPrice - addedItemInfo.price) / addedItemInfo.originalPrice * 100) }}%

                </span>

              </div>

              <div class="csc-product-details">

                <h4 class="csc-product-title">{{ addedItemInfo.name }}</h4>

                <p class="csc-product-variant">{{ addedItemInfo.variant }}</p>

                <div class="csc-product-price-row">
                  <div class="csc-price-group">
                    <strong class="csc-sale-price">{{ formatCurrency(addedItemInfo.price) }}</strong>
                    <span v-if="addedItemInfo.originalPrice && addedItemInfo.originalPrice > addedItemInfo.price" class="csc-original-price">
                      {{ formatCurrency(addedItemInfo.originalPrice) }}
                    </span>
                  </div>
                  <span class="csc-product-qty">Số lượng: <strong>{{ addedItemInfo.quantity || 1 }}</strong></span>
                </div>
              </div>
            </div>



            <!-- Footer Action: Nút XEM GIỎ HÀNG -> -->

            <div class="csc-footer">

              <button type="button" class="btn-csc-continue" @click="closeCartSuccess">
                Tiếp tục mua
              </button>

              <router-link to="/gio-hang" class="btn-csc-action-cart" @click="closeCartSuccess">

                <span>Xem giỏ hàng</span>

                <span class="csc-arrow">&rarr;</span>

              </router-link>

            </div>

          </div>

        </div>

      </transition>

    </Teleport>

  </div>

</template>



<style scoped>

.product-hidden-wrap {
  display: flex;
  flex-direction: column;
  gap: 32px;
}

.product-hidden-state {
  background: #ffffff;
  border: 1px solid #e2e8f0;
  border-radius: 16px;
  padding: 56px 24px;
  text-align: center;
  max-width: 720px;
  width: 100%;
  margin: 16px auto 0;
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.04);
}

.hidden-state-badge {
  display: inline-block;
  background: #f1f5f9;
  color: #496883;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.8px;
  padding: 6px 14px;
  border-radius: 999px;
  margin-bottom: 14px;
}

.product-hidden-state h2 {
  margin: 0 0 10px;
  font-size: 24px;
  font-weight: 700;
  color: #1e293b;
}

.product-hidden-state p {
  margin: 0 auto 24px;
  max-width: 520px;
  font-size: 15px;
  line-height: 1.6;
  color: #64748b;
}

.btn-back-to-shop {
  background: #496883;
  color: #ffffff;
  border: none;
  border-radius: 10px;
  padding: 12px 24px;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 0.2s ease;
}

.btn-back-to-shop:hover {
  background: #3b556b;
}

.product-detail-page {

  background-color: #f8fafc;

  min-height: 100vh;

  padding: 30px 0 80px;

  font-family: 'Be Vietnam Pro', -apple-system, sans-serif;

  color: #1e293b;

}



.container-client {

  max-width: 1440px;

  margin: 0 auto;

  padding: 0 1.5rem;

}



.top-back-row {

  margin-bottom: 24px;

}



.btn-back-catalog {

  background: transparent;

  border: none;

  color: #496883;

  font-size: 14px;

  font-weight: 700;

  cursor: pointer;

  padding: 0;

  transition: color 0.2s;

}



.btn-back-catalog:hover {

  color: #d2a764;

}



/* Detail Grid Layout */

.detail-grid-layout {
  display: grid;
  grid-template-columns: 440px 1fr;
  gap: 40px;
  align-items: start;

  background: #ffffff;

  padding: 40px;

  border-radius: 18px;

  border: 1px solid #e2e8f0;

  box-shadow: 0 6px 24px rgba(73, 104, 131, 0.06);

}



.product-meta-col {

  display: flex;

  flex-direction: column;

}



.meta-product-title {

  font-size: 26px;

  font-weight: 800;

  color: #1e293b;

  margin: 0 0 10px;

  line-height: 1.35;

}



.sold-stat-highlight strong {

  color: #b45309;

  font-weight: 700;

}



.sku-brand-line {

  font-size: 13px;

  color: #64748b;

  margin-bottom: 12px;

}



.sku-brand-line .sep {

  margin: 0 8px;

  color: #cbd5e1;

}













.flash-deal-banner {

  display: flex;

  justify-content: space-between;

  align-items: center;

  background: linear-gradient(135deg, #fef2f2 0%, #fff7ed 100%);

  border: 1px solid #fed7aa;

  border-radius: 10px;

  padding: 10px 16px;

  margin-bottom: 16px;

  flex-wrap: wrap;

  gap: 10px;

}

.flash-left {

  display: flex;

  align-items: center;

  gap: 8px;

}

.flash-camp-name {

  font-size: 13px;

  font-weight: 800;

  color: #991b1b;

  text-transform: uppercase;

  letter-spacing: 0.5px;

}

.flash-tag {

  background: #ef4444;

  color: #ffffff;

  font-size: 11px;

  font-weight: 800;

  padding: 2px 7px;

  border-radius: 4px;

}

.flash-right {

  display: flex;

  align-items: center;

  gap: 6px;

  font-size: 12px;

  color: #9a3412;

}

.flash-right strong {

  font-variant-numeric: tabular-nums;

  color: #c2410c;

  font-weight: 800;

}



.pricing-headline {

  display: flex;

  align-items: baseline;

  gap: 12px;

  padding: 16px 0;

  border-top: 1px solid #f1f5f9;

  border-bottom: 1px solid #f1f5f9;

  margin-bottom: 24px;

}



.main-red-price {

  font-size: 28px;

  font-weight: 900;

  color: #e11d48;

}



.struck-price {

  font-size: 16px;

  color: #94a3b8;

  text-decoration: line-through;

}



.discount-tag-box {

  background: #fee2e2;

  color: #e11d48;

  font-weight: 800;

  font-size: 12px;

  padding: 2px 8px;

  border-radius: 6px;

}



/* Options grey box */

.options-grey-box {

  background: #f8fafc;

  padding: 20px;

  border-radius: 12px;

  margin-bottom: 24px;

  border: 1px solid #e2e8f0;

}



.option-row {

  margin-bottom: 16px;

}



.option-row:last-child {

  margin-bottom: 0;

}



.option-row.align-center {

  display: flex;

  align-items: center;

  gap: 16px;

}



.option-label {

  display: block;

  font-size: 12px;

  font-weight: 800;

  color: #475569;

  text-transform: uppercase;

  letter-spacing: 0.5px;

  margin-bottom: 8px;

}



.pill-group {

  display: flex;

  flex-wrap: wrap;

  gap: 8px;

}



.option-pill {

  padding: 7px 16px;

  background: #ffffff;

  border: 1.5px solid #cbd5e1;

  border-radius: 8px;

  font-size: 13px;

  font-weight: 600;

  color: #334155;

  cursor: pointer;

  transition: all 0.2s;

}



.option-pill:hover:not(:disabled) {

  border-color: #d2a764;

  color: #1e293b;

}



.option-pill.selected {

  background: #496883;

  color: #ffffff;

  border-color: #496883;

}



.option-pill.out-stock {

  opacity: 0.4;

  text-decoration: line-through;

  cursor: not-allowed;

}



.quantity-stepper-box {

  display: inline-flex;

  align-items: center;

  background: #ffffff;

  border: 1.5px solid #cbd5e1;

  border-radius: 8px;

  overflow: hidden;

}



.step-btn {

  width: 36px;

  height: 36px;

  background: #f1f5f9;

  border: none;

  font-size: 16px;

  font-weight: 700;

  cursor: pointer;

  color: #1e293b;

  transition: background 0.2s;

}



.step-btn:hover:not(:disabled) {

  background: #e2e8f0;

}



.step-btn:disabled {

  opacity: 0.4;

  cursor: not-allowed;

}



.qty-input {
  width: 48px;
  height: 36px;
  text-align: center;
  font-weight: 800;
  font-size: 14px;
  color: #0f172a;
  border: none;
  background: transparent;
  outline: none;
  padding: 0;
  -moz-appearance: textfield;
}

.qty-input::-webkit-outer-spin-button,
.qty-input::-webkit-inner-spin-button {
  -webkit-appearance: none;
  margin: 0;
}

.qty-input:focus {
  background: #f8fafc;
}

.qty-input:disabled {
  background: transparent;
  color: #94a3b8;
  cursor: not-allowed;
}

.qty-display {

  width: 44px;

  text-align: center;

  font-weight: 800;

  font-size: 14px;

}



.stock-helper-text {

  font-size: 13px;

  color: #64748b;

}



/* Action buttons */

.action-buttons-pair {

  display: grid;

  grid-template-columns: 1fr 1fr;

  gap: 16px;

  margin-bottom: 24px;

}



.btn-add-to-cart {

  padding: 14px 0;

  background: #ffffff;

  border: 2px solid #496883;

  color: #496883;

  font-size: 15px;

  font-weight: 800;

  border-radius: 10px;

  cursor: pointer;

  transition: all 0.2s;

}



.btn-add-to-cart:hover {

  background: #eaf1f4;

}



.btn-buy-now-solid {

  padding: 14px 0;

  background: #d2a764;

  border: none;

  color: #1e293b;

  font-size: 15px;

  font-weight: 800;

  border-radius: 10px;

  cursor: pointer;

  transition: all 0.25s;

  box-shadow: 0 4px 14px rgba(210, 167, 100, 0.4);

}



.btn-buy-now-solid:hover {

  background: #e0b875;

  transform: translateY(-2px);

  box-shadow: 0 6px 18px rgba(210, 167, 100, 0.5);

}



.btn-add-to-cart:disabled,

.btn-buy-now-solid:disabled {

  opacity: 0.5 !important;

  cursor: not-allowed !important;

  pointer-events: none !important;

  transform: none !important;

  box-shadow: none !important;

}



.quantity-stepper-box.stepper-disabled {

  opacity: 0.6;

  background: #f1f5f9;

}



.stock-helper-text.out-of-stock-text {

  color: #ef4444;

  font-weight: 700;

}



.guarantee-perks-row {

  display: flex;

  align-items: center;

  gap: 14px;

  font-size: 12px;

  color: #64748b;

  padding-top: 16px;

  border-top: 1px dashed #e2e8f0;

}



.perk-item {

  display: flex;

  align-items: center;

  gap: 6px;

}



.perk-divider {

  color: #cbd5e1;

}



/* Toast popup */

.toast-popup {

  position: fixed;

  top: 85px;

  right: 25px;

  background: #1e293b;

  color: #ffffff;

  padding: 12px 20px;

  border-radius: 8px;

  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.2);

  display: flex;

  align-items: center;

  gap: 10px;

  font-size: 14px;

  font-weight: 600;

  z-index: 9999;

  border-left: 4px solid #10b981;

}



.t-check {

  color: #10b981;

  font-weight: 900;

}



.detail-loading-box {

  background: #ffffff;

  padding: 80px 20px;

  text-align: center;

  border-radius: 14px;

  border: 1px solid #e2e8f0;

}



.spinner {

  width: 44px;

  height: 44px;

  border: 3px solid #e2e8f0;

  border-top-color: #d2a764;

  border-radius: 50%;

  animation: spin 0.8s linear infinite;

  margin: 0 auto 16px;

}



@keyframes spin {

  to { transform: rotate(360deg); }

}



@media (max-width: 992px) {

  .detail-grid-layout {

    grid-template-columns: 1fr;

    gap: 30px;

    padding: 24px;

  }

}



@media (max-width: 580px) {

  .action-buttons-pair {

    grid-template-columns: 1fr;

  }

}



/* ======================================================== */

/* NÚT THÊM VÀO GIỎ HÀNG & MODAL THÔNG BÁO (CHUẨN ẢNH 3 & 4) */

/* ======================================================== */

.action-buttons-single {

  margin-top: 24px;

}



.btn-add-to-cart-primary {

  width: 100%;

  height: 52px;

  background: #000000;

  color: #ffffff;

  border: 1.5px solid #000000;

  border-radius: 9999px;

  font-size: 15px;

  font-weight: 800;

  letter-spacing: 0.5px;

  display: flex;

  align-items: center;

  justify-content: center;

  gap: 10px;

  cursor: pointer;

  box-shadow: 0 4px 14px rgba(0, 0, 0, 0.12);

  transition: all 0.22s ease-in-out;

}



.btn-add-to-cart-primary:hover:not(:disabled) {

  background: #27272a;

  border-color: #27272a;

  transform: translateY(-2px);

  box-shadow: 0 8px 22px rgba(0, 0, 0, 0.22);

}



.btn-add-to-cart-primary:disabled {

  background: #94a3b8;

  border-color: #94a3b8;

  cursor: not-allowed;

  transform: none;

  box-shadow: none;

}



/* MODAL THÊM GIỎ HÀNG THÀNH CÔNG (Chuẩn Thiết Kế Ảnh 4) */

.csc-backdrop {

  position: fixed;

  top: 80px;

  right: 24px;

  z-index: 99999;

  pointer-events: none;

  display: flex;

  justify-content: flex-end;

}



.csc-slide-enter-active,

.csc-slide-leave-active {

  transition: all 0.3s cubic-bezier(0.16, 1, 0.3, 1);

}



.csc-slide-enter-from,

.csc-slide-leave-to {

  transform: translateX(115%);

  opacity: 0;

}



.csc-modal-card {

  pointer-events: auto;

  position: relative;

  background: #ffffff;

  border-radius: 12px;

  padding: 16px 18px 18px;

  max-width: 360px;

  width: 360px;

  box-shadow: 0 10px 28px rgba(0, 0, 0, 0.14), 0 2px 6px rgba(0, 0, 0, 0.05);

  border: 1px solid #e2e8f0;

  box-sizing: border-box;

}

.in-cart-helper {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 5px 9px;
  border-radius: 8px;
  background: #fff7ed;
  border: 1px solid #fed7aa;
  color: #c2410c;
  font-size: 11.5px;
  line-height: 1.2;
}

.in-cart-helper strong { font-weight: 900; }



@media (max-width: 640px) {

  .csc-backdrop {

    top: 68px;

    right: 12px;

    left: 12px;

  }

  .csc-modal-card {

    max-width: 100%;

    width: 100%;

  }

}



.csc-header {

  display: flex;

  align-items: center;

  justify-content: space-between;

  margin-bottom: 14px;

}



.csc-title {

  font-size: 17px;

  font-weight: 700;

  color: #111827;

  margin: 0;

  letter-spacing: -0.2px;

}



.csc-close-btn {

  background: transparent;

  border: none;

  font-size: 16px;

  color: #111827;

  cursor: pointer;

  padding: 4px;

  line-height: 1;

  display: flex;

  align-items: center;

  justify-content: center;

  border-radius: 4px;

  transition: all 0.15s;

}



.csc-close-btn:hover {

  background: #f3f4f6;

  color: #000000;

}



.csc-divider {

  height: 1px;

  background: #f1f5f9;

  margin: 0 -24px 18px;

}



.csc-body {

  display: flex;

  align-items: center;

  gap: 16px;

  margin-bottom: 22px;

}



.csc-thumb-wrapper {

  width: 72px;

  height: 72px;

  border-radius: 10px;

  overflow: hidden;

  border: 1px solid #f1f5f9;

  flex-shrink: 0;

  background: #f8fafc;

}



.csc-thumb-img {

  width: 100%;

  height: 100%;

  object-fit: cover;

}



.csc-product-details {

  display: flex;

  flex-direction: column;

  gap: 3px;

  min-width: 0;

}



.csc-product-title {

  font-size: 15px;

  font-weight: 600;

  color: #111827;

  margin: 0;

  line-height: 1.35;

  white-space: nowrap;

  overflow: hidden;

  text-overflow: ellipsis;

}



.csc-product-variant {

  font-size: 13.5px;

  color: #6b7280;

  margin: 0;

}



.csc-product-price-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 4px;
}

.csc-price-group {
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.csc-product-qty {
  font-size: 12.5px;
  color: #4b5563;
  background: #f3f4f6;
  padding: 2px 8px;
  border-radius: 6px;
  border: 1px solid #e5e7eb;
  white-space: nowrap;
}

.csc-product-qty strong {
  color: #0f172a;
  font-weight: 800;
  font-size: 13px;
}



.csc-sale-price {

  font-size: 15px;

  font-weight: 800;

  color: #000000;

}



.csc-original-price {

  font-size: 13px;

  color: #9ca3af;

  text-decoration: line-through;

}



.csc-footer {

  width: 100%;

}



.btn-csc-action-cart {

  display: flex;

  align-items: center;

  justify-content: center;

  gap: 8px;

  width: 100%;

  padding: 12px 20px;

  border: 1.5px solid #000000;

  border-radius: 9999px;

  background: #ffffff;

  color: #000000;

  font-size: 14px;

  font-weight: 800;

  letter-spacing: 0.5px;

  text-decoration: none;

  cursor: pointer;

  box-sizing: border-box;

  transition: all 0.2s ease-in-out;

}



.btn-csc-action-cart:hover {

  background: #000000;

  color: #ffffff;

}



.csc-arrow {

  font-size: 16px;

  transition: transform 0.2s;

}



.btn-csc-action-cart:hover .csc-arrow {

  transform: translateX(4px);

}



.discontinued-alert-banner {

  display: flex;

  align-items: center;

  gap: 10px;

  background-color: #fef2f2;

  border: 1px solid #fecaca;

  color: #dc2626;

  padding: 10px 14px;

  border-radius: 8px;

  font-size: 13.5px;

  margin-bottom: 16px;

  font-weight: 500;

}



.discontinued-alert-banner strong {

  font-weight: 700;

}



.btn-add-to-cart-primary.btn-discontinued {

  background-color: #94a3b8 !important;

  border-color: #94a3b8 !important;

  color: #ffffff !important;

  cursor: not-allowed !important;

  box-shadow: none !important;

}




.csc-thumb-discount-tag {
  position: absolute;
  top: -4px;
  left: -4px;
  background: linear-gradient(135deg, #ef4444 0%, #dc2626 100%);
  color: #ffffff;
  font-size: 10px;
  font-weight: 800;
  padding: 1.5px 5px;
  border-radius: 4px;
  line-height: 1.15;
  box-shadow: 0 2px 5px rgba(220, 38, 38, 0.4);
  z-index: 2;
}

@media (max-width: 580px) {
  .detail-page-container {
    padding-inline: 10px;
  }

  .detail-grid-layout {
    gap: 20px;
    padding: 14px;
    border-radius: 14px;
  }

  .product-title-main {
    font-size: clamp(21px, 6vw, 27px);
    line-height: 1.3;
  }

  .btn-add-to-cart-primary {
    min-height: 48px;
    height: auto;
    padding: 12px 16px;
  }
}

/* Toast thêm giỏ hàng – lớp cuối để thay thế thiết kế cũ. */
.csc-modal-card {
  width: 390px;
  max-width: calc(100vw - 24px);
  padding: 16px;
  border-radius: 16px;
  border: 1px solid #e5e7eb;
  box-shadow: 0 18px 45px rgba(15,23,42,.18), 0 3px 10px rgba(15,23,42,.06);
}

.csc-success-heading { display:flex; align-items:center; gap:10px; min-width:0; }
.csc-check-icon { width:36px; height:36px; display:grid; place-items:center; flex-shrink:0; border-radius:50%; background:#ecfdf5; border:1px solid #a7f3d0; color:#059669; font-size:19px; font-weight:900; }
.csc-success-heading p { margin:2px 0 0; color:#64748b; font-size:11px; }
.csc-title { font-size:15px; font-weight:800; }
.csc-close-btn { width:30px; height:30px; flex-shrink:0; padding:0; border-radius:50%; background:#f8fafc; color:#64748b; }
.csc-divider { margin:0 -16px 14px; }
.csc-body { align-items:flex-start; gap:12px; margin-bottom:16px; }
.csc-thumb-wrapper { width:76px; height:90px; border-radius:10px; }
.csc-thumb-img { object-fit:contain; background:#f8fafc; }
.csc-product-details { flex:1; min-width:0; }
.csc-product-title { display:-webkit-box; -webkit-line-clamp:2; -webkit-box-orient:vertical; overflow:hidden; white-space:normal; font-size:14px; font-weight:750; }
.csc-product-variant { font-size:12px; }
.csc-product-price-row { justify-content:flex-start; flex-wrap:wrap; }
.csc-sale-price { color:#ee4d2d; }
.csc-product-qty { margin-left:auto; font-size:11px; }
.csc-footer { display:grid; grid-template-columns:.9fr 1.1fr; gap:8px; }
.btn-csc-continue,.btn-csc-action-cart { min-height:42px; border-radius:9px; font-size:12.5px; font-weight:750; }
.btn-csc-continue { border:1px solid #cbd5e1; background:#fff; color:#475569; cursor:pointer; }
.btn-csc-continue:hover { background:#f8fafc; border-color:#94a3b8; }
.btn-csc-action-cart { padding:10px 14px; border:1px solid #ee4d2d; background:#ee4d2d; color:#fff; letter-spacing:0; }
.btn-csc-action-cart:hover { background:#d94327; color:#fff; }

@media (max-width:420px) {
  .csc-backdrop { left:8px; right:8px; }
  .csc-modal-card { width:100%; max-width:100%; padding:14px; border-radius:14px; }
  .csc-divider { margin-inline:-14px; }
  .csc-thumb-wrapper { width:68px; height:82px; }
  .csc-product-qty { margin-left:0; }
  .csc-footer { grid-template-columns:1fr 1.15fr; }
}
</style>

