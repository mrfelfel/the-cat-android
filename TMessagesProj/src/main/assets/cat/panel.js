/* Live panel: every screen the Cat server serves, wired to CatNative.
   The bundled sample page stays for browser preview only — when the app
   bridge is present nothing below ever falls back to MK/MY samples. */
const LIVE=!!(window.CatNative&&window.CatNative.catCall);

/* ── RPC ──────────────────────────────────────────────────────────────── */
let __rpcId=0;const __rpcCb={};
function RPC(method,args){
  return new Promise((resolve,reject)=>{
    if(!LIVE){reject({code:'PREVIEW',message:'پیش‌نمایش'});return}
    const id=++__rpcId;__rpcCb[id]={resolve,reject};
    try{CatNative.catCall(id,method,JSON.stringify(args||{}))}
    catch(e){delete __rpcCb[id];reject({code:'BRIDGE',message:'ارتباط با اپ برقرار نشد'})}
  });
}
window.CatResult=function(id,ok,json){
  const cb=__rpcCb[id];if(!cb)return;delete __rpcCb[id];
  let v={};try{v=JSON.parse(json||'{}')}catch(e){}
  if(ok)cb.resolve(v);else cb.reject(v&&v.message?v:{code:'UNKNOWN',message:'خطای نامشخص'});
};

/* ── units, time, text ────────────────────────────────────────────────── */
/* Money is integer nanoton on the wire. Display only: 1 Tomo = 10^9. */
function tomo(n){
  n=Math.trunc(+n||0);if(!n)return '۰';
  const t=Math.trunc(n/1e9),f=Math.round((n%1e9)/1e6);
  return fa(f?t+'.'+String(f).padStart(3,'0').replace(/0+$/,''):String(t));
}
const toEn=s=>String(s==null?'':s)
  .replace(/[۰-۹]/g,c=>String('۰۱۲۳۴۵۶۷۸۹'.indexOf(c)))
  .replace(/[٠-٩]/g,c=>String('٠١٢٣٤٥٦٧٨٩'.indexOf(c)));
function parseTomo(s){
  s=toEn(s).replace(/[,٬\s]/g,'');
  if(!/^\d+(\.\d{1,3})?$/.test(s))return 0;
  const p=s.split('.'),d=(p[1]||'')+'000';
  return parseInt(p[0],10)*1e9+parseInt(d.slice(0,3),10);
}
const fdate=ts=>ts?new Intl.DateTimeFormat('fa-IR',{dateStyle:'short',timeStyle:'short'}).format(new Date(ts*1000)):'—';
function leftOf(endsAt){
  const sec=endsAt-Math.floor(Date.now()/1000);
  if(sec<=0)return 'تمام شده';
  const d=Math.floor(sec/86400),h=Math.floor(sec%86400/3600),m=Math.floor(sec%3600/60);
  return d?`${fa(d)} روز`:(h?`${fa(h)} ساعت`:`${fa(m)} دقیقه`);
}
const KIND=['همه','یوزرنیم','کلکسیونی','شماره'];
const STATE=['فعال','فروخته‌شده','لغوشده','منقضی','مالکیت (بدون آگهی)'];
const MODE=['قیمت ثابت','حراج'];
function nmOf(l){return l.kind===3?l.handle:(l.kind===2?l.handle:'@'+l.handle)}
function priceOf(l){return l.price>0?tomo(l.price)+' تومان':(l.state===4?'بدون قیمت':'—')}
function stateOf(l){return STATE[l.state]||'—'}
function lsub(l){
  const parts=[KIND[l.kind]||'آگهی',stateOf(l)];
  if(l.saleMode===1)parts.push('حراج'+(l.topBid?' · بالاترین '+tomo(l.topBid):''));
  else if(l.price>0)parts.push(tomo(l.price)+' تومان');
  if(l.state===0&&l.endsAt&&l.saleMode===1)parts.push('پایان '+leftOf(l.endsAt));
  return parts.join(' · ');
}

/* ── state ────────────────────────────────────────────────────────────── */
const MKT={items:[],total:0,offset:0,loading:false,done:false,err:null};
const MINV={items:[],total:0,offset:0,loading:false,done:false,err:null};
const WAL={address:'',balance:0,held:0,rows:[],next:'',done:false,loading:false,err:null,filter:'',loaded:false};
const LBD={kind:0,entries:[],loading:false,err:null,loaded:false};
const ADS={items:[],err:null,loaded:false};
const HLB={entries:[],loaded:false};
const ADM={items:[],total:0,err:null,loaded:false};
const DET={};
const USERS={};
const UNAME={list:[],loaded:false};
const SELLERS={};
let CFG_OK=false;
const KIND_MAP={'-1':0,'0':1,'1':2};   // UI chip -> server kind
const SORT_NAMES=['جدیدترین','ارزان‌ترین','گران‌ترین','نزدیک به پایان'];

function who(id){
  if(!id)return '';
  const u=USERS[id];return u&&u.name?u.name:('#'+id);
}
function cacheUsers(list){
  (list||[]).forEach(u=>{if(u&&u.id)USERS[u.id]=u});
}
async function ensureUsers(ids){
  const need=[...new Set(ids.filter(id=>id&&!USERS[id]))];
  if(!need.length)return;
  try{const r=await RPC('getUsers',{ids:need});cacheUsers(r.users||[])}catch(e){}
}
const loadMarket=(reset)=>{
  if(!LIVE)return;
  if(!reset&&(MKT.loading||MKT.done))return;
  if(reset){MKT.items=[];MKT.offset=0;MKT.done=false;MKT.err=null}
  const seq=MKT.seq=(MKT.seq||0)+1;
  MKT.loading=true;if(route==='market'&&!ST.m)lst();
  RPC('marketList',{q:ST.q||'',kind:KIND_MAP[ST.k]!==undefined?KIND_MAP[ST.k]:0,sort:ST.s,offset:MKT.offset,limit:50})
    .then(r=>{
      if(seq!==MKT.seq)return;
      const items=r.items||[];
      MKT.items=MKT.items.concat(items);MKT.total=+r.total||0;MKT.offset+=items.length;
      MKT.done=MKT.offset>=MKT.total||!items.length;MKT.err=null;
      ensureUsers(items.map(x=>x.ownerId)).then(()=>{if(seq===MKT.seq)refreshIf('market')});
    })
    .catch(e=>{if(seq===MKT.seq){MKT.err=e;MKT.done=false}})
    .finally(()=>{if(seq===MKT.seq){MKT.loading=false;refreshIf('market')}});
};
const loadMine=(reset)=>{
  if(!LIVE)return;
  if(!reset&&(MINV.loading||MINV.done))return;
  if(reset){MINV.items=[];MINV.offset=0;MINV.done=false;MINV.err=null}
  const seq=MINV.seq=(MINV.seq||0)+1;
  MINV.loading=true;refreshIf('mystore');
  RPC('myItems',{offset:MINV.offset,limit:50})
    .then(r=>{
      if(seq!==MINV.seq)return;
      const items=r.items||[];
      MINV.items=MINV.items.concat(items);MINV.total=+r.total||0;MINV.offset+=items.length;
      MINV.done=MINV.offset>=MINV.total||!items.length;MINV.err=null;
      ensureUsers(items.map(x=>x.ownerId)).then(()=>{if(seq===MINV.seq)refreshIf('mystore')});
    })
    .catch(e=>{if(seq===MINV.seq)MINV.err=e})
    .finally(()=>{if(seq===MINV.seq){MINV.loading=false;refreshIf('mystore')}});
};
function refreshIf(name){
  setTimeout(()=>{if(route===name||(name==='mystore'&&route==='market'&&ST.m))lst()},0);
}
/* Balance only — the market and store headers show it, but neither needs the
   transaction list. */
