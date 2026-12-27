// 高德 JS API 2.0 仅在配置后载入。失败时保留可交互的本地示意图。
function loadAMap(key) {
  if (!key) return Promise.resolve(false);
  return new Promise(resolve => {
    const script = document.createElement('script');
    const timeout = setTimeout(()=>resolve(false),8000);
    window.cbMapReady = () => {
      clearTimeout(timeout);
      resolve(!!window.AMap?.Map);
    };
    script.onerror = () => resolve(false);
    script.src = 'https://webapi.amap.com/maps?v=2.0&callback=cbMapReady&key='+encodeURIComponent(key);
    document.head.append(script);
  });
}

class LiveMap {
  constructor(el, select) {
    this.select = select;
    this.map = new AMap.Map(el,{zoom:15,resizeEnable:true});
  }
  draw(pos,rows,selected) {
    this.map.clearMap();
    const dot = document.createElement('span');
    dot.className = 'user-dot';
    const markers = [new AMap.Marker({position:[pos.lng,pos.lat],content:dot,anchor:'center'})];
    for(const s of rows) {
      const btn = document.createElement('button');
      btn.className = selected ? 'pin chosen' : 'pin';
      btn.title = s.name;
      btn.textContent = s.id;
      const pin = new AMap.Marker({position:[s.lng,s.lat],content:btn,anchor:'bottom-center'});
      pin.on('click',()=>this.select(s));
      markers.push(pin);
    }
    this.map.add(markers);
    this.map.setFitView(markers,true,[78,50,65,50],16);
  }
}

// 高德静态底图使用 GCJ-02 经纬度，按 Web Mercator 世界像素计算标记位置。
function streetMap(origin, rows, size, delta, focus) {
  const {width, height} = size;
  const mercator = p => Math.asinh(Math.tan(p.lat * Math.PI / 180)) / (2*Math.PI);
  let center = origin;
  const offset = p => [(p.lng-center.lng)/360, mercator(center)-mercator(p)];
  const pixels = z => 256 * 2**z;
  let zoom = 17;
  while (zoom > 10 && rows.some(p=>{
    const [dx,dy] = offset(p);
    return Math.abs(dx)*pixels(zoom)>width/2-42 || Math.abs(dy)*pixels(zoom)>height/2-80;
  })) zoom--;
  zoom = Math.max(10,Math.min(17,zoom+delta));
  center = focus || origin;
  const params = new URLSearchParams({lat:center.lat,lng:center.lng,width,height,zoom});
  return {
    src:'/api/amap/map?'+params, zoom,
    shifted(dx,dy){
      const lng=center.lng-360*dx/pixels(zoom);
      const lat=Math.atan(Math.sinh(2*Math.PI*(mercator(center)+dy/pixels(zoom))))*180/Math.PI;
      return {lat:Math.max(-85,Math.min(85,lat)),lng:Math.max(-180,Math.min(180,lng))};
    },
    point(p){
      const [dx,dy]=offset(p);
      return {x:dx*pixels(zoom)*size.scale,y:dy*pixels(zoom)*size.scale};
    },
    style(p){
      const [dx,dy]=offset(p);
      return {left:(50+100*dx*pixels(zoom)/width)+'%',top:(50+100*dy*pixels(zoom)/height)+'%'};
    }
  };
}

// At most 25 results. Anchor groups to actual station coordinates in distance order.
function groupStations(rows, layout) {
  const groups=[];
  for (const station of rows) {
    const {x,y}=layout.point(station);
    const group=groups.find(g=>Math.hypot(g.x-x,g.y-y)<39);
    if (group) group.rows.push(station);
    else groups.push({x,y,anchor:station,rows:[station]});
  }
  return groups;
}
