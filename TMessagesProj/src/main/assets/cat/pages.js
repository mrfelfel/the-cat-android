function offersOf(l){
  const base=est(l),out=[];
  if(base<=0)return out;
  const n=2+Math.floor(rnd(l.id*7)*3);
  for(let i=0;i<n;i++){
    const f=.8+rnd(l.id*13+i)*.16;
    out.push({name:'@'+HANDLES[(l.id*3+i)%HANDLES.length],amount:Math.round(base*f/100)*100,ago:AGO[i%AGO.length],me:false});
  }
  // An offer of my own only exists on the market side, never on my own asset.
  if(BIDS[l.id]&&!ST.m)out.push({name:'@me',amount:BIDS[l.id],ago:'همین حالا',me:true});
  return out.sort((a,b)=>b.amount-a.amount);
}
/* Internal links always go to the app first: cr0.ir / cat:// open a native
   dialog (profile, group, mini app) over the tab. Without CatNative (browser
   preview) they fall back to the in-page stub routes. */
function lnk(url){
  // In-page routes need no native help; they are this page's own links.
  const rt=/^cat:\/\/route\/([a-z]+)$/i.exec(url||'');
  if(rt&&P[rt[1]]){location.hash=rt[1];return}
  const li=/^cat:\/\/listing\/(\d+)$/.exec(url||'');
  if(li){op(+li[1]);return}
  if(window.CatNative&&CatNative.openLink){try{CatNative.openLink(url);return}catch(e){}}
  const m=/^cr0\.ir\/([a-z0-9_]+)$/i.exec(url||'');
  if(m){location.hash='u/'+m[1];return}
  const g=/^cat:\/\/(?:group|place)\/(.+)$/.exec(url||'');
  if(g){location.hash='g/'+g[1];return}
  if((url||'').startsWith('cat://miniapp/')){toast('مینی‌اپ در اپ باز می‌شود');return}
  if(url)toast(url);
}
function mrow(l,i){const r=rar(l.n),c=RC[r],mine=ST.m,own=mine&&l.st==2;
 const b=!mine?btn('خرید',c,`op(${l.id})`):own?btn('فروش',c,`op(${l.id})`):btn('لغو فروش',c,`op(${l.id})`,1);
 return row(c,`<div class="pl" style="--c:${c}">${gl[l.k]}</div>`,`<span style="direction:ltr;display:inline-block">${nm(l)}</span>${l.st==1&&!mine?'<span class="bd">حراج</span>':''}`,`${fa(len(l.n))} حرف · ${RN[r]}`,[own?b:`${fa(l.p)}<small>${b}</small>`,`op(${l.id})`],i)
}
/* Wallet first, then the launcher grid and the strips below it — the panel
   reads top-down like a super-app home. Every strip comes from HOME. */