function walletSummary(){
  if(!LIVE)return;
  RPC('wallet').then(w=>{WAL.address=w.address||'';WAL.balance=+w.balance||0;WAL.held=+w.held||0;
    if(route==='market'||route==='mystore'||route==='home')lst()}).catch(()=>{});
}

/* ── shared bits ──────────────────────────────────────────────────────── */
const cover=(l)=>{
  const c=RC[Math.min(4,(l.handle||'').replace(/[^a-z0-9]/gi,'').length%5)];
  return `<div class="pl" style="--c:${c}">${l.kind===3?'#':'@'}</div>`;
};
const listRow=(l,i,onclick)=>row(
  RC[Math.min(4,(l.handle||'').length%5)],
  cover(l),
  `<span style="direction:ltr;display:inline-block">${nmOf(l)}</span>`,
  lsub(l),
  [priceOf(l),onclick||`location.hash='listing/${l.id}'`],i);
const emptyBox=(t)=>`<div class="sb" style="text-align:center;padding:44px 24px">${t}</div>`;
const errBox=(e)=>{
  if(!e)return '';
  if(e.code==='CAT_MARKET_UNAVAILABLE')return emptyBox('بازار روی این نسخه فعال نیست');
  return emptyBox(e.message||'خطای نامشخص');
};
const loadMore=(fn)=>`<button class="b g" style="margin:10px auto 24px;display:block" onclick="event.stopPropagation();(${fn})()">بیشتر</button>`;

/* ── home ─────────────────────────────────────────────────────────────── */
/* Config application without the preview page's show(): the home loader owns
   its own renders, and CatApplyConfig would schedule them again. */
function applyCfg(c){
  if(!c||typeof c!=='object')return false;
  if(Array.isArray(c.sections)&&c.sections.length){HOME.sections=c.sections;CFG_OK=true}
  if(Array.isArray(c.games)&&c.games.length)HOME.games=c.games;
  if(Array.isArray(c.charge)&&c.charge.length)HOME.charge=c.charge;
  if(c.features&&typeof c.features==='object'){
    for(const k in FEATURES){const v=c.features[k];if(typeof v==='boolean')FEATURES[k]=v}
  }
  if(c.locks&&typeof c.locks==='object'){PREMLOCK=!!c.locks.premium;STARSLOCK=!!c.locks.stars}
  return true;
}
const homeTiles=()=>{
  const t=(HOME.sections||[]).find(s=>s.t==='tiles');
  let items=t&&t.items?t.items.filter(x=>x.on!==false):[];
  const have=r=>items.some(x=>x.route===r);
  const add=[];
  const market=feat('market');
  if(!have('wallet'))add.push({route:'wallet',label:'کیف پول',icon:'wallet',on:true});
  if(market&&!have('mystore'))add.push({route:'mystore',label:'فروشگاه من',icon:'shop',on:true});
  if(market&&!have('market'))add.push({route:'market',label:'بازار',icon:'shop',on:true});
  if(!have('board'))add.push({route:'board',label:'برترین‌ها',icon:'trophy',on:true});
  if(market&&!have('myads'))add.push({route:'myads',label:'تبلیغ‌های من',icon:'tag',on:true});
  items=add.concat(items);
  return items.map((x,i)=>{
    const r=x.route==='myads'?'myads':x.route;
    return `<a class="qi glass" href="#${r}" style="--d:${i*.05}s"><i class="tc">${ic(iconFor(r,x.icon),22)}</i><span>${x.label}</span></a>`;
  }).join('');
};
const iconFor=(r,d)=>r==='wallet'?'tag':(r==='myads'?'tag':(d||'apps'));
const homeHead=()=>`<div class="wl glass">${ME.photo?`<img class="wa" src="${ME.photo}" alt="">`:av({n:ME.name||'@me'},56,'var(--ac2)')}
  <div class="tx"><div class="tt">${ME.name||''}</div><div class="sb">سطح ${fa(HUB.level||1)} · ${fa(HUB.score||0)} امتیاز</div></div>
  <div class="wlv"><div class="wlx"><b>${tomo(WAL.balance)}</b><span>تومو</span></div><div class="wlx"><b>${fa(bal)}</b><span>★ ستاره</span></div></div></div>`;
/* Ads are placements, not assets: listing ads whose listing vanished are
   hidden, never rendered as a dead card. The listing id lives in the link, not
   in ad_id (that is the promotion row). */
