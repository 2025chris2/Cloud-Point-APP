export const APP_CONFIG = {
  API_BASE: window.__APP_CONFIG__?.API_BASE || 'http://localhost:8081',
  WS_BASE: window.__APP_CONFIG__?.WS_BASE || 'ws://localhost:8081/ws',
  POTREE_BASE: window.__APP_CONFIG__?.POTREE_BASE || '/potree',
  POTREE_DATA_BASE: window.__APP_CONFIG__?.POTREE_DATA_BASE || ''
}