const wallet=()=>`<div class="wl glass">${ME.photo?`<img class="wa" src="${ME.photo}" alt="">`:av({n:ME.name||'@me'},56,'var(--ac2)')}<div class="tx"><div class="tt">${ME.name}</div><div class="sb">سطح ${fa(HUB.level)} · ${fa(Math.max(0,HUB.next-HUB.score))} امتیاز تا سطح بعد</div><div class="trk" style="margin-top:8px"><i style="width:${HUB.next>HUB.floor?Math.min(100,Math.max(0,Math.round((HUB.score-HUB.floor)*100/(HUB.next-HUB.floor)))):0}%"></i></div></div><div class="wlv"><div class="wlx"><b>${fa(bal)}</b><span>★ ستاره</span></div><div class="wlx"><b>${fa(HUB.score)}</b><span>امتیاز</span></div></div></div>`;
const secById=id=>(HOME.sections||[]).find(s=>s.id===id)||{};
const qg=()=>{const t=secById('qg'),items=(t.items||[]).filter(x=>x.on!==false&&(x.route==='market'?feat('market'):x.route==='games'?feat('games'):x.route==='board'?feat('board'):x.route==='invite'?feat('invite'):x.route==='premium'?feat('premium'):x.route==='stars'?feat('stars'):x.route==='charge'?feat('charge'):true));return `<div class="qg">${items.map((t,i)=>`<a class="qi glass" href="#${t.route}" style="--d:${i*.05}s"><i class="tc">${ic(t.icon,22)}</i><span>${t.label}</span></a>`).join('')}</div>`};
const cardFromItem=(it,id)=>{
  if(id==='ads'){
    const l=MK.find(x=>x.id==it.listingId);if(!l)return'';
    const p=est(l),old=Math.round(p*(1.25+rnd(l.id*17)*.35)/100)*100,off=Math.round((1-p/old)*100),c=RC[rar(l.n)];
    return `<div class="sg pr glass" onclick="op(${l.id})"><div class="th">${av({n:l.n},72,c)}<em>${fa(off)}٪-</em></div><div class="tt"><span style="direction:ltr;display:inline-block">${nm(l)}</span><br><span style="color:var(--mu);font-size:11px">آگهی ${handleOf(l)}</span></div><div class="pp"><b>${fa(toman(p))}</b><s>${fa(toman(old))}</s><i>تومان</i></div></div>`;
  }
  const f=it.link?`lnk(${JSON.stringify(it.link)})`:it.listingId?`op(${it.listingId})`:`toast(${JSON.stringify(it.title||'')})`;
  return `<div class="sg glass" onclick="${f}"><i class="tc">${ic(id==='near'?'search':id==='hot'?'trend':'users',22)}</i><div class="tt" style="direction:ltr;text-align:start">${it.title||''}</div><div class="sb">${it.sub||''}</div><div class="bd${id==='near'?' o':''}">${it.badge||''}</div></div>`;
};
const carSec=s=>s&&s.on!==false&&((s.id!=='groups')||feat('groups'))&&((s.id!=='near')||feat('near'))&&((s.id!=='ads')||feat('market'))
  ?car(s.title,(s.items||[]).map(it=>cardFromItem(it,s.id)).join('')):'';
const homeList=()=>(HOME.sections||[]).map(s=>{
  if(s.t==='wallet')return'';
  if(s.t==='tiles')return qg();
  if(s.t==='car')return carSec(s);
  return'';
}).join('');

