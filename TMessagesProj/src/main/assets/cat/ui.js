const $=q=>document.querySelector(q),fa=n=>(+n).toLocaleString('fa-IR'),R=Math.random;
const I={moon:'M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z',sun:'M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4',x:'M6 6l12 12M18 6L6 18',back:'M9 6l6 6-6 6',game:'M6 11h4M8 9v4M15 12h.01M18 10h.01M7 6h10a4 4 0 0 1 4 4v4a3 3 0 0 1-5 2l-1-1H9l-1 1a3 3 0 0 1-5-2v-4a4 4 0 0 1 4-4z',users:'M9 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM3 20a6 6 0 0 1 12 0M17 11a2.5 2.5 0 1 0 0-5M21 19a5 5 0 0 0-4-4.9',text:'M5 19L12 5l7 14M8 14h8',bolt:'M13 3L5 14h6l-1 7 8-11h-6z',trophy:'M8 4h8v5a4 4 0 0 1-8 0zM8 6H4v1a3 3 0 0 0 4 3M16 6h4v1a3 3 0 0 1-4 3M12 13v4M8 20h8M10 17h4',gift:'M4 10h16v10H4zM3 7h18v3H3zM12 7v13M12 7c-3 0-4-4-1-4 2 0 1 4 1 4zM12 7c3 0 4-4 1-4-2 0-1 4-1 4z',shop:'M5 8h14l-1 12H6zM9 8V6a3 3 0 0 1 6 0v2',star:'M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z',copy:'M9 9h10v11H9zM5 15V4h10',share:'M12 3v12M8 7l4-4 4 4M5 13v7h14v-7',search:'M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4',check:'M5 12l5 5 9-10',lock:'M6 11h12v9H6zM8 11V8a4 4 0 0 1 8 0v3',crown:'M3 8l4 4 5-7 5 7 4-4-2 11H5z',tag:'M4 12l8-8h8v8l-8 8z',trend:'M4 17l5-6 4 3 7-8',apps:'M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z'};
const ic=(n,s=20)=>`<svg class="i" width="${s}" height="${s}" viewBox="0 0 24 24"><path d="${I[n]}"/></svg>`;
function toast(m){const t=$('#toast');t.innerHTML=ic('check',18)+m;t.classList.add('s');clearTimeout(t._);t._=setTimeout(()=>t.classList.remove('s'),1900)}
function ov(open){$('#ov').classList.toggle('s',!!open);try{window.CatNative&&CatNative.sheet&&CatNative.sheet(!!open)}catch(e){}}
function seg(a,k){return `<div class="seg glass" style="--n:${a.length};--i:${ST[k]}"><i></i>${a.map((x,i)=>`<b class="${i==ST[k]?'on':''}" onclick="sg('${k}',${i},this)">${x}</b>`).join('')}</div>`}
function sg(k,i,el){ST[k]=i;const s=el.parentNode;s.style.setProperty('--i',i);[...s.children].forEach((c,j)=>j&&c.classList.toggle('on',j-1==i));lst();P[route].tab&&P[route].tab()}
/* Rows are tagged with a marker so consecutive ones can be wrapped in one glass
   plate inside the same string — no post-render DOM walk, no extra reflow. */
const RG='\u0001', SOLO='\u0003';
const row=(c,pl,t,s,v,i)=>RG+`<div class="row glass" style="--c:${c};--d:${i*.04}s" ${v[1]?`onclick="${v[1]}"`:''}>${pl}<div class="tx"><div class="tt">${t}</div><div class="sb">${s}</div></div><div class="vl">${v[0]}</div></div>`;
const btn=(t,c,f,g,d)=>`<button class="b${g?' g':''}" style="--c:${c}" onclick="event.stopPropagation();${f}"${d?' disabled':''}>${t}</button>`;
const stat=(a)=>`<div class="stats">${a.map(x=>`<div class="sx glass" style="--c:${x[2]}"><b>${x[0]}</b><span>${x[1]}</span></div>`).join('')}</div>`;
/* Wraps each run of tagged rows in one `.grp` plate. A SOLO row (the "your rank"
   strip) always breaks the run: it floats above the list. */
