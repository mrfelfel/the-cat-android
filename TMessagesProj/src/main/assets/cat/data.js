/* Static content and page state for the Cat panel. Nothing here touches the DOM.
   HOME_DEFAULT is the bundled fallback of the server's home config: the page
   renders from CatHome (this shape) and the app may replace it wholesale with
   CatApplyConfig. Identity is handles only — no Persian names anywhere a user,
   owner or bidder is named. */
let route='home',ST={g:0,b:0,m:0,k:-1,s:0,q:'',w:0},bal=0,cl={1:1},applied=0,cur=null,step=0,bidOpen=false;
/* Filled by the app through CatApplyState(). Zeros until it does: the panel must
   never invent a balance or a score the account does not have. */
let HUB={score:0,next:0,level:1,floor:0};
let ME={name:'کاربر کت',photo:''};
const BIDS={};                       // listing id -> my offer, in points
/* Wallet rates until a server config says otherwise. */
let PRICES={tomanPerPoint:10,pointsPerStar:100};
const toman=p=>p*PRICES.tomanPerPoint, starOf=p=>p/PRICES.pointsPerStar;

/* Feature switches. Server (cat_home_config.features) and the brand layer may
   turn a key off; neither can force a key on against the other. appsBazaar is
   retired — the apps-bazaar tile is gone and the key stays false. */
const FEATURES={market:true,charge:true,games:true,premium:true,stars:true,invite:true,board:true,groups:true,near:true,appsBazaar:false};
const feat=k=>!!FEATURES[k];

/* ── identity ──────────────────────────────────────────────────────────── */
/* Users and groups are addressed by handle. Market owners, bidders and board
   entries all name themselves this way — the system has no Persian names. */
const HANDLES=['zeytoon','mina','amir','hanieh','kiyan','parisa','behnam','setare','reza','nia','catroom','meowking'];

/* ── market ────────────────────────────────────────────────────────────── */
const RC=['#f0abfc','#c084fc','#a78bfa','#818cf8','#94a3b8'],RN=['افسانه‌ای','حماسی','کمیاب','خاص','معمولی'],SORT=['جدیدترین','ارزان‌ترین','گران‌ترین','کوتاه‌ترین'];
const len=n=>n.replace(/[^a-z0-9]/gi,'').length,rar=n=>{const l=len(n);return l<=3?0:l==4?1:l==5?2:l<8?3:4};
/* Deterministic noise so a listing keeps the same owners, offers and history
   across every re-render — random data would make the page look broken. */
const rnd=s=>{const x=Math.sin(s*12.9898)*43758.5453;return x-Math.floor(x)};
const AGO=['۲ روز پیش','۵ روز پیش','هفته پیش','دیروز','۳ ساعت پیش'];
const mk=(id,n,k,st)=>{
  const p=Math.max(900,Math.round(2e5/len(n)**2/100)*100);
  const h=Array.from({length:14},(_,i)=>Math.round(p*(.55+.5*(i/13)+(rnd(id*31+i)-.5)*.16)));
  return{id,n,k,st,p:st==2?0:p,h,owner:HANDLES[id%HANDLES.length],ownerId:9000+id};
};
let MK=['cat','meow','kitty','paws','whisker','nova','luna','pixel','tiger','shadow','Meow King','+888 0420'].map((n,i)=>mk(i+1,n,i>9?i-9:0,i%4?0:1)),MY=[mk(101,'catroom',0,2),mk(102,'zeytoon',0,2)];
const nm=l=>l.k?l.n:'@'+l.n,gl=['@','Aa','#'];
const handleOf=l=>'@'+(l.owner||'');
/* A listing without a price still has history, so an owned asset shows the
   value it last traded at instead of a blank sheet. */
const est=l=>l.p||(l.h&&l.h.length?l.h[l.h.length-1]:0);

/* ── home: server-editable content, bundled fallback ───────────────────── */
/* Every section below is plain data. The server sends the same shape in
   cat_home_config; page rendering is a pure function of this object. */
