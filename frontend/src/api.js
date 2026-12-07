import axios from 'axios'
import { isInViewMode, getCurrentUser, logout } from '@/utils/auth.js'

const configuredBackend = String(import.meta.env.VITE_API_BASE_URL || '').trim().replace(/\/$/, '')
const backendOrigin = configuredBackend || ''

const api = axios.create({
  baseURL: backendOrigin,
  timeout: 20000
})

// Tự động đính kèm thông tin tài khoản người dùng đang đăng nhập vào request headers
api.interceptors.request.use((config) => {
  // Nếu nhân viên đang ở Chế độ xem: Chặn các thao tác thay đổi dữ liệu
  const method = (config.method || 'get').toLowerCase()
  if (['post', 'put', 'delete', 'patch'].includes(method)) {
    const url = config.url || ''
    const isWhitelisted = url.includes('/api/nhan-vien/login') ||
                          url.includes('/api/nhan-vien/logout') ||
                          url.includes('/api/nhan-vien/forgot-password') ||
                          url.includes('/api/payment/demo/confirm') ||
                          url.includes('/api/lich-su-ca/mo-ca') ||
                          url.includes('/api/lich-su-ca/dong-ca') ||
                          url.includes('/api/lich-su-ca/ca-hien-tai') ||
                          url.includes('/api/lich-su-ca/current') ||
                          url.includes('/api/lich-su-ca/ca-dong-gan-nhat') ||
                          url.includes('/api/lich-su-ca/last-closed') ||
                          url.includes('/api/lich-lam-viec/hom-nay')

    if (!isWhitelisted && isInViewMode()) {
      const msg = 'Bạn đang ở Chế độ xem (Chưa vào ca làm việc). Không thể thực hiện thao tác này!'
      if (typeof window !== 'undefined') {
        window.dispatchEvent(new CustomEvent('view-mode-blocked', { detail: { message: msg, url } }))
      }
      return Promise.reject(new Error(msg))
    }
  }

  // Gửi token đăng nhập (backend tự lấy id và vai trò từ token, không tin header client tự khai)
  try {
    const raw = localStorage.getItem('ff_current_user')
    if (raw) {
      const user = JSON.parse(raw)
      if (user && user.token) {
        config.headers['Authorization'] = `Bearer ${user.token}`
      }
    }
  } catch (e) {}
  return config
})

// Token hết hạn / không hợp lệ (401): đăng xuất và đưa về trang đăng nhập.
// Không đủ quyền (403): giữ nguyên trang, để màn hình hiển thị message từ backend.
api.interceptors.response.use(
  (response) => response,
  (error) => {
    const status = error?.response?.status
    const url = error?.config?.url || ''
    if (status === 401 && !url.includes('/api/nhan-vien/login') && getCurrentUser()) {
      logout()
      if (typeof window !== 'undefined' && !window.location.pathname.startsWith('/login')) {
        const redirect = encodeURIComponent(window.location.pathname + window.location.search)
        window.location.href = `/login?redirect=${redirect}`
      }
    }
    return Promise.reject(error)
  }
)

export default api