const P={
home:{t:'CAT',head:()=>wallet(),list:()=>homeList()},
/* A profile stub: the name tap already opens the native dialog through lnk();
   this is the in-page fallback when CatNative is not present (browser preview). */
profile:{t:'پروفایل',head:()=>'',list:()=>{
  const h=(location.hash.split('/')[1]||'me').replace(/^@/,'');
  return `<div class="card shb"><div class="who">${av({n:h[0]||'@'},56,'var(--ac2)')}<b style="font-size:17px;direction:ltr;display:inline-block">@${h}</b></div></div>
  <div class="card shb"><button class="b p" onclick="lnk('cr0.ir/${h}')">باز کردن پروفایل در اپ</button>
  <button class="b g" onclick="lnk('cr0.ir/${h}')">پیام</button></div>`;
}},
group:{t:'گروه',head:()=>'',list:()=>{
  const h=(location.hash.split('/')[1]||'').replace(/^@/,'');
  return `<div class="card shb"><div class="who">${av({n:h[0]||'@'},56,'var(--ac2)')}<b style="font-size:17px;direction:ltr;display:inline-block">@${h}</b></div></div>
  <div class="card shb"><button class="b p" onclick="lnk('cr0.ir/${h}')">باز کردن گروه در اپ</button></div>`;
}},
premium:{t:'پرمیوم',head:()=>'',list:()=>{
  if(!feat('premium')||PREMLOCK)return `<div class="sb" style="text-align:center;padding:50px">پرمیوم در دسترس نیست</div>`;
  return PREM.map((p,i)=>row('var(--ac2)',`<div class="pl" style="--c:var(--ac2)">${ic('crown',22)}</div>`,p[0],p[1],[`${fa(p[2])}<small>${btn('خرید','var(--ac2)',`buyPremium(${JSON.stringify(p[0])})`)}</small>`,`buyPremium(${JSON.stringify(p[0])})`],i)).join('');
}},
stars:{t:'استارز',head:()=>'',list:()=>{
  if(!feat('stars')||STARSLOCK)return `<div class="sb" style="text-align:center;padding:50px">استارز در دسترس نیست</div>`;
  return STARP.map((p,i)=>row('var(--fg)',`<div class="pl" style="--c:var(--fg)">${ic('star',22)}</div>`,p[0],p[1],[`${fa(p[2])}<small>${btn('خرید','var(--fg)',`buyStars(${p[3]||100})`)}</small>`,`buyStars(${p[3]||100})`],i)).join('');
}},
charge:{t:'شارژ و خدمات',head:()=>'',list:()=>{
  if(!feat('charge'))return `<div class="sb" style="text-align:center;padding:50px">خدمات در دسترس نیست</div>`;
  const items=(HOME.charge||[]).filter(x=>x.on!==false);
  return items.map((s,i)=>row('var(--fg)',`<div class="pl" style="--c:var(--fg)">${ic(s.icon||'bolt',22)}</div>`,s.title,s.sub,[btn('شروع','var(--fg)',`chargeStart(${JSON.stringify(s.id)})`),`chargeStart(${JSON.stringify(s.id)})`],i)).join('');
}},
games:{t:'بازی‌ها',head:()=>seg(['همه','گروهی','تک‌نفره','بازی‌ساز'],'g'),list:()=>{
  if(!feat('games'))return `<div class="sb" style="text-align:center;padding:50px">بازی‌ها در دسترس نیست</div>`;
  // Segment 0 is "all"; the rest map to the item's cat (0 گروهی، 1 تک‌نفره، 2 بازی‌ساز).
  const games=(HOME.games||[]).filter(g=>g.on!==false&&(!ST.g||(+g.cat||0)===ST.g-1));
  if(!games.length)return `<div class="sb" style="text-align:center;padding:50px">بازی‌ای در این دسته نیست</div>`;
  return games.map((g,i)=>{
    const f=`gameOpen(${JSON.stringify(g.id)})`;
    return row(RC[g.tier||4],`<div class="pl" style="--c:${RC[g.tier||4]}">${ic(g.icon||'game',24)}</div>`,g.title+(g.badge?`<span class="bd${g.badge=='داغ'?'':' o'}">${g.badge}</span>`:''),`${g.sub} · ${g.players}`,[`+${fa(g.reward)}<small>${btn('بازی',RC[g.tier||4],f)}</small>`,f],i);
  }).join('');
}},
board:{t:'رتبه‌بندی',head:()=>seg(['هفتگی','ماهانه','همیشه'],'b'),list:()=>{
  if(!feat('board'))return `<div class="sb" style="text-align:center;padding:50px">رتبه‌بندی در دسترس نیست</div>`;
  const a=bd(ST.b),pd=[1,0,2].map(k=>{const e=a[k],z=k?58:72;return `<div class="pc">${k?'':`<span class="cr">${ic('crown',28)}</span>`}${av(e,z,MD[k])}<div class="pd glass" style="height:${[112,84,64][k]}px;margin-top:8px"><b style="direction:ltr;display:inline-block">${e.n}</b><span>${fa(e.s)}</span><em>${fa(k+1)}</em></div></div>`}).join('');
  return `<div class="pod">${pd}</div>${sugB()}<div class="sec">همه‌ی رتبه‌ها</div>${a.slice(3).map((e,i)=>row('#ffffff',`<div class="vl" style="color:var(--mu);width:26px;text-align:center">${fa(e.r)}</div>${av(e,42,AC[i%5])}`,`<span style="direction:ltr;display:inline-block">${e.n}</span>`,'سطح '+fa(e.l),[fa(e.s)],i)).join('')}${SOLO}<div class="row glass me" style="--c:#ffffff"><div class="vl" style="color:var(--mu);width:26px">${fa(57)}</div>${av({n:'@'},42,'#ffffff')}<div class="tx"><div class="tt">رتبه‌ی شما<span class="bd" style="--c:#ffffff">سطح ${fa(HUB.level)}</span></div><div class="sb">${fa(420)} امتیاز تا رتبه‌ی ${fa(56)}</div></div><div class="vl">${fa(HUB.score)}</div></div>`;
}},
invite:{t:'دعوت دوستان',head:()=>{
  if(!feat('invite'))return '';
  return `<div class="hero"><div class="hc glass card" id="hc"><div class="lb">کد دعوت شما</div><div class="code">${[...CODE].map((c,i)=>`<div class="tl${i<3?' g':''}" style="animation-delay:${i*.07}s">${c}</div>`).join('')}</div><div class="lk">${LINK}</div><div class="ac"><button class="b p" onclick="cp()">${ic('copy',18)}کپی کد</button><button class="b g" onclick="shr()">${ic('share',18)}اشتراک</button></div></div></div>`;
},list:()=>{
  if(!feat('invite'))return `<div class="sb" style="text-align:center;padding:50px">دعوت در دسترس نیست</div>`;
  const earn=FR.reduce((a,f)=>a+f[2],0);
  return stat([[fa(ACT),'دوست فعال','var(--fg)'],[fa(earn),'امتیاز کسب‌شده','var(--fg)'],[fa(FR.length-ACT),'در انتظار','var(--fg)']])+`<div class="sec">پاداش دعوت</div><div class="trk"><i style="width:${Math.min(100,ACT*10)}%"></i></div><div class="mil">${M.map((m,i)=>{const ok=ACT>=m[0],d=cl[m[0]];return `<div class="mc glass" style="--c:${m[2]}">${ic(d?'check':ok?'gift':'lock',24)}<b>${fa(m[0])} دوست</b>${fa(m[1])}${btn(d?'دریافت شد':ok?'دریافت':'قفل',m[2],`claim(${i})`,!ok||d,!ok||d)}</div>`}).join('')}</div><div class="sec">${applied?'کد ثبت شد':'کد دعوت دوستت را داری؟'}</div>${applied?`<div class="row glass" style="--c:#ffffff"><div class="tx tt" style="color:var(--fg);text-align:center">۲۰۰ امتیاز هدیه گرفتی</div></div>`:`<div class="fr"><input class="in" id="ci" maxlength="8" placeholder="CAT00000" style="text-transform:uppercase;letter-spacing:3px;font-weight:600">${btn('ثبت','var(--fg)','ap()')}</div>`}${sugI()}<div class="sec">دوستان دعوت‌شده</div>${FR.map((f,i)=>row('var(--fg)',av({n:f[0]},42,AC[i%5]),`<span style="direction:ltr;display:inline-block">${f[0]}</span>`,(f[1]?'فعال':'در انتظار ورود')+' · '+f[3],[f[1]?'+'+fa(f[2]):'<span style="color:var(--mu)">منتظر</span>'],i)).join('')}`;
}},
market:{t:'بازار',head:()=>`<div id="st"></div>${seg(['بازار','دارایی‌های من'],'m')}<div id="fl"><div class="fr"><input class="in" id="q" placeholder="جستجوی نام کاربری" oninput="clearTimeout(this._);this._=setTimeout(()=>{ST.q=this.value.trim().toLowerCase();lst()},250)">${btn(SORT[ST.s],'var(--fg)','sr(this)',1)}</div><div class="cp">${['همه','نام کاربری','نام','شماره'].map((x,i)=>`<b class="${i==ST.k+1?'on':''}" onclick="ST.k=${i-1};document.querySelectorAll('.cp b').forEach((c,j)=>c.classList.toggle('on',j==${i}));lst()">${x}</b>`).join('')}</div></div>`,
 list:()=>{
  if(!feat('market'))return `<div class="sb" style="text-align:center;padding:50px">بازار در دسترس نیست</div>`;
  stats();
  const sg=(!ST.m&&!ST.q&&ST.k<0)?sugS():'';
  let a=ST.m?MY:MK.filter(l=>(ST.k<0||l.k==ST.k)&&l.n.toLowerCase().includes(ST.q));
  if(!ST.m)a=[...a].sort((x,y)=>[y.id-x.id,x.p-y.p,y.p-x.p,len(x.n)-len(y.n)][ST.s]);
  return sg+(a.length?a.map(mrow).join(''):`<div class="sb" style="text-align:center;padding:50px">${ST.m?'هنوز دارایی‌ای نداری':'موردی پیدا نشد'}</div>`);
},tab:()=>{const fl=$('#fl');if(fl)fl.style.display=ST.m?'none':''}}
};
const sugG=()=>car('پیشنهاد برای تو',[[1,'چون ۳ دوستت آنلاین‌اند'],[2,'۲۵ امتیاز راحت'],[0,'داغ این هفته']].map(x=>{const g=(HOME.games||[])[x[0]]||{},f=`gameOpen(${JSON.stringify(g.id||'')})`;return `<div class="sg glass" onclick="${f}"><i class="tc">${ic(g.icon||'game',22)}</i><div class="tt">${g.title||''}</div><div class="sb">${x[1]}</div>${btn('بازی','#fff',f)}</div>`}).join(''));
const RV=[['@parisa',56,'۴۲۰','بالاتر'],['@behnam',58,'۹۰','پایین‌تر'],['@kiyan',59,'۱۸۰','پایین‌تر']];
const sugB=()=>`<div class="sec">رقبای نزدیک تو</div>${RV.map((r,i)=>row('#fff',av({n:r[0]},42,'#fff'),`<span style="direction:ltr;display:inline-block">${r[0]}</span>`,`رتبه ${fa(r[1])} · ${r[2]} امتیاز ${r[3]} از تو`,[btn('چالش','#fff',`toast('چالش برای ${r[0]} ارسال شد')`,1)],i)).join('')}`;
const CT=[['@reza','در مخاطبین شما'],['@nia','۳ دوست مشترک'],['@amir','فعال در کت']],MSG=['سلام! بیا توی کت، با کد من عضو شو: ','با این کد توی کت ۲۰۰ امتیاز هدیه بگیر: ','کت رو امتحان کن: '];
const sugI=()=>`<div class="sec">پیشنهاد دعوت</div>${CT.map((c,i)=>row('#fff',av({n:c[0]},42,'#fff'),`<span style="direction:ltr;display:inline-block">${c[0]}</span>`,c[1],[INV[i]?btn('ارسال شد','#fff','',1,1):btn('دعوت','#fff',`inv(${i})`)],i)).join('')}<div class="sec">پیام آماده</div><div class="cp">${['دوستانه','هدیه','کوتاه'].map((x,i)=>`<b onclick="cpMsg(${i})">${x}</b>`).join('')}</div>`;
const INV={};
function inv(i){INV[i]=1;toast('دعوت ارسال شد');lst()}
function cpMsg(i){const t=MSG[i]+CODE;navigator.clipboard&&navigator.clipboard.writeText(t).catch(()=>{});toast('متن کپی شد')}
const sugS=()=>{const by=f=>[...MK].sort(f)[0],pk=[[MK.find(l=>l.st==1),'حراج داغ'],[by((a,b)=>len(a.n)-len(b.n)),'کوتاه‌ترین'],[[...MK].filter(l=>rar(l.n)<=2).sort((a,b)=>a.p-b.p)[0],'کمیاب و به‌صرفه']].filter((x,i,a)=>x[0]&&a.findIndex(y=>y[0]==x[0])==i);return pk.length?car('پیشنهادها',pk.map(x=>{const l=x[0];return `<div class="sg glass" onclick="op(${l.id})"><div class="tt" style="direction:ltr;text-align:start">${nm(l)}</div><div class="sb">${x[1]}</div><div class="vl" style="text-align:start;margin:8px 0 0">${fa(l.p)}</div>${btn('خرید','#fff',`op(${l.id})`)}</div>`}).join('')):''};
function sp(v){const p=$('#pp');if(p){p.value=v;pv(v)}}
function stats(){const e=$('#st');if(e)e.innerHTML=stat([[fa(bal),'موجودی','var(--fg)'],[fa(MY.length),'دارایی‌های من','var(--fg)']])}
function lst(){const e=$('#lst');if(e)e.innerHTML=grouped(P[route].list())}
function show(){
  // A page change must not inherit the old page's keyboard.
  const ae=document.activeElement;
  if(ae&&ae.blur&&ae.tagName!=='BODY')ae.blur();
  route=(location.hash.slice(1)||'home').split('/')[0];
  if(route==='u')route='profile';
  if(route==='g')route='group';
  if(!P[route])route='home';
  $('#bk').style.display=route=='home'?'none':'';
  $('#bal').style.display=route=='home'?'none':'';
  $('#ti').textContent=P[route].t;
  $('#app').innerHTML=`<div id="hd">${P[route].head()}</div><div id="lst" class="fresh"></div>`;
  lst();P[route].tab&&P[route].tab();scrollTo(0,0);
  // The entrance plays once per view; re-renders must not replay it. The node
  // is captured so a late timer from a previous view cannot clear the new one.
  const el=$('#lst');
  if(el)setTimeout(()=>el.classList.remove('fresh'),760);
}
function sr(b){ST.s=(ST.s+1)%4;b.textContent=SORT[ST.s];lst()}
// invite actions
function cp(){const f=()=>{const t=document.createElement('textarea');t.value=CODE;document.body.appendChild(t);t.select();try{document.execCommand('copy')}catch(e){}t.remove()};(navigator.clipboard?navigator.clipboard.writeText(CODE).catch(f):f());toast('کپی شد');const h=$('#hc');h.classList.remove('fl');void h.offsetWidth;h.classList.add('fl')}
function shr(){const t='با کد دعوت من توی کت عضو شو: '+LINK;navigator.share?navigator.share({text:t}).catch(()=>{}):(cp())}
function claim(i){const m=M[i];if(ACT<m[0]||cl[m[0]])return;cl[m[0]]=1;bal+=m[1];upBal();toast('+'+fa(m[1])+' امتیاز');confetti();lst()}
function ap(){const v=$('#ci').value.trim().toUpperCase();if(v.length<8)return toast('کد باید ۸ کاراکتر باشد');if(v==CODE)return toast('نمی‌توانی کد خودت را وارد کنی');applied=1;bal+=200;upBal();confetti();lst()}
/* Purchase and service actions hand off to the app's own payment stack. With
   no CatNative the panel is a preview, so it only acknowledges. */
function buyStars(n){
  if(window.CatNative&&CatNative.buyStars){try{CatNative.buyStars(n||100);return}catch(e){}}
  toast('خرید استارز در اپ');
}
function buyPremium(plan){
  if(window.CatNative&&CatNative.buyPremium){try{CatNative.buyPremium(plan||'year');return}catch(e){}}
  toast('خرید پرمیوم در اپ');
}
function chargeStart(id){
  const s=(HOME.charge||[]).find(x=>x.id==id);
  if(!s||s.on===false)return toast('این سرویس غیرفعال است');
  if(window.CatNative&&CatNative.openCheckout){try{CatNative.openCheckout(JSON.stringify(s));return}catch(e){}}
  toast(s.title+' در اپ');
}
function gameOpen(id){
  const g=(HOME.games||[]).find(x=>x.id==id);
  if(!g||g.on===false)return toast('این بازی غیرفعال است');
  lnk(g.link||(g.fallback||''));
}