const HOME_DEFAULT={
  v:1,
  sections:[
    {t:'wallet'},
    {t:'tiles',id:'qg',items:[
      {route:'games',label:'بازی‌ها',icon:'game',on:true},
      {route:'board',label:'برترین‌ها',icon:'trophy',on:true},
      {route:'invite',label:'ماموریت‌ها',icon:'gift',on:true},
      {route:'market',label:'بازار',icon:'shop',on:true},
      {route:'premium',label:'پرمیوم',icon:'crown',on:true},
      {route:'stars',label:'استارز',icon:'star',on:true},
      {route:'charge',label:'شارژ',icon:'bolt',on:true}
    ]},
    {t:'car',id:'groups',title:'برترین گروه‌ها',on:true,items:[
      {title:'irgamers',sub:'۱۲٫۴K عضو',badge:'رتبه ۱',link:'cr0.ir/irgamers'},
      {title:'catlovers',sub:'۸٫۱K عضو',badge:'رتبه ۲',link:'cr0.ir/catlovers'},
      {title:'namemarket',sub:'۵٫۹K عضو',badge:'رتبه ۳',link:'cr0.ir/namemarket'},
      {title:'mafianight',sub:'۴٫۲K عضو',badge:'رتبه ۴',link:'cr0.ir/mafianight'},
      {title:'wordfa',sub:'۳٫۸K عضو',badge:'رتبه ۵',link:'cr0.ir/wordfa'},
      {title:'starbazar',sub:'۲٫۵K عضو',badge:'رتبه ۶',link:'cr0.ir/starbazar'}
    ]},
    /* Promoted profile listings — owners pay to feature their listing. Market
       ids, so a card opens the same buy sheet as the market. */
    {t:'car',id:'ads',title:'آگهی شده‌ها',on:true,items:[{listingId:2},{listingId:4},{listingId:5},{listingId:7},{listingId:10}]},
    {t:'car',id:'hot',title:'داغ ترین‌ها',on:true,items:[
      {title:'@meow',sub:'+۲۲٪ این هفته',badge:'۱۲ پیشنهاد تازه',link:'cr0.ir/meow'},
      {title:'@nova',sub:'+۱۵٪ این هفته',badge:'حراج داغ',link:'cr0.ir/nova'},
      {title:'@+888 0420',sub:'+۹٪ این هفته',badge:'کمیاب',link:'cat://listing/12'},
      {title:'@pixel',sub:'+۷٪ این هفته',badge:'۳ خرید امروز',link:'cr0.ir/pixel'},
      {title:'@tiger',sub:'+۴٪ این هفته',badge:'پیشنهاد تازه',link:'cr0.ir/tiger'}
    ]},
    {t:'car',id:'near',title:'نزدیک‌ترین‌ها',on:true,items:[
      {title:'@goldis',sub:'۳۵۰ متر',badge:'کافه و رستوران',link:'cat://place/1'},
      {title:'@energym',sub:'۸۰۰ متر',badge:'ورزشی',link:'cat://place/2'},
      {title:'@maah',sub:'۱٫۲ کیلومتر',badge:'خدماتی',link:'cat://place/3'},
      {title:'@shabdarou',sub:'۱٫۸ کیلومتر',badge:'سلامت',link:'cat://place/4'}
    ]}
  ],
  /* Games open bot mini apps; the link itself is server data. */
  games:[
    {id:'dots',title:'نقطه‌خط',sub:'دو نفره یا مقابل ربات',players:'۲ نفر',reward:40,tier:3,cat:0,icon:'game',badge:'داغ',link:'cat://miniapp/catgamesbot?startapp=dots',on:true},
    {id:'mafia',title:'مافیا',sub:'بازی گروهی با گرداننده خودکار',players:'۸ تا ۱۵ نفر',reward:120,tier:1,cat:0,icon:'users',badge:'جدید',link:'cat://miniapp/mafiabot?startapp=table',on:true},
    {id:'word',title:'حدس کلمه',sub:'کلمه‌ی مخفی را پیدا کن',players:'۱ نفر',reward:25,tier:2,cat:1,icon:'text',badge:'',link:'cat://miniapp/wordbot',fallback:'cr0.ir/wordbot',on:true},
    {id:'speed',title:'مسابقه سرعت',sub:'سریع‌ترین پاسخ برنده است',players:'۲ تا ۶ نفر',reward:60,tier:1,cat:0,icon:'bolt',badge:'',link:'cat://miniapp/speedbot',on:true}
  ],
  /* Charge / bills. method is the checkout rail; catalog tells the server
     which product list to price. Whole block can be switched off. */
  charge:[
    {id:'mci',title:'خرید شارژ',sub:'همراه اول · ایرانسل · رایتل',method:'zibal',catalog:'charge',icon:'bolt',on:true},
    {id:'net',title:'بسته اینترنت',sub:'روزانه · هفتگی · ماهانه',method:'zibal',catalog:'internet',icon:'bolt',on:true},
    {id:'bill',title:'پرداخت قبض',sub:'برق · گاز · آب',method:'zibal',catalog:'bill',icon:'tag',on:true},
    {id:'ins',title:'بیمه‌ی موبایل',sub:'پوشش سرقت و آسیب',method:'zibal',catalog:'insurance',icon:'lock',on:true}
  ],
  features:null,   // null = FEATURES default
  prices:null      // null = PRICES default
};
/* The active document: the server's, once CatApplyConfig has arrived. */
let HOME=HOME_DEFAULT;

// ---- board (handles, not names)
const N=HANDLES,MD=['#c4a1ff','#a78bfa','#818cf8'],AC=['#c4a1ff','#a78bfa','#f0abfc','#818cf8','#c084fc'];
const bd=p=>Array.from({length:20},(_,i)=>({n:'@'+N[i%N.length],s:98000-i*2100-p*900,l:30-(i>>1),r:i+1}));
/* Stars/Premium rows are labels + local price fallback only; the real amounts
   and the purchase itself come from the app's own product system. */
const PREM=[['پرمیوم ۱ ماهه','تم‌های ویژه · حذف تبلیغات',450000],['پرمیوم ۶ ماهه','۲۰٪ صرفه‌جویی',2150000],['پرمیوم ۱۲ ماهه','۳۵٪ صرفه‌جویی',3500000]];
const STARP=[['۱۰۰ ستاره','هدیه‌ی شروع',99000,100],['۵۰۰ ستاره','محبوب‌ترین',450000,500],['۲۰۰۰ ستاره','برای حرفه‌ای‌ها',1650000,2000]];
/* Server kill-switches (appConfig premium_purchase_blocked / stars_purchase_blocked). */
let PREMLOCK=false,STARSLOCK=false;
// ---- invite
const CODE='CAT7K2M9',M=[[1,300,'#818cf8'],[3,800,'#a78bfa'],[5,1500,'#c084fc'],[10,5000,'#f0abfc']],FR=[['@mina',1,500,'۲ روز پیش'],['@amir',1,500,'۵ روز پیش'],['@kiyan',1,500,'هفته پیش'],['@nia',0,0,'دعوت شده']],ACT=3;
const LINK='cr0.ir/?start='+CODE;