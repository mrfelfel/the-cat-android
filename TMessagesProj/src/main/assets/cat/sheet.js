/* ── sheet ───────────────────────────────────────────────────────────── */
function op(id){
  const l=(ST.m?MY:MK).find(x=>x.id==id);
  if(!l)return;
  cur=l;step=0;bidOpen=false;
  $('#sheet').innerHTML=sheetHead()+sheetBody();
  ov(true);
  chart($('#sp'),cur.h);
  countUp($('#sheet .pv b'),est(cur));
  paint();
}
/* The price lands rather than appearing: one short ease-out, nothing more. */
function countUp(el,to,ms){
  if(!el)return;
  if(matchMedia('(prefers-reduced-motion: reduce)').matches){el.textContent=fa(to);return}
  const t0=performance.now();
  (function f(now){
    const t=Math.min(1,(now-t0)/(ms||520)),e=1-Math.pow(1-t,3);
    el.textContent=t<1?fa(Math.round(to*e)):fa(to);
    if(t<1)requestAnimationFrame(f);
  })(t0);
}
function sheetHead(){
  const l=cur,r=rar(l.n),c=RC[r];
  return `<button class="ib glass x" aria-label="بستن" onclick="ov(false)">${ic('x',18)}</button>
  <div class="shb"><span class="chip" style="--c:${c}">${RN[r]}</span><div class="h2">${nm(l)}</div></div>`;
}
function sheetBody(){
  const l=cur;
  const price=est(l);
  const vals=price
    ? `<div class="vals shb"><div class="val">${ic('tag',14)}<b>${fa(toman(price))}</b><i>تومان</i></div><div class="val">${ic('star',14)}<b>${fa(Math.round(starOf(price)))}</b><i>ستاره</i></div></div>`
    : `<div class="vals shb"><div class="val"><i>برای فروش نیست</i></div></div>`;
  const pv=price
    ? `<div class="pv shb"><b>${fa(price)}</b><span>${l.p?'امتیاز':'ارزش تخمینی'}</span></div>`
    : `<div class="pv shb"><b>—</b><span>بدون ارزش</span></div>`;
  return `${pv}${vals}${price?`<div class="dl shb" id="shdl"></div>`:''}
  ${l.h&&l.h.length>1?`<div class="chr shb" id="shchart"><canvas id="sp"></canvas><div class="rg" id="shrg"></div></div>`:''}
  <div id="shact"></div>
  <div class="card shb" id="shfacts"></div>
  <div id="shoff"></div>`;
}
function delta(){
  const h=cur.h;if(!h||h.length<2||!h[0])return '';
  const pct=Math.round((h[h.length-1]-h[0])*100/h[0]);
  if(!pct)return `<span>قیمت از زمان ثبت تغییری نکرده</span>`;
  const up=pct>0;
  return `<svg class="i" width="14" height="14" viewBox="0 0 24 24" style="transform:rotate(${up?0:180}deg);stroke:var(--ac2)"><path d="${I.trend}"/></svg><em>${up?'+':'−'}${fa(Math.abs(pct))}٪</em><span>از زمان ثبت</span>`;
}
/* Everything that changes while the sheet stays open. Re-rendering only these
   two regions is what keeps tapping a chip or sending a bid instant. */