const adListingId=a=>{const m=/cat:\/\/listing\/(\d+)/.exec(a.link||'');return m?+m[1]:0};
function adsStrip(){
  if(!feat('market'))return '';
  if(!ADS.loaded)return '';
  const live=ADS.items.filter(a=>a.kind!==1||a._ok!==false);
  if(!live.length)return '';
  return car('آگهی شده‌ها',live.map(a=>{
    const lid=adListingId(a);
    const h=a.kind===1?(lid?('آگهی #'+lid):('#'+a.adId)):('@'+(a.handle||''));
    const f=a.link?`lnk(${JSON.stringify(a.link)})`:`toast('تبلیغ')`;
    return `<div class="sg glass" onclick="${f}"><div class="pl" style="--c:var(--ac2)">${a.kind===1?ic('tag',22):ic('users',22)}</div>
      <div class="tt" style="direction:ltr;text-align:start">${h}</div>
      <div class="sb">${a.endsAt?('تا '+fdate(a.endsAt)):''}</div></div>`;
  }).join(''));
}
function sectionsHtml(){
  // Nothing but the server's own strips: the bundled demo sections stay preview-only.
  if(!CFG_OK)return '';
  const out=[];  for(const s of (HOME.sections||[])){
    if(s.on===false||s.t==='wallet'||s.t==='tiles')continue;
    if(s.id==='ads')continue;            // the live strip replaces listing ads
    if(s.t==='car'&&s.items&&s.items.length){
      out.push(car(s.title||'',s.items.map(it=>{
        const f=it.link?`lnk(${JSON.stringify(it.link)})`:(it.listingId?`location.hash='listing/${it.listingId}'`:`toast(${JSON.stringify(it.title||'')})`);
        return `<div class="sg glass" onclick="${f}"><i class="tc">${ic('trend',22)}</i>
          <div class="tt" style="direction:ltr;text-align:start">${it.title||''}</div>
          <div class="sb">${it.sub||''}</div><div class="bd">${it.badge||''}</div></div>`;
      }).join('')));
    }
  }
  return out.join('');
}
function topStrip(){
  if(!HLB.loaded||!HLB.entries.length)return '';
  return car('برترین‌ها',HLB.entries.map((e,i)=>{
    const n=who(e.userId);
    return `<div class="sg glass" onclick="location.hash='profile/${e.userId}'"><div class="pl" style="--c:${AC[i%5]}">${ic('trophy',20)}</div>
      <div class="tt" style="direction:ltr;text-align:start">${n}</div>
      <div class="sb">رتبه ${fa(e.rank)} · ${fa(e.value)} امتیاز</div></div>`;
  }).join(''));
}
const loadHome=()=>{
  if(!LIVE)return;
  RPC('homeConfig').then(c=>{applyCfg(c);refreshIf('home')}).catch(()=>{});
  RPC('wallet').then(w=>{WAL.address=w.address||'';WAL.balance=+w.balance||0;WAL.held=+w.held||0;refreshIf('home')}).catch(()=>{});
  RPC('leaderboard',{kind:2,limit:3}).then(r=>{
    HLB.entries=(r.entries||[]).slice(0,3);HLB.loaded=true;
    ensureUsers(HLB.entries.map(e=>e.userId)).then(()=>refreshIf('home'));
  }).catch(()=>{HLB.loaded=true});
  RPC('ads',{slot:'home_ads',offset:0,limit:20}).then(a=>{
    ADS.items=(a.items||[]).slice();
    Promise.all(ADS.items.map(ad=>{
      if(ad.kind!==1)return Promise.resolve(true);
      const lid=adListingId(ad);
      if(!lid)return Promise.resolve(true);
      return RPC('marketListing',{id:lid}).then(()=>true).catch(()=>false);
    }))
      .then(oks=>{oks.forEach((ok,i)=>{ADS.items[i]._ok=ok});ADS.loaded=true;refreshIf('home')});
  }).catch(()=>{ADS.loaded=true;refreshIf('home')});
};
P.home={t:'CAT',head:()=>homeHead(),list:()=>`<div class="qg">${homeTiles()}</div>${adsStrip()}${topStrip()}${sectionsHtml()}`,
  tab:()=>{loadHome()}};

/* ── market ───────────────────────────────────────────────────────────── */
const marketHead=()=>`<div id="st">${stat([[fa(MKT.total),'آگهی','var(--fg)'],[tomo(WAL.balance),'موجودی تومو','var(--fg)']])}</div>
  ${seg(['بازار','دارایی‌های من'],'m')}
  <div id="fl"><div class="fr"><input class="in" id="q" placeholder="جستجوی نام" value="${(ST.q||'').replace(/"/g,'&quot;')}" oninput="clearTimeout(this._);this._=setTimeout(()=>{ST.q=this.value.trim();loadMarket(true);lst()},300)">
  ${btn(SORT_NAMES[ST.s]||SORT_NAMES[0],'var(--fg)','sr(this)',1)}</div>
  <div class="cp">${['همه','یوزرنیم','کلکسیونی'].map((x,i)=>{const k=i-1;return `<b class="${ST.k==k?'on':''}" onclick="ST.k=${k};document.querySelectorAll('.cp b').forEach((c,j)=>c.classList.toggle('on',j==${i}));loadMarket(true);lst()">${x}</b>`}).join('')}</div></div>`;
function marketBody(){
  if(!feat('market'))return emptyBox('بازار در این نسخه فعال نیست');
  if(ST.m)return mineBody();
  if(!LIVE)return emptyBox('نمایش زنده فقط داخل اپ');
  if(MKT.err)return errBox(MKT.err);
  if(!MKT.items.length)return MKT.loading?emptyBox('در حال بارگذاری…'):emptyBox('موردی برای فروش نیست');
  const rows=MKT.items.map((l,i)=>listRow(l,i)).join('');
  return rows+(MKT.done?'':loadMore('nextMarket'));
}
P.market={t:'بازار',head:marketHead,list:marketBody,tab:()=>{const fl=$('#fl');if(fl)fl.style.display=ST.m?'none':'';walletSummary();if(ST.m)loadMine();else loadMarket()}};
window.nextMarket=()=>loadMarket();

/* ── my store ─────────────────────────────────────────────────────────── */
function mineBody(){
  if(!feat('market'))return emptyBox('بازار در این نسخه فعال نیست');
  if(!LIVE)return emptyBox('نمایش زنده فقط داخل اپ');
  if(MINV.err)return errBox(MINV.err);
  if(!MINV.items.length)return MINV.loading?emptyBox('در حال بارگذاری…'):emptyBox('هنوز دارایی‌ای نداری');
  const rows=MINV.items.map((l,i)=>listRow(l,i)).join('');
  return rows+(MINV.done?'':loadMore('nextMine'));
}
window.nextMine=()=>loadMine();
const storeHead=()=>`${stat([[fa(MINV.total),'دارایی','var(--fg)'],[tomo(WAL.balance),'قابل خرج','var(--fg)'],[tomo(WAL.held),'در گرو','var(--fg)']])}
  <div class="card shb"><div class="fr" style="gap:8px"><button class="b p" onclick="location.hash='surrender'">تسلیم یوزرنیم</button><button class="b g" onclick="location.hash='wallet'">کیف پول</button></div><div class="note">مالکیت‌های بدون آگهی (ردیف «مالکیت») را باز کن تا فروش یا حراج بگذاری.</div></div>`;
