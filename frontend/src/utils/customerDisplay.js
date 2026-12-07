export const CUSTOMER_DISPLAY_ALIVE_KEY = 'fft-pos-customer-display-alive'
const ALIVE_TTL_MS = 70000

let customerDisplayWindow = null

export function markCustomerDisplayAlive() {
  try {
    localStorage.setItem(CUSTOMER_DISPLAY_ALIVE_KEY, String(Date.now()))
  } catch (e) {}
}

export function clearCustomerDisplayAlive() {
  try {
    localStorage.removeItem(CUSTOMER_DISPLAY_ALIVE_KEY)
  } catch (e) {}
}

export function isCustomerDisplayOpen() {
  if (customerDisplayWindow) {
    if (!customerDisplayWindow.closed) {
      return true
    }
    customerDisplayWindow = null
    clearCustomerDisplayAlive()
    return false
  }
  try {
    const raw = localStorage.getItem(CUSTOMER_DISPLAY_ALIVE_KEY)
    if (raw) {
      const ts = Number(raw)
      if (Number.isFinite(ts) && Date.now() - ts < ALIVE_TTL_MS) {
        return true
      }
    }
  } catch (e) {}
  return false
}

export function openCustomerDisplayWindow({ focus = true } = {}) {
  if (isCustomerDisplayOpen()) {
    return { opened: true, alreadyOpen: true, blocked: false }
  }

  let win = null
  try {
    win = window.open(
      '/man-hinh-khach-hang',
      'FFTCustomerDisplay',
      'width=1280,height=800,resizable=yes,scrollbars=no,status=no'
    )
  } catch (e) {
    win = null
  }

  if (!win || win.closed) {
    return { opened: false, alreadyOpen: false, blocked: true }
  }

  customerDisplayWindow = win
  markCustomerDisplayAlive()
  if (focus) {
    try {
      win.focus()
    } catch (e) {}
  }
  return { opened: true, alreadyOpen: false, blocked: false }
}
