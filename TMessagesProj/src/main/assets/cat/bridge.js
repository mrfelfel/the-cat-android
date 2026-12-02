/* The app keeps its tab pager away from this page entirely, so every horizontal
   drag is the page's own to interpret: the strips scroll under the finger, and a
   deliberate swipe outside them walks the page history — dragging toward the
   left goes back, the way RTL navigation reads. */
(()=>{
  let x0=0,y0=0,t0=0,on=false;
  const blocked=e=>{
    const t=e.target;
    return !t||!t.closest||!!t.closest('.car,.cp,.seg,#ov,input,textarea,button,select');
  };
  addEventListener('touchstart',e=>{
    const t=e.touches[0];if(!t)return;
    x0=t.clientX;y0=t.clientY;t0=Date.now();
    on=!blocked(e);
  },{passive:true});
  addEventListener('touchend',e=>{
    if(!on)return;on=false;
    const t=e.changedTouches[0];if(!t)return;
    const dx=t.clientX-x0,dy=t.clientY-y0;
    if(Date.now()-t0>700||Math.abs(dx)<56||Math.abs(dx)<Math.abs(dy)*1.4)return;
    if(dx<0)history.back();else history.forward();
  },{passive:true});
})();

/* Keep the focused field visible above the keyboard. Resizing the WebView is
   not enough on every device — the IME still covers the input until the page
   scrolls it into the middle of the viewport itself. */
const keepVisible=()=>{
  const t=document.activeElement;
  if(t&&t.matches&&t.matches('input,textarea')){try{t.scrollIntoView({block:'center'})}catch(e){}}
};
addEventListener('focusin',e=>{
  if(e.target&&e.target.matches&&e.target.matches('input,textarea'))setTimeout(keepVisible,320);
});
if(window.visualViewport)visualViewport.addEventListener('resize',keepVisible);

addEventListener('hashchange',show);
/* The back arrow walks this page's own history home, one entry at a time, and
   stops at the first home entry — it must never leap past the entry the page
   loaded at into the app's own history below the panel. */
window.CatGoRoot=()=>{
  let n=0;
  const step=()=>{
    const h=location.hash;
    if(!h||h==='#home'||n++>20)return;
    history.back();
    setTimeout(step,60);
  };
  step();
};
/* Until the app says otherwise (in the browser preview, say), follow the OS. */
setT(matchMedia('(prefers-color-scheme: light)').matches?'light':'dark');
LL=TH;shader();upBal();show();

/* Native bridge: the app pushes the account — name, photo, stars, rank — in. */
window.CatSetTheme=function(dark){setT(dark?'dark':'light')};
/* Home document from the server (cat_home_config). Shape is HOME_DEFAULT;
   any subset is fine — missing sections fall back to the bundled ones. */
window.CatApplyConfig=function(c){
  if(!c||typeof c!=='object')return;
  if(Array.isArray(c.sections)&&c.sections.length){HOME.sections=c.sections;CFG_OK=true}
  if(Array.isArray(c.games)&&c.games.length)HOME.games=c.games;
  if(Array.isArray(c.charge)&&c.charge.length)HOME.charge=c.charge;
  if(c.prices&&typeof c.prices==='object'){
    if(+c.prices.tomanPerPoint>0)PRICES.tomanPerPoint=+c.prices.tomanPerPoint;
    if(+c.prices.pointsPerStar>0)PRICES.pointsPerStar=+c.prices.pointsPerStar;
  }
  if(c.features&&typeof c.features==='object'){
    for(const k in FEATURES){
      const v=c.features[k];
      if(typeof v==='boolean')FEATURES[k]=v;
      else if(v&&typeof v==='object'&&v.byBrand&&typeof v.byBrand==='object'){
        // Brand layer may only turn a feature off, never force it on.
        for(const b in v.byBrand){if(v.byBrand[b]===false)FEATURES[k]=false}
      }
    }
  }
  if(c.locks&&typeof c.locks==='object'){
    PREMLOCK=!!c.locks.premium;
    STARSLOCK=!!c.locks.stars;
  }
  show();
};
/* Market rows from the app (CatApi: server-first, local fallback). Replaces the
   bundled sample listings so every card shows real handles and prices. */
window.CatApplyMarket=function(rows){
  if(!Array.isArray(rows)||!rows.length)return;
  MK=rows.map(r=>({
    id:+r.id||0, n:r.handle||r.n||'', k:r.kind||0, st:r.state||0,
    p:+r.price||0, h:Array.isArray(r.history)?r.history:[],
    owner:r.owner||'', ownerId:+r.ownerId||0, myBid:+r.myBid||0
  }));
  if(route==='market'||route==='home')show();
};
window.CatApplyState=function(s){
  if(!s)return;
  let dirty=false;
  if(typeof s.id==='number'&&s.id){ME.id=s.id;USERS[s.id]=USERS[s.id]||{id:s.id,name:s.name||'',username:''};dirty=true}
  if(typeof s.balance==='number'){bal=s.balance;upBal();dirty=true}
  if(typeof s.score==='number'){
    HUB.score=s.score;
    if(typeof s.level==='number')HUB.level=s.level;
    if(typeof s.next==='number')HUB.next=s.next;
    if(typeof s.floor==='number')HUB.floor=s.floor;
    dirty=true;
  }
  if(typeof s.name==='string'&&s.name){ME.name=s.name;dirty=true}
  if(typeof s.photo==='string'){ME.photo=s.photo;dirty=true}
  if(dirty&&route==='home')show();
};
(function(){
  var N=window.CatNative;
  if(!N||!N.state)return;
  document.documentElement.classList.add('in-app');
  try{CatApplyState(JSON.parse(N.state()||'{}'))}catch(e){}
})();
