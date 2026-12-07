import axios from 'axios'
import { getClientToken, logoutClient } from '@/utils/taiKhoanKhachHang.js'

const configuredBackend = String(import.meta.env.VITE_API_BASE_URL || '').trim().replace(/\/$/, '')
// Mặc định gọi cùng origin để Vite/reverse proxy chuyển /api về backend.
// Không ghép hostname:8080 vì máy khách ở mạng khác không thể truy cập cổng
// backend nội bộ, khiến nút đặt hàng chờ vô hạn.
const backendOrigin = configuredBackend || ''

const api = axios.create({
  baseURL: backendOrigin,
  timeout: 20000
})

// Gửi token đăng nhập của khách hàng (nếu có) để backend biết ai đang gọi API
api.interceptors.request.use((config) => {
  const token = getClientToken()
  if (token) {
    config.headers['Authorization'] = `Bearer ${token}`
  }
  return config
})

// Token hết hạn hoặc không hợp lệ: đăng xuất khách hàng để họ đăng nhập lại
api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error?.response?.status === 401 && getClientToken()) {
      logoutClient()
    }
    return Promise.reject(error)
  }
)

export default api