function grouped(s){
  const parts=s.split(/\u0001|\u0003/);
  const kinds=s.match(/\u0001|\u0003/g)||[];
  let out=parts[0]||'',buf='';
  for(let i=0;i<kinds.length;i++){
    const body=parts[i+1];
    if(kinds[i]===SOLO){
      if(buf){out+=`<div class="grp glass">${buf}</div>`;buf=''}
      out+=body;
    } else buf+=body;
  }
  if(buf)out+=`<div class="grp glass">${buf}</div>`;
  return out;
}
const av=(e,z,c)=>`<div class="av" style="--c:${c};width:${z}px;height:${z}px;font-size:${z/2.4}px">${e.n[0]}</div>`;
const car=(t,h)=>`<div class="sec">${t}</div><div class="car">${h}</div>`;
/* ── background ──────────────────────────────────────────────────────── */
let TH=0,LL=0;
function shader(){
  const c=$('#sh'),g=c.getContext('webgl');if(!g)return;
  const m=(t,s)=>{const o=g.createShader(t);g.shaderSource(o,s);g.compileShader(o);return o},p=g.createProgram();
  g.attachShader(p,m(g.VERTEX_SHADER,'attribute vec2 a;void main(){gl_Position=vec4(a,0.,1.);}'));
  g.attachShader(p,m(g.FRAGMENT_SHADER,`precision mediump float;uniform vec2 r;uniform float t,l;float h(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}float n(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h(i),h(i+vec2(1,0)),f.x),mix(h(i+vec2(0,1)),h(i+vec2(1,1)),f.x),f.y);}float fbm(vec2 p){float v=0.,a=.5;for(int i=0;i<4;i++){v+=a*n(p);p=p*2.02+vec2(1.7,9.2);a*=.5;}return v;}float orb(vec2 u,vec2 c,float s,float as){vec2 d=(u-c)*vec2(as,1.);return exp(-dot(d,d)/(s*s));}void main(){vec2 u=gl_FragCoord.xy/r;float as=r.x/r.y;float q=fbm(u*vec2(as,1.)*2.+vec2(t*.03,t*.02));u+=(q-.5)*.12;float a=orb(u,vec2(.2+.14*sin(t*.21),.8+.06*cos(t*.17)),.32,as),b=orb(u,vec2(.85+.1*cos(t*.19),.55+.1*sin(t*.23)),.34,as),d=orb(u,vec2(.45+.18*sin(t*.15+2.),.12+.07*cos(t*.2)),.3,as);vec3 dk=mix(vec3(.016,.013,.03),vec3(.05,.032,.1),u.y)+vec3(.5,.22,.95)*a*.6+vec3(.85,.2,.75)*d*.38+vec3(.25,.3,1.)*b*.42;dk*=.8;vec3 lt=vec3(.955,.94,.99);lt=mix(lt,vec3(.8,.7,1.),a*.75);lt=mix(lt,vec3(1.,.78,.9),d*.6);lt=mix(lt,vec3(.72,.82,1.),b*.65);vec3 c=mix(dk,lt,l);c*=1.-mix(.4,.08,l)*length(u-.5);c+=(h(gl_FragCoord.xy+t)-.5)*mix(.025,.012,l);gl_FragColor=vec4(clamp(c,0.,1.),1.);}`));
  g.linkProgram(p);if(!g.getProgramParameter(p,g.LINK_STATUS))return;g.useProgram(p);
  g.bindBuffer(g.ARRAY_BUFFER,g.createBuffer());
  g.bufferData(g.ARRAY_BUFFER,new Float32Array([-1,-1,1,-1,-1,1,1,1]),g.STATIC_DRAW);
  const a=g.getAttribLocation(p,'a');g.enableVertexAttribArray(a);g.vertexAttribPointer(a,2,g.FLOAT,0,0,0);
  const ur=g.getUniformLocation(p,'r'),ut=g.getUniformLocation(p,'t'),ul=g.getUniformLocation(p,'l'),
        rs=()=>{c.width=innerWidth*.5|0;c.height=innerHeight*.5|0;g.viewport(0,0,c.width,c.height)};
  rs();addEventListener('resize',rs);
  let last=-1e9;
  (function f(n){
    requestAnimationFrame(f);
    // Half the frames and nothing while the page is hidden: the sky is ambience,
    // not information, and it must not keep the GPU busy behind another app.
    if(document.hidden||n-last<33)return;
    last=n;
    LL+=(TH-LL)*.07;
    g.uniform2f(ur,c.width,c.height);g.uniform1f(ut,n/1000);g.uniform1f(ul,LL);g.drawArrays(5,0,4);
  })(0);
}
/* The page has no theme switch of its own: it wears whatever the client wears,
   pushed in by CatSetTheme(). The OS preference is only the browser fallback. */
