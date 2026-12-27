// Both map queries use the web service. The AMap service key stays on the server.
async function requestJSON(path, options = {}) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 18000);
  try {
    const response = await fetch(path, {cache:'no-store', signal:controller.signal, ...options});
    if (!response.ok) throw new Error('地图服务请求失败');
    return await response.json();
  } finally {
    clearTimeout(timeout);
  }
}

const API = {
  health: () => requestJSON('/health'),
  places: keywords => requestJSON('/api/amap/places', {
    method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify({keywords})
  }),
  nearby: ({lat,lng,gps=false}) => requestJSON('/api/amap/nearby?' + new URLSearchParams({lat,lng,gps}))
};