function paint(){
  // Re-rendering the action area must not steal the input the user is typing in.
  const ae=document.activeElement,aid=ae&&ae.id?ae.id:'',sel=ae&&ae.selectionStart,val=ae?ae.value:null;
  const l=cur,mine=ST.m,own=mine&&l.st==2;
  const dl=$('#shdl');if(dl)dl.innerHTML=delta();
  const rg=$('#shrg');
  if(rg&&l.h&&l.h.length){
    const mn=Math.min(...l.h),mx=Math.max(...l.h);
    rg.innerHTML=`<span>${fa(mn)}</span><span>${fa(mx)}</span>`;
  }
  const f=$('#shfacts');
  if(f){
    const owner=mine?'شما':'@'+l.owner;
    const st=l.st==1?(mine?'آگهی فعال':'در حراج'):own?'دارایی شما':'فروش مستقیم';
    f.innerHTML=
      `<div class="fact"><span>مالک کنونی</span><div class="who">${av({n:owner[0]==='@'?owner[1]:owner[0]},26,'var(--ac2)')}<b>${owner}</b></div></div>
       <div class="fact"><span>وضعیت</span><b>${st}</b></div>
       <div class="fact"><span>تعداد پیشنهاد</span><b>${fa(offersOf(l).length)}</b></div>`;
  }
  const of=$('#shoff');
  if(of){
    const list=offersOf(l);
    of.innerHTML=`<div class="sect"><span>پیشنهاد دیگران</span><span>${list.length?fa(list.length)+' پیشنهاد':'—'}</span></div>`+
      (list.length?`<div class="card">${list.slice(0,6).map(o=>`<div class="of${o.me?' me':''}">${av({n:o.name[0]},30,o.me?'var(--ac)':'var(--f3)')}<div class="nm">${o.name}<div class="wh">${o.ago}</div></div><div class="am">${fa(o.amount)}<span style="color:var(--mu);font-size:10.5px"> امتیاز</span></div></div>`).join('')}</div>`
        :`<div class="empty">هنوز پیشنهادی ثبت نشده</div>`);
  }
  const a=$('#shact');
  if(a){
    const myBid=BIDS[l.id];
    let act;
    if(!mine){
      act=l.p>0?`<button class="b p" onclick="buy()">${step===1?'تأیید خرید':'خرید با '+fa(l.p)+' امتیاز'}</button>`:'';
      act+=myBid
        ? `<button class="b g" onclick="withdraw()">پس گرفتن پیشنهاد (${fa(myBid)} امتیاز)</button>`
        : bidOpen
          ? `<button class="b g" onclick="bidForm()">انصراف</button>`
          : `<button class="b" onclick="bidForm()">ثبت پیشنهاد</button>`;
      if(bidOpen&&!myBid)act+=`<div class="bidrow"><input class="in" id="bi" type="number" inputmode="numeric" placeholder="${fa(l.p)}"><button class="b p" onclick="sendBid()" style="padding:13px 20px">ثبت</button></div><div class="cp" id="bchips">${[['−۱۰٪',.9],['قیمت بازار',1],['+۵٪',1.05]].map(x=>`<b onclick="bidSet(${Math.round(l.p*x[1]/100)*100})">${x[0]} · ${fa(Math.round(l.p*x[1]/100)*100)}</b>`).join('')}</div>`;
    } else if(own){
      act=`<button class="b p" onclick="sell()">${step===1?'ثبت آگهی':'فروش'}</button>`;
      if(step===1)act+=`<input class="in" id="pp" type="number" inputmode="numeric" placeholder="قیمت (امتیاز)" oninput="pv(this.value)"><div class="note" id="pvw">کارمزد ۵٪ از قیمت کم می‌شود</div>`;
    } else {
      act=`<button class="b" onclick="cancelSale()">لغو فروش</button>`;
    }
    a.innerHTML=`<div class="acts">${act}</div>${step===1?'<div class="note">این کار قابل بازگشت نیست.</div>':''}`;
  }
  if(aid){
    const el=document.getElementById(aid);
    if(el&&el!==ae){
      if(val!=null&&el.value!==val)el.value=val;
      el.focus();try{el.setSelectionRange(sel,sel)}catch(e){}
      if(aid==='pp')pv(el.value);
    }
  }
}
function buy(){
  const l=cur;
  if(step===0){step=1;paint();return}
  bal-=l.p;MK=MK.filter(x=>x!=l);l.st=2;l.p=0;MY.unshift(l);
  done('خرید انجام شد',1);
}
function sell(){
  const l=cur;
  if(step===0){step=1;paint();return}
  const p=+$('#pp').value;if(p<=0)return toast('قیمت را وارد کن');
  l.st=1;l.p=p;done('آگهی ثبت شد');
}
function cancelSale(){const l=cur;l.st=2;l.p=0;done('فروش لغو شد')}
function pv(v){v=+v;const e=$('#pvw');if(e)e.textContent=`دریافتی شما: ${fa(v-Math.floor(v*.05))} امتیاز (کارمزد ۵٪)`}
function bidForm(){bidOpen=!bidOpen;paint();const i=bidOpen&&$('#bi');if(i)i.focus()}
function bidSet(v){const i=$('#bi');if(i)i.value=v}
function sendBid(){
  const v=+($('#bi').value||0);
  if(v<=0)return toast('مبلغ پیشنهاد را وارد کن');
  if(v>bal)return toast('امتیاز کافی نداری');
  BIDS[cur.id]=Math.round(v/100)*100||v;
  bidOpen=false;toast('پیشنهاد ثبت شد');
  paint();
}
function withdraw(){delete BIDS[cur.id];toast('پیشنهاد پس گرفته شد');paint()}
function done(m,c){step=0;bidOpen=false;ov(false);upBal();toast(m);c&&confetti();lst()}