function setT(t){
  document.documentElement.dataset.t=t;
  TH=t=='light'?1:0;
  const m=document.querySelector('meta[name=theme-color]');
  if(m)m.content=TH?'#f4f2fa':'#07060c';
  if(cur){rechart()}
}
function rechart(){
  const cv=$('#sp');
  if(cv)chart(cv,cur.h);
  const rg=$('#shrg');
  if(rg&&cur.h&&cur.h.length){
    rg.innerHTML=`<span>${fa(Math.min(...cur.h))}</span><span>${fa(Math.max(...cur.h))}</span>`;
  }
}

/* ── chart ───────────────────────────────────────────────────────────── */
/* Monochrome like the native chart: one line, a fill that fades out, a hairline
   floor and a single dot on the latest price. The line draws itself in once. */
function chart(cv,v){
  if(!cv||!v||!v.length)return;
  const w=cv.clientWidth||300,h=cv.clientHeight||132;
  if(!w)return;
  const d=Math.min(devicePixelRatio||1,2);
  cv.width=w*d;cv.height=h*d;
  const x=cv.getContext('2d');x.setTransform(d,0,0,d,0,0);
  const cs=getComputedStyle(document.documentElement);
  const ink=cs.getPropertyValue('--fg').trim()||'#fff';
  const hair=cs.getPropertyValue('--sep').trim()||'rgba(255,255,255,.11)';
  const ac=cs.getPropertyValue('--ac').trim()||'#9d5cff';
  const L=2,Rr=w-2,T=10,B=h-14;
  const mn=Math.min(...v),mx=Math.max(...v),rg=Math.max(1,mx-mn);
  const stepX=(Rr-L)/(v.length-1);
  const pt=i=>[L+stepX*i,B-((v[i]-mn)/rg)*(B-T)];
  const stroke=()=>{
    x.beginPath();v.forEach((_,i)=>i?x.lineTo(...pt(i)):x.moveTo(...pt(i)));
    x.strokeStyle=ink;x.lineWidth=2;x.lineJoin='round';x.lineCap='round';x.stroke();
    const g=x.createLinearGradient(0,T,0,B);
    g.addColorStop(0,ac+'55');g.addColorStop(1,ac+'00');
    x.lineTo(Rr,B);x.lineTo(L,B);x.closePath();x.fillStyle=g;x.fill();
    const e=pt(v.length-1);
    x.beginPath();x.arc(e[0],e[1],5,0,7);x.fillStyle=ac+'33';x.fill();
    x.beginPath();x.arc(e[0],e[1],2.8,0,7);x.fillStyle=ink;x.fill();
  };
  x.clearRect(0,0,w,h);
  x.beginPath();x.moveTo(L,B+.5);x.lineTo(Rr,B+.5);x.strokeStyle=hair;x.lineWidth=1;x.stroke();
  if(matchMedia('(prefers-reduced-motion: reduce)').matches){stroke();return}
  const t0=performance.now();
  (function f(now){
    const t=Math.min(1,(now-t0)/520),e=1-Math.pow(1-t,3);
    x.clearRect(0,0,w,h);
    x.beginPath();x.moveTo(L,B+.5);x.lineTo(Rr,B+.5);x.strokeStyle=hair;x.lineWidth=1;x.stroke();
    x.save();x.beginPath();x.rect(0,0,L+stepX*(v.length-1)*e+1,h);x.clip();stroke();x.restore();
    if(t<1)requestAnimationFrame(f);
  })(t0);
}

// effects
function confetti(){const c=$('#cf'),x=c.getContext('2d');c.width=innerWidth;c.height=innerHeight;const co=['#9d5cff','#7c3aed','#c4a1ff','#f0abfc','#ffffff'],p=Array.from({length:120},()=>({x:innerWidth/2,y:innerHeight*.5,vx:(R()-.5)*14,vy:-R()*16-4,s:R()*6+3,c:co[R()*5|0],r:R()*6,v:(R()-.5)*.4}));let t=0;(function f(){x.clearRect(0,0,c.width,c.height);p.forEach(q=>{q.vy+=.4;q.x+=q.vx;q.y+=q.vy;q.r+=q.v;x.save();x.globalAlpha=Math.max(0,1-t/110);x.translate(q.x,q.y);x.rotate(q.r);x.fillStyle=q.c;x.fillRect(-q.s/2,-q.s/4,q.s,q.s/2);x.restore()});++t<110?requestAnimationFrame(f):x.clearRect(0,0,c.width,c.height)})()}
function upBal(){const b=$('#bk'),l=$('#bal');if(!b.dataset.i){b.innerHTML=ic('back',22);b.dataset.i='1'}l.innerHTML=ic('star',18)+fa(bal)}