P.mystore={t:'فروشگاه من',head:()=>{loadMine();return storeHead()},list:mineBody,tab:()=>{loadMine();loadWallet(true)}};

/* ── listing ──────────────────────────────────────────────────────────── */
const hashArg=()=>{const p=location.hash.replace(/^#/,'').split('/');return p.length>1?p[1]:''};
function loadListing(id){
  if(!LIVE||!id)return;
  RPC('marketListing',{id:+id})
    .then(l=>{l._loaded=true;l._step=l._step||0;if(DET[id])l._step=DET[id]._step||0;DET[id]=l;
      ensureUsers([l.ownerId]).then(()=>{if(route==='listing')lst()});
      if(route==='listing')lst()})
    .catch(e=>{DET[id]={_err:e};if(route==='listing')lst()});
}
function detailBody(){
  if(!feat('market'))return emptyBox('بازار در این نسخه فعال نیست');
  if(!LIVE)return emptyBox('نمایش زنده فقط داخل اپ');
  const id=hashArg(),l=DET[id];
  if(!l)return emptyBox('در حال بارگذاری…');
  if(l._err)return errBox(l._err);
  const mine=l.ownerId&&ME.id&&l.ownerId===ME.id;
  const owner=mine?'شما':(l.ownerId?who(l.ownerId):'—');
  const vals=l.saleMode===1
    ? `<div class="vals shb"><div class="val">${ic('trend',14)}<b>${l.topBid?tomo(l.topBid):'—'}</b><i>بالاترین پیشنهاد</i></div><div class="val">${ic('users',14)}<b>${fa(l.bidCount)}</b><i>پیشنهاد</i></div>${l.myBid?`<div class="val">${ic('tag',14)}<b>${tomo(l.myBid)}</b><i>پیشنهاد شما</i></div>`:''}</div>`
    : `<div class="vals shb"><div class="val">${ic('tag',14)}<b>${l.price?tomo(l.price):'—'}</b><i>تومان</i></div></div>`;
  const offers=(l.offers||[]).length
    ? `<div class="sect"><span>پیشنهادها</span><span>${fa(l.offers.length)}</span></div><div class="card">${l.offers.map(o=>`<div class="of${o.me?' me':''}">${av({n:(o.handle||'@')[0]},30,o.me?'var(--ac)':'var(--f3)')}<div class="nm">${o.handle||''}<div class="wh">${o.ago||''}</div></div><div class="am">${tomo(o.amount)}<span style="color:var(--mu);font-size:10.5px"> تومو</span></div></div>`).join('')}</div>`
    : `<div class="empty">هنوز پیشنهادی ثبت نشده</div>`;
  const cd=l.saleMode===1&&l.endsAt?`<div class="fact"><span>پایان حراج</span><b><span class="cd" data-ends="${l.endsAt}">${leftOf(l.endsAt)}</span> · ${fdate(l.endsAt)}</b></div>`:'';
  const facts=`<div class="card">${l.ownerId?`<div class="fact"><span>مالک</span><div class="who" onclick="${mine?'':`location.hash='profile/${l.ownerId}'`}">${av({n:(owner||'?')[0]},26,'var(--ac2)')}<b>${owner}</b></div></div>`:''}
    <div class="fact"><span>وضعیت</span><b>${stateOf(l)}</b></div>
    <div class="fact"><span>نوع</span><b>${MODE[l.saleMode]||MODE[0]}</b></div>${cd}
    ${l.price?`<div class="fact"><span>قیمت</span><b>${tomo(l.price)} تومان</b></div>`:''}</div>`;
  return `<div class="card shb"><div class="who">${av({n:(nmOf(l)||'@')[0]},56,'var(--ac2)')}<b style="font-size:19px;direction:ltr;display:inline-block">${nmOf(l)}</b></div>
    <div class="sb" style="margin-top:6px">${lsub(l)}</div></div>${vals}${facts}${actionsHtml(l,mine)}<div class="sect"><span>پیشنهاد دیگران</span><span>${(l.offers||[]).length?fa(l.offers.length)+' پیشنهاد':'—'}</span></div>${offers}`;
}
function actionsHtml(l,mine){
  if(l.state===4&&mine)return sellForm(l);
  if(l.state!==0)return `<div class="note">این آگهی ${STATE[l.state]||'پایان یافته'} است.</div><div class="fr" style="margin-top:8px"><button class="b g" onclick="history.back()">بازگشت</button></div>`;
  if(mine)return `<div class="acts"><button class="b g" onclick="actCancel(${l.id})">${l._step?'لغو کن':'لغو فروش'}</button></div>${l._step?'<div class="note">لغو، آگهی را می‌بندد و آیتم برمی‌گردد.</div>':''}`;
  if(l.saleMode===1&&l.endsAt&&l.endsAt*1000<Date.now())return `<div class="note">زمان این حراج تمام شده؛ تسویه را دفتر انجام می‌دهد.</div><div class="fr" style="margin-top:8px"><button class="b g" onclick="history.back()">بازگشت</button></div>`;
  if(l.saleMode===1){
    let h=`<div class="acts"><button class="b p" onclick="bidOpen(${l.id})">ثبت پیشنهاد</button>`;
    if(l.myBid)h+=`<button class="b g" onclick="actWithdraw(${l.id})">پس گرفتن پیشنهاد (${tomo(l.myBid)})</button>`;
    h+='</div>';
    if(l._bid)h+=`<div class="bidrow"><input class="in" id="bi" type="number" inputmode="decimal" placeholder="${l.topBid?('بیشتر از '+tomo(l.topBid)):('حداقل '+tomo(l.price))}"><button class="b p" onclick="actBid(${l.id})" style="padding:13px 20px">ثبت</button></div>`;
    return h;
  }
  return `<div class="acts"><button class="b p" onclick="actBuy(${l.id})">${l._step?'تأیید خرید':'خرید با '+tomo(l.price)+' تومان'}</button></div>${l._step?'<div class="note">پول از موجودی تومو کم می‌شود؛ کارمزد را دفتر حساب می‌کند.</div>':''}`;
}
function sellForm(l){
  const days=l._days||1;
  const auction=l._auction;
  return `<div class="acts">${l._step?`<button class="b p" onclick="actSell(${l.id})">${auction?'ثبت حراج':'ثبت آگهی'}</button>`:`<button class="b p" onclick="sellOpen(${l.id})">فروش / حراج</button>`}</div>
  ${l._step?`<input class="in" id="pp" type="number" inputmode="decimal" placeholder="قیمت به تومو" value="${l._price||''}" oninput="DET[${l.id}]._price=this.value">
    <div class="cp"><b class="${auction?'':'on'}" onclick="sellMode(${l.id},false)">قیمت ثابت</b><b class="${auction?'on':''}" onclick="sellMode(${l.id},true)">حراج</b></div>
    ${auction?`<div class="cp">${[1,3,7].map(d=>`<b class="${days==d?'on':''}" onclick="sellDays(${l.id},${d})">${fa(d)} روز</b>`).join('')}</div>`:''}`:''}`;
}
window.sellOpen=id=>{DET[id]._step=1;lst()};
window.sellMode=(id,a)=>{DET[id]._auction=a;lst()};
window.sellDays=(id,d)=>{DET[id]._days=d;lst()};
window.bidOpen=id=>{DET[id]._bid=true;lst();const i=$('#bi');if(i)i.focus()};
window.actBuy=id=>{
  const l=DET[id];if(!l)return;
  if(!l._step){l._step=1;lst();return}
  l._step=0;RPC('buy',{id:+id}).then(()=>{toast('خرید انجام شد');loadWallet(true);loadMarket(true);loadMine(true);loadListing(id)}).catch(e=>toast(e.message||'خرید انجام نشد'));
};
window.actCancel=id=>{
  const l=DET[id];if(!l)return;
  if(!l._step){l._step=1;lst();return}
  l._step=0;RPC('cancelListing',{id:+id}).then(()=>{toast('آگهی لغو شد');loadMine(true);loadMarket(true);loadListing(id)}).catch(e=>toast(e.message||'لغو نشد'));
};
window.actBid=id=>{
  const v=parseTomo($('#bi')?$('#bi').value:'');
  if(v<=0)return toast('مبلغ پیشنهاد را وارد کن');
  RPC('bid',{id:+id,amount:v}).then(()=>{toast('پیشنهاد ثبت شد');DET[id]._bid=false;loadWallet(true);loadListing(id)}).catch(e=>toast(e.message||'پیشنهاد ثبت نشد'));
};
window.actWithdraw=id=>{
  RPC('withdraw',{id:+id}).then(()=>{toast('پیشنهاد پس گرفته شد');loadWallet(true);loadListing(id)}).catch(e=>toast(e.message||'پس گرفته نشد'));
};
window.actSell=id=>{
  const l=DET[id];if(!l)return;
  const price=parseTomo($('#pp')?$('#pp').value:'');
  if(price<=0)return toast('قیمت را وارد کن');
  const endsAt=l._auction?Math.floor(Date.now()/1000)+(l._days||1)*86400:0;
  RPC('sell',{id:+id,price,saleMode:l._auction?1:0,endsAt}).then(n=>{toast(l._auction?'حراج ثبت شد':'آگهی ثبت شد');DET[id]=n;DET[id]._loaded=true;loadMine(true);loadMarket(true);lst()}).catch(e=>toast(e.message||'ثبت نشد'));
};
P.listing={t:'آگهی',head:()=>'',list:detailBody,tab:()=>{loadListing(hashArg())}};

/* ── a seller's store ─────────────────────────────────────────────────── */
const STORE={id:0,items:[],err:null,loading:false,done:false,offset:0,total:0};
function loadStore(id){
  if(!LIVE||!id)return;
  const same=STORE.id===+id;
  if(!same){STORE.id=+id;STORE.items=[];STORE.offset=0;STORE.done=false;STORE.err=null}
  else if(STORE.loading||STORE.done)return;
  const seq=STORE.seq=(STORE.seq||0)+1;
  STORE.loading=true;
  RPC('marketList',{q:'',kind:0,sort:0,offset:STORE.offset,limit:50,sellerId:+id})
    .then(r=>{
      if(seq!==STORE.seq)return;
      const items=r.items||[];STORE.items=STORE.items.concat(items);STORE.total=+r.total||0;STORE.offset+=items.length;STORE.done=STORE.offset>=STORE.total||!items.length;STORE.err=null;
      ensureUsers([+id].concat(items.map(x=>x.ownerId))).then(()=>{if(seq===STORE.seq&&route==='store')lst()})
    })
    .catch(e=>{if(seq===STORE.seq)STORE.err=e})
    .finally(()=>{if(seq===STORE.seq){STORE.loading=false;if(route==='store')lst()}});
}
const storeBody=()=>{
  if(!feat('market'))return emptyBox('بازار در این نسخه فعال نیست');
  if(!LIVE)return emptyBox('نمایش زنده فقط داخل اپ');
  if(STORE.err)return errBox(STORE.err);
  if(!STORE.items.length)return STORE.loading?emptyBox('در حال بارگذاری…'):emptyBox('این فروشگاه خالی است');
  return `<div class="card shb"><div class="who">${av({n:(who(STORE.id)||'?')[0]},40,'var(--ac2)')}<b>${who(STORE.id)}</b></div><div class="sb">${fa(STORE.total)} آگهی</div></div>`+
    STORE.items.map((l,i)=>listRow(l,i)).join('')+(STORE.done?'':loadMore('nextStore'));
};
window.nextStore=()=>loadStore(STORE.id);
P.store={t:'فروشگاه',head:()=>'',list:storeBody,tab:()=>{loadStore(hashArg())}};

/* ── wallet ───────────────────────────────────────────────────────────── */
function loadWallet(reset){
  if(!LIVE)return;
  if(!reset&&(WAL.loading||WAL.done))return;
  if(reset){WAL.rows=[];WAL.next='';WAL.done=false;WAL.err=null;WAL.loaded=false}
  const seq=WAL.seq=(WAL.seq||0)+1;
  WAL.loading=true;
  RPC('wallet').then(w=>{if(seq!==WAL.seq)return;WAL.address=w.address||'';WAL.balance=+w.balance||0;WAL.held=+w.held||0;refreshIf('wallet')}).catch(e=>{if(seq===WAL.seq)WAL.err=e});
  const f=WAL.filter;
  RPC('transactions',{inbound:f==='in',outbound:f==='out',offset:WAL.next,limit:50})
    .then(t=>{if(seq!==WAL.seq)return;WAL.rows=WAL.rows.concat(t.items||[]);WAL.next=t.nextOffset||'';WAL.done=!WAL.next;WAL.err=null;WAL.loaded=true})
    .catch(e=>{if(seq===WAL.seq){WAL.err=e;WAL.loaded=true}})
    .finally(()=>{if(seq===WAL.seq){WAL.loading=false;refreshIf('wallet')}});
}
const walletHead=()=>`<div class="wl glass"><div class="tx"><div class="tt">کیف پول تومو</div><div class="sb" style="direction:ltr;text-align:start;font-size:10.5px">${WAL.address||'بدون آدرس'}</div></div>
  <div class="wlv"><div class="wlx"><b>${tomo(WAL.balance)}</b><span>قابل خرج</span></div><div class="wlx"><b>${tomo(WAL.held)}</b><span>در گرو</span></div></div></div>
  <div class="fr" style="margin:10px 0"><button class="b p" onclick="location.hash='transfer'" style="flex:1">انتقال تومو</button></div>
  ${seg(['همه','ورودی','خروجی'],'w')}`;
function walletBody(){
  if(!LIVE)return emptyBox('نمایش زنده فقط داخل اپ');
  if(WAL.err)return WAL.err.code==='WALLET_UNAVAILABLE'?emptyBox('کیف پولت هنوز ساخته نشده'):errBox(WAL.err);
  if(!WAL.loaded)return emptyBox('در حال بارگذاری…');
  if(!WAL.address&&!WAL.balance&&!WAL.held)return emptyBox('کیف پول ساخته نشده');
  if(!WAL.rows.length)return emptyBox('تراکنشی در این فیلتر نیست');
  const rows=WAL.rows.map((t,i)=>{
    const c=t.incoming?'var(--ac2)':'var(--f3)';
    const sign=t.incoming?'+':'−';
    const peer=t.peerName||t.address||'';
    return row(c,`<div class="pl" style="--c:${c}">${ic(t.incoming?'trend':'tag',20)}</div>`,
      `<span style="direction:ltr;display:inline-block">${peer||(t.incoming?'ورودی':'خروجی')}</span>`,
      `${fdate(t.date)}${t.comment?' · '+t.comment:''}${t.failed?' · ناموفق':''}`,
      [`${sign}${tomo(t.amount)}<small>تومو</small>`,''],i);
  }).join('');
  return `<div class="card"><div class="fact"><span>آدرس</span><b style="direction:ltr;font-size:11px">${WAL.address||'—'}</b></div><div class="fact"><span>قابل خرج</span><b>${tomo(WAL.balance)} تومو</b></div><div class="fact"><span>در گرو پیشنهادها</span><b>${tomo(WAL.held)} تومو</b></div></div>`+rows+(WAL.done?'':loadMore('nextTx'));
}
window.nextTx=()=>loadWallet();
P.wallet={t:'کیف پول',head:walletHead,list:walletBody,tab:()=>{if(!WAL.loaded)loadWallet(true)},};
// filter segment reuses sg(): ST.w changes, then reload from the top.
const _sg=window.sg||sg;
window.sg=function(k,i,el){
  _sg(k,i,el);
  if(k==='w'){WAL.filter=['','in','out'][i];WAL.rows=[];WAL.next='';WAL.done=false;WAL.loaded=false;loadWallet(true)}
};

/* transfer page */
const TR={step:0};
function transferBody(){
  if(!LIVE)return emptyBox('نمایش زنده فقط داخل اپ');
  return `<div class="card shb"><div class="ttf">انتقال تومو</div>
    <input class="in" id="tu" placeholder="گیرنده: @username یا شناسه عددی" ${TR.step?'disabled':''}>
    <input class="in" id="ta" type="number" inputmode="decimal" placeholder="مبلغ به تومو" ${TR.step?'disabled':''}>
    <input class="in" id="tc" placeholder="توضیح (اختیاری)" ${TR.step?'disabled':''}>
    <button class="b ${TR.step?'p':'g'}" onclick="actTransfer()" style="margin-top:12px">${TR.step?'تأیید و ارسال':'ادامه'}</button>
    ${TR.step?`<div class="note">به ${TR.to} · ${tomo(TR.amount)} تومو${TR.comment?' · '+TR.comment:''}</div>`:''}
    <div class="note">انتقال داخلی است؛ شبکه‌ای در کار نیست. انتقال به خودت انجام نمی‌شود.</div></div>`;
}
P.transfer={t:'انتقال',head:()=>'',list:transferBody,tab:()=>{}};
window.actTransfer=()=>{
  if(TR.step===0){
    const to=($('#tu')&&$('#tu').value||'').trim();
    const amt=parseTomo($('#ta')&&$('#ta').value||'');
    if(!to)return toast('گیرنده را وارد کن');
    if(amt<=0)return toast('مبلغ را وارد کن');
    TR.to=to;TR.amount=amt;TR.comment=($('#tc')&&$('#tc').value||'').trim();TR.step=1;lst();return;
  }
  const args={amount:TR.amount,comment:TR.comment||''};
  if(/^\d+$/.test(TR.to))args.toUserId=+TR.to;else args.toUsername=TR.to.replace(/^@/,'');
  RPC('transfer',args).then(()=>{toast('انتقال انجام شد');TR.step=0;WAL.loaded=false;WAL.rows=[];WAL.next='';WAL.done=false;location.hash='wallet'}).catch(e=>{TR.step=0;toast(e.message||'انتقال انجام نشد');lst()});
};

/* ── leaderboard ──────────────────────────────────────────────────────── */
function loadBoard(){
  if(!LIVE)return;
  const kind=ST.b,seq=LBD.seq=(LBD.seq||0)+1;
  LBD.loading=true;
  RPC('leaderboard',{kind,limit:50})
    .then(r=>{
      if(seq!==LBD.seq)return null;
      LBD.entries=r.entries||[];LBD.kind=+r.kind||0;LBD.err=null;LBD.loaded=true;
      return ensureUsers(LBD.entries.map(e=>e.userId));
    })
    .then(()=>{if(seq===LBD.seq&&route==='board')lst()})
    .catch(e=>{if(seq===LBD.seq){LBD.err=e;LBD.loaded=true}})
    .finally(()=>{if(seq===LBD.seq){LBD.loading=false;if(route==='board')lst()}});
}
const boardHead=()=>`${seg(['خرج‌کرده','موجودی استارز','امتیاز'],'b')}`;
function boardBody(){
  if(!LIVE)return emptyBox('نمایش زنده فقط داخل اپ');
  if(LBD.err)return errBox(LBD.err);
  if(!LBD.loaded)return emptyBox('در حال بارگذاری…');
  if(!LBD.entries.length)return emptyBox('جدول خالی است');
  const unit=ST.b===0?'ستاره':(ST.b===1?'ستاره':'امتیاز');
  return LBD.entries.map((e,i)=>row(RC[Math.min(4,i%5)],
    i<3?`<div class="vl" style="width:26px;text-align:center;color:var(--mu)">${fa(e.rank)}</div>${av({n:(who(e.userId)||'#')[0]},42,AC[i%5])}`:`<div class="vl" style="color:var(--mu);width:26px;text-align:center">${fa(e.rank)}</div>${av({n:(who(e.userId)||'#')[0]},42,AC[i%5])}`,
    `<span style="direction:ltr;display:inline-block">${who(e.userId)}</span>`,
    '',
    [`${fa(e.value)}<small>${unit}</small>`,`location.hash='profile/${e.userId}'`],i)).join('');
}
P.board={t:'برترین‌ها',head:boardHead,list:boardBody,tab:()=>{loadBoard()}};

/* ── profile card ─────────────────────────────────────────────────────── */
const PROF={id:0,err:null,loaded:false,data:null};
function loadProfile(arg){
  if(!LIVE)return;
  const numeric=/^\d+$/.test(String(arg||''));
  if(!arg&&ME.id){go(ME.id);return}
  const go=(id)=>{
    PROF.id=id;
    Promise.all([RPC('appProfile',{userId:id}),id?RPC('resolveUser',{userId:id}).catch(()=>null):Promise.resolve(null)])
      .then(([p,u])=>{
        PROF.data=p;PROF.err=null;PROF.loaded=true;
        if(u){USERS[u.id]=u;PROF.user=u}
        else if(id){PROF.user=USERS[id]||null}
        if(id&&!PROF.user)return ensureUsers([id]);
      })
      .catch(e=>{PROF.err=e;PROF.loaded=true})
      .finally(()=>{if(route==='profile')lst()});
  };
  if(numeric){go(+arg);return}
  RPC('resolveUser',{username:String(arg||'').replace(/^@/,'')}).then(u=>{USERS[u.id]=u;go(u.id)}).catch(e=>{PROF.err=e;PROF.loaded=true;if(route==='profile')lst()});
}
function profileBody(){
  if(!LIVE)return emptyBox('نمایش زنده فقط داخل اپ');
  if(PROF.err)return errBox(PROF.err);
  if(!PROF.loaded)return emptyBox('در حال بارگذاری…');
  const p=PROF.data||{},u=PROF.user||USERS[p.userId]||{};
  const name=u.name||(p.userId?'#'+p.userId:'شما');
  const mine=p.userId&&ME.id&&p.userId===ME.id;
  return `<div class="card shb"><div class="who">${av({n:(name||'?')[0]},56,'var(--ac2)')}<div><b style="font-size:18px">${name}</b>${u.username?`<div class="sb" style="direction:ltr">@${u.username}</div>`:''}</div></div>
    <div class="stats" style="margin-top:14px">${stat([[fa(p.starsBalance||0),'ستاره','var(--fg)'],[fa(p.score||0),'امتیاز','var(--fg)'],[fa(p.wins||0),'برد','var(--fg)']])}</div>
    ${p.userId?`<div class="fr" style="margin-top:12px"><button class="b g" onclick="location.hash='store/${p.userId}'">فروشگاه این کاربر</button></div>`:''}
    ${mine?'<div class="note">کارت پروفایل خودت</div>':''}</div>`;
}
P.profile={t:'پروفایل',head:()=>'',list:profileBody,tab:()=>{loadProfile(hashArg())}};

/* ── my ads ───────────────────────────────────────────────────────────── */
function loadMyAds(){
  if(!LIVE)return;
  RPC('myAds').then(r=>{ADM.items=r.items||[];ADM.total=+r.total||0;ADM.err=null;ADM.loaded=true})
    .catch(e=>{ADM.err=e;ADM.loaded=true})
    .finally(()=>{if(route==='myads')lst()});
}
const adKind=a=>a.kind===1?'تبلیغ آگهی':'تبلیغ پروفایل';
const adName=a=>{const lid=adListingId(a);return a.kind===1?(lid?('آگهی #'+lid):('#'+a.adId)):('@'+(a.handle||''))};
const PAUSED={};
function myAdsBody(){
  if(!feat('market'))return emptyBox('خرید تبلیغ در این نسخه فعال نیست');
  if(!LIVE)return emptyBox('نمایش زنده فقط داخل اپ');
  if(ADM.err)return errBox(ADM.err);
  if(!ADM.loaded)return emptyBox('در حال بارگذاری…');
  const top=`<div class="fr" style="margin-bottom:10px"><button class="b p" onclick="location.hash='adbuy'" style="flex:1">خرید تبلیغ</button></div>`;
  if(!ADM.items.length)return top+emptyBox('هنوز تبلیغی نخریده‌ای');
  return top+ADM.items.map((a,i)=>{
    const live=a.endsAt*1000>Date.now()&&!PAUSED[a.adId];
    return row('var(--ac2)',`<div class="pl" style="--c:var(--ac2)">${ic('tag',20)}</div>`,
      adName(a),`${adKind(a)} · ${live?('تا '+fdate(a.endsAt)):(PAUSED[a.adId]?'متوقف شده':'پایان‌یافته')} · ${tomo(a.spendTomo)} تومو`,
      [btn(live?'لغو':'—','var(--f3)',`actCancelAd(${a.adId})`,!live),''],i);
  }).join('');
}
window.actCancelAd=id=>{RPC('cancelAd',{adId:+id}).then(()=>{PAUSED[id]=1;toast('تبلیغ متوقف شد');loadMyAds();ADS.loaded=false;}).catch(e=>toast(e.message||'لغو نشد'))};
P.myads={t:'تبلیغ‌های من',head:()=>'',list:myAdsBody,tab:()=>{loadMyAds()}};

/* buy ad */
const BUY={step:0,kind:0};
function buyAdBody(){
  if(!feat('market'))return emptyBox('خرید تبلیغ در این نسخه فعال نیست');
  if(!LIVE)return emptyBox('نمایش زنده فقط داخل اپ');
  return `<div class="card shb"><div class="ttf">خرید تبلیغ خانه</div>
    <div class="cp"><b class="${BUY.kind===0?'on':''}" onclick="BUY.kind=0;lst()">پروفایل</b><b class="${BUY.kind===1?'on':''}" onclick="BUY.kind=1;lst()">آگهی بازار</b></div>
    ${BUY.kind===0?`<input class="in" id="ah" placeholder="@username پروفایل" ${BUY.step?'disabled':''}>`:
      `<input class="in" id="al" type="number" placeholder="شناسه آگهی (id)" ${BUY.step?'disabled':''}>`}
    <input class="in" id="ad" type="number" inputmode="numeric" placeholder="تعداد روز (۱ تا ۳۶۵)" value="${BUY.days||1}" ${BUY.step?'disabled':''}>
    <button class="b ${BUY.step?'p':'g'}" onclick="actBuyAd()" style="margin-top:12px">${BUY.step?'تأیید و پرداخت':'ادامه'}</button>
    ${BUY.step?`<div class="note">${BUY.kind===0?('پروفایل @'+BUY.handle):('آگهی #'+BUY.listingId)} · ${fa(BUY.days)} روز</div>`:''}
    <div class="note">مبلغ واقعی را سرور حساب می‌کند و در «تبلیغ‌های من» دیده می‌شود. لغو یعنی توقف؛ پول برنمی‌گردد.</div></div>`;
}
P.adbuy={t:'خرید تبلیغ',head:()=>'',list:buyAdBody,tab:()=>{}};
window.actBuyAd=()=>{
  if(BUY.step===0){
    BUY.handle=($('#ah')&&$('#ah').value||'').trim().replace(/^@/,'');
    BUY.listingId=parseInt(toEn(($('#al')&&$('#al').value)||'0'),10)||0;
    BUY.days=parseInt(toEn(($('#ad')&&$('#ad').value)||'1'),10)||1;
    if(BUY.kind===0&&!BUY.handle)return toast('نام پروفایل را وارد کن');
    if(BUY.kind===1&&!BUY.listingId)return toast('شناسه آگهی را وارد کن');
    if(BUY.days<1||BUY.days>365)return toast('تعداد روز باید بین ۱ و ۳۶۵ باشد');
    BUY.step=1;lst();return;
  }
  RPC('buyAd',{kind:BUY.kind,handle:BUY.kind===0?BUY.handle:'',listingId:BUY.kind===1?BUY.listingId:0,days:BUY.days})
    .then(a=>{toast('تبلیغ خریداری شد · '+tomo(a.spendTomo)+' تومو');BUY.step=0;ADM.loaded=false;ADS.loaded=false;loadMyAds();location.hash='myads'})
    .catch(e=>{BUY.step=0;toast(e.message||'خرید تبلیغ نشد');lst()});
};

/* ── surrender username ───────────────────────────────────────────────── */
const SURR={step:0,username:'',price:0};
function loadUsernames(){
  if(!LIVE)return;
  RPC('myUsernames').then(r=>{UNAME.list=r.usernames||[];UNAME.loaded=true;if(route==='surrender')lst()}).catch(()=>{UNAME.loaded=true});
}
function surrenderBody(){
  if(!feat('market'))return emptyBox('تسلیم یوزرنیم در این نسخه فعال نیست');
  if(!LIVE)return emptyBox('نمایش زنده فقط داخل اپ');
  const un=hashArg();
  if(!un){
    if(!UNAME.loaded)return emptyBox('در حال بارگذاری…');
    if(!UNAME.list.length)return emptyBox('یوزرنیمی برای تسلیم نداری');
    return UNAME.list.map((u,i)=>row('var(--ac2)',`<div class="pl" style="--c:var(--ac2)">@</div>`,`@${u}`,'تسلیم و فروش',[btn('انتخاب','var(--ac2)',`location.hash='surrender/${u}'`)],i)).join('');
  }
  if(SURR.username!==un){SURR.username=un;SURR.step=0;SURR.price=0}
  return `<div class="card shb"><div class="ttf">تسلیم @${un}</div>
    <div class="note" style="margin-top:6px">یوزرنیم از پروفایل برداشته می‌شود و به‌صورت آگهی قیمت ثابت در بازار می‌آید. تا فروش نرفته، با لغو آگهی به دارایی‌ها برمی‌گردد.</div>
    <input class="in" id="sp" type="number" inputmode="decimal" placeholder="قیمت به تومو" ${SURR.step?'disabled':''}>
    ${SURR.step?`<div class="note">قیمت: ${tomo(SURR.price)} تومو</div>`:''}
    <button class="b ${SURR.step?'p':'g'}" onclick="actSurrender()" style="margin-top:12px">${SURR.step?'تأیید نهایی':'ادامه'}</button>
    ${SURR.step?'<div class="note">این کار قابل بازگشت نیست تا آگهی را لغو کنی.</div>':''}</div>`;
}
window.actSurrender=()=>{
  if(SURR.step===0){
    const p=parseTomo($('#sp')&&$('#sp').value||'');
    if(p<=0)return toast('قیمت را وارد کن');
    SURR.price=p;SURR.step=1;lst();return;
  }
  RPC('surrender',{username:SURR.username,price:SURR.price})
    .then(l=>{toast('یوزرنیم لیست شد');SURR.step=0;loadMine(true);loadMarket(true);UNAME.loaded=false;location.hash='listing/'+l.id})
    .catch(e=>{SURR.step=0;toast(e.message||'تسلیم نشد');lst()});
};
P.surrender={t:'تسلیم یوزرنیم',head:()=>'',list:surrenderBody,tab:()=>{loadUsernames()}};

/* ── push ─────────────────────────────────────────────────────────────── */
/* The update says what happened; every visible copy is re-read, never patched. */
window.CatMarketUpdate=function(u){
  if(!u)return;
  const t=+u.type||0;
  if(route==='home')loadHome();
  if(route==='market'&&!ST.m)loadMarket(true);
  if(route==='mystore'||(route==='market'&&ST.m))loadMine(true);
  if(route==='listing'&&(+hashArg()==+u.listingId))loadListing(u.listingId);
  if(route==='store')loadStore(STORE.id);
  if(t===1||t===3||t===2||t===4){loadWallet(true)}
  if(t===0||t===5){loadMine(true)}
};

/* ── routing glue ─────────────────────────────────────────────────────── */
/* In-app, a listing is a page with real data — the sample sheet is preview-only. */
if(LIVE){
  window.op=id=>{location.hash='listing/'+id};
  /* Sort is server-side: cycling it re-reads from offset 0. */
  window.sr=function(b){ST.s=(ST.s+1)%4;if(b)b.textContent=SORT_NAMES[ST.s];loadMarket(true);lst()};
}

/* live listing countdown */
setInterval(()=>{document.querySelectorAll('.cd[data-ends]').forEach(el=>{el.textContent=leftOf(+el.dataset.ends)})},1000);

/* Boot with the flavor policy already in hand (store builds switch the market
   off in the pushed config), so the first render never offers it. */
if(LIVE){
  try{const bc=JSON.parse(CatNative.config()||'null');if(bc)applyCfg(bc)}catch(e){}
}
