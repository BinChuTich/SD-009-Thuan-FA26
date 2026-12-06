/**

 * Danh mục và danh sách sản phẩm trực tuyến (Tiếng Việt)

 * Đồng bộ với bộ nhận diện thương hiệu (#496883 & #d2a764)

 */



import api from '@/api'



export const CATEGORIES_CATALOG = [
  {
    id: 1,
    code: 'NAM_BASIC',
    name: 'Áo phông nam',
    count: '1 mẫu',
    desc: '100% Cotton tự nhiên thoáng mát hằng ngày',
    image: '/uploads/sp_1793539509324_05f339fd.png',
    tag: 'Yêu thích'
  },
  {
    id: 4,
    code: 'POLO',
    name: 'Áo polo',
    count: '1 mẫu',
    desc: 'Lịch lãm, chuẩn phom công sở & dạo phố',
    image: '/uploads/sp_1793532233466_34869b33.png',
    tag: 'Được mua nhiều'
  },
  {
    id: 3,
    code: 'UNISEX_OVERSIZE',
    name: 'Áo phông unisex',
    count: '1 mẫu',
    desc: 'Form rộng streetwear trẻ trung, cá tính',
    image: '/uploads/sp_1793538349993_b1bed0a5.png',
    tag: 'Xu hướng mới'
  },
  {
    id: 2,
    code: 'NU_BASIC',
    name: 'Áo phông nữ',
    count: '1 mẫu',
    desc: 'Thiết kế tôn dáng, mềm mại và trẻ trung',
    image: '/uploads/sp_1793539019833_eee91625.png',
    tag: 'Năng động'
  }
]

// Toàn bộ dữ liệu sản phẩm đồng bộ từ Admin API

export const MOCK_PRODUCTS_CATALOG = []



/**

 * Lọc danh sách sản phẩm từ API / Admin

 * Chỉ hiển thị đúng các sản phẩm thực tế được thêm từ màn Admin (đang kinh doanh trangThai = 1)

 */

export function isProductInStock(product) {
  if (!product) return false
  const stock = product.tongSoLuong != null
    ? Number(product.tongSoLuong)
    : (product.soLuongTon != null ? Number(product.soLuongTon) : 0)
  return Number.isFinite(stock) && stock > 0
}

export function getMergedProducts(apiProducts = []) {

  if (!Array.isArray(apiProducts)) return []

  return apiProducts.filter(p => p && p.tenSanPham && Number(p.trangThai ?? 1) === 1 && isProductInStock(p))

}



/**

 * Lấy chi tiết 1 sản phẩm theo ID từ API

 */

export function getProductById(id) {

  return null

}



let cachedSalesMap = null

let cacheTimestamp = 0

const CACHE_TTL_MS = 30000 // 30s cache



/**

 * Lấy bản đồ số lượng đã bán (lượt mua) thực tế theo idSanPham

 */

export async function getProductSalesMap(forceRefresh = false) {

  const now = Date.now()

  if (!forceRefresh && cachedSalesMap && (now - cacheTimestamp < CACHE_TTL_MS)) {

    return cachedSalesMap

  }



  const map = {}



  try {
    // Backend tự cộng số lượng đã bán theo sản phẩm (chỉ đơn đã xác nhận trở lên, không tính đơn hủy).
    // Trước đây trang khách tải toàn bộ hóa đơn + gọi API thống kê của admin để tự tính.
    const res = await api.get('/api/san-pham/da-ban')
    const data = res.data && typeof res.data === 'object' ? res.data : {}
    Object.keys(data).forEach(id => {
      map[id] = Number(data[id] || 0)
    })
  } catch (e) {
    console.warn('Lỗi tính lượt bán thực tế:', e)
  }



  cachedSalesMap = map

  cacheTimestamp = Date.now()

  return map

}



/**

 * Gắn thêm trường `daBan` và `soLuongDaBan` vào danh sách sản phẩm

 */

export async function attachSalesCountToProducts(products) {

  if (!Array.isArray(products) || products.length === 0) return products

  try {

    const salesMap = await getProductSalesMap()

    products.forEach(p => {

      if (p && p.id) {

        p.daBan = salesMap[p.id] || 0

        p.soLuongDaBan = salesMap[p.id] || 0

      }

    })

  } catch (e) {

    products.forEach(p => {

      if (p && p.daBan == null) {

        p.daBan = 0

        p.soLuongDaBan = 0

      }

    })

  }

  return products

}

