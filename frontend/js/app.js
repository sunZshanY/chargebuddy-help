const {createApp,ref,computed,onMounted,watch,nextTick} = Vue;

createApp({
  setup() {
    const theme=ref('light'), modal=ref(''), dialog=ref(null), notice=ref('');
    const titles={group:'选择站点',places:'选择搜索起点',location:'使用当前位置查找充电宝？',saved:'我的收藏',help:'使用帮助'};
    const input=ref(null), keyword=ref(''), places=ref([]), busy=ref(''), error=ref('');
    const current=ref(null), origin=ref(''), stations=ref([]), selected=ref(null);
    const radius=ref(5000), filter=ref(''), hover=ref(null), list=ref(null);
    const mapBox=ref(null), mapEl=ref(null), sdk=ref(false), mapFailed=ref(false);
    const size=ref(null), delta=ref(0), saved=ref([]);
    let map, sdkReady, observer, resizeTimer, toastTimer;
    const filtered=computed(()=>{
      const term=filter.value.trim().toLowerCase();
      return stations.value.filter(s=>s.distance_m<=radius.value &&
        (s.name+' '+s.address).toLowerCase().includes(term));
    });
    const visible=computed(()=>selected.value?[selected.value]:filtered.value);
    const focus=ref(null), groupRows=ref([]), drag=ref(null);
    const layout=computed(()=>current.value && size.value ?
      streetMap(current.value,visible.value,size.value,delta.value,focus.value):null);
    const groups=computed(()=>layout.value ? groupStations(visible.value,layout.value):[]);
    function openGroup(group) {
      if(group.rows.length===1) return goDetail(group.anchor);
      groupRows.value=group.rows;
      openDialog('group');
    }
    function resetView() {
      delta.value=0;
      focus.value=null;
      drag.value=null;
    }
    let suppressTap=false;
    function blockDragClick(e) {
      if (suppressTap && e.detail>0) {
        e.preventDefault();
        e.stopPropagation();
      }
      suppressTap=false;
    }
    function startDrag(e) {
      if(!e.isPrimary || e.button!==0) return;
      suppressTap=false;
      // Capture on the original pin to preserve a tap when the pointer has not moved.
      e.target.setPointerCapture(e.pointerId);
      drag.value={id:e.pointerId,startX:e.clientX,startY:e.clientY,x:0,y:0};
    }
    function moveDrag(e) {
      const d=drag.value;
      if (!d || d.id!==e.pointerId) return;
      d.x=e.clientX-d.startX;
      d.y=e.clientY-d.startY;
    }
    function finishDrag(e) {
      const d=drag.value;
      if (!d || d.id!==e.pointerId) return;
      suppressTap=Math.hypot(d.x,d.y)>5;
      if (suppressTap) focus.value=layout.value.shifted(d.x/size.value.scale,d.y/size.value.scale);
      drag.value=null;
    }
    const format=m=>m<1000?Math.round(m)+' 米':Number((m/1000).toFixed(1))+' 公里';
    // A saved station may be opened on a later visit, without a search origin.
    function walking(s, fromSearch = false, provider = 'amap') {
      const from = fromSearch && current.value;
      if (provider === 'baidu') {
        const point=(p,name)=>'latlng:'+p.lat+','+p.lng+'|name:'+name;
        const query=new URLSearchParams({
          destination:point(s,s.name), mode:'walking', coord_type:'gcj02', output:'html', src:'ChargeBuddy'
        });
        if (from) query.set('origin',point(from,origin.value));
        return 'https://api.map.baidu.com/direction?'+query;
      }
      const start=from?'from='+from.lng+','+from.lat+','+encodeURIComponent(origin.value)+'&':'';
      return 'https://uri.amap.com/navigation?'+start+'to='+s.lng+','+s.lat+','+
        encodeURIComponent(s.name)+'&mode=walk&coordinate=gaode&src=ChargeBuddy';
    }

    function toggleTheme() {
      theme.value=theme.value==='light'?'dark':'light';
      document.documentElement.dataset.theme=theme.value;
      try { localStorage.setItem('cb-theme',theme.value); } catch {}
    }

    function openDialog(name) {
      modal.value=name;
      nextTick(()=>{
        dialog.value.showModal();
        dialog.value.scrollTop=0;
      });
    }

    const keyOf=s=>[s.name,s.lng,s.lat].join('|');
    const isSaved=s=>saved.value.some(entry=>keyOf(entry)===keyOf(s));
    function toggleSave(station) {
      const {name,address,lng,lat}=station;
      const remove=isSaved(station);
      saved.value=remove?saved.value.filter(s=>keyOf(s)!==keyOf(station)):[{name,address,lng,lat},...saved.value];
      try {
        localStorage.setItem('cb-saved',JSON.stringify(saved.value));
        notice.value=remove?'已取消收藏':'已加入我的收藏';
      } catch { notice.value='当前浏览器无法保存收藏，关闭网页后将失效'; }
      clearTimeout(toastTimer);
      toastTimer=setTimeout(()=>notice.value='',1800);
    }

    async function lookup() {
      if (busy.value) return;
      const term=keyword.value.trim();
      if (!term) {
        error.value='请输入城市和地标，或选择使用当前位置。';
        input.value.focus();
        return;
      }
      input.value.blur();
      error.value='';
      busy.value='正在搜索地点…';
      try {
        places.value=(await API.places(term)).places;
        if (places.value.length) openDialog('places');
        else error.value='没有找到该地点，请补充城市或地标名称。';
      } catch { error.value='地点搜索暂不可用，请检查网络后重试。'; }
      finally { busy.value=''; }
    }

    async function locate() {
      dialog.value.close();
      if (busy.value) return;
      error.value='';
      if (!window.isSecureContext || !navigator.geolocation) {
        error.value='请用 HTTPS 或本机地址打开以使用定位，也可直接输入地点。';
        return;
      }
      const position = accurate => new Promise((resolve,reject) =>
        navigator.geolocation.getCurrentPosition(resolve, reject, {
          enableHighAccuracy:accurate, timeout:accurate ? 10000 : 6000, maximumAge:accurate ? 0 : 30000
        }));
      busy.value='正在获取当前位置…';
      try {
        let pos;
        try {
          pos=await position(true);
        } catch (reason) {
          if (reason.code!==2 && reason.code!==3) throw reason;
          busy.value='正在尝试网络定位…';
          pos=await position(false);
        }
        const {latitude:lat,longitude:lng,accuracy}=pos.coords;
        if (!Number.isFinite(lat) || !Number.isFinite(lng) || (!lat && !lng) || accuracy>5000) {
          error.value='位置精度不足，请开启精确定位，或输入附近地标。';
          return;
        }
        await loadStations({lat,lng,gps:true,name:accuracy>200?'大致位置':'我的位置'});
      } catch (reason) {
        error.value=reason.code===1?'定位未获授权，请检查浏览器和系统权限，或手动输入地点。':
          '未获取到位置，请检查定位信号，或输入附近地标。';
      }
      finally { busy.value=''; }
    }

    async function nearby(place) {
      dialog.value.close();
      if (busy.value) return;
      try { await loadStations(place); }
      finally { busy.value=''; }
    }

    async function loadStations(place) {
      error.value='';
      busy.value='正在查找周边充电宝…';
      try {
        const data=await API.nearby(place);
        const rows=data.places.filter(s=>s.distance_m<=5000)
          .map((s,i)=>({...s,id:String(i+1)}));
        resetFilters();
        showMap();
        origin.value=place.name;
        keyword.value=place.gps?'':place.name;
        current.value=data.center;
        stations.value=rows;
        mapFailed.value=false;
        // Street maps work without a JS key. Only load the optional SDK once.
        sdkReady ||= API.health().then(c=>loadAMap(c.js_key)).catch(()=>false);
        sdkReady.then(ok=>{ if (current.value) sdk.value=ok; });
      } catch { error.value='附近站点搜索暂不可用，请稍后重试。'; }
    }

    function zoomBy(step) {
      const level=layout.value.zoom+step;
      if (level>=10 && level<=17) delta.value+=step;
    }
    function resetFilters() {
      radius.value=5000;
      filter.value='';
    }
    function showMap() {
      selected.value=null;
      hover.value=null;
      resetView();
      if (location.hash!=='#/nearby') history.replaceState(null,'','#/nearby');
      window.scrollTo(0,0);
    }
    function goDetail(s) { dialog.value.close(); location.hash='#/detail/'+s.id; }
    function home() {
      if (busy.value) return;
      showMap();
      current.value=null;
      keyword.value=error.value='';
      stations.value=[];
      resetFilters();
      map?.map.destroy();
      map=null;
      sdk.value=false;
      size.value=null;
    }
    function onHash() {
      const [,page,id]=location.hash.split('/');
      if (page==='download') { location.replace('downloads/index.html'); return; }
      if (page==='docs') openDialog('help');
      selected.value=page==='detail'?filtered.value.find(s=>s.id===id) || null:null;
      hover.value=null;
      resetView();
      window.scrollTo(0,0);
    }
    watch([radius,filter],()=>{
      if (selected.value && !filtered.value.includes(selected.value)) showMap();
      resetView();
      if (list.value) list.value.scrollTop=0;
    });
    watch(mapBox,el=>{
      observer?.disconnect();
      clearTimeout(resizeTimer);
      if(!el) return;
      observer=new ResizeObserver(([entry])=>{
        const {width,height}=entry.contentRect;
        if(width<100 || height<100)return;
        clearTimeout(resizeTimer);
        const scale=Math.min(1,1024/width,1024/height);
        resizeTimer=setTimeout(()=>{
          size.value={scale:1/scale,width:Math.round(width*scale),height:Math.round(height*scale)};
        },100);
      });
      observer.observe(el);
    });
    watch([sdk,visible,current],()=>{
      if(!current.value || !sdk.value)return;
      try{
        map ||= new LiveMap(mapEl.value,goDetail);
        map.draw(current.value,visible.value,selected.value);
      }catch{ sdk.value=false; }
    },{flush:'post'});
    onMounted(()=>{
      try {
        if(localStorage.getItem('cb-theme')==='dark') theme.value='dark';
        const entries=JSON.parse(localStorage.getItem('cb-saved')||'[]');
        if(Array.isArray(entries)) saved.value=entries.filter(s=>s?.name&&Number.isFinite(s.lat)&&Number.isFinite(s.lng));
      } catch {}
      document.documentElement.dataset.theme=theme.value;
      window.addEventListener('hashchange',onHash);
      onHash();
    });
    return {theme,toggleTheme,openDialog,dialog,modal,titles,notice,input,keyword,error,busy,
      saved,toggleSave,isSaved,keyOf,places,lookup,nearby,locate,origin,current,radius,filter,
      stations,filtered,visible,selected,hover,list,format,walking,goDetail,home,showMap,resetFilters,
      sdk,mapEl,mapBox,layout,mapFailed,zoomBy,groups,groupRows,openGroup,resetView,drag,startDrag,moveDrag,finishDrag,blockDragClick};
  }
}).mount('#app');
