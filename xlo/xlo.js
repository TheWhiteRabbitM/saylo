// Every illustration is an SVG whose pose is a function of time: f(t) with t in seconds, looping every `p`.
// Only the ones on screen run. `still` is the pose shown when motion is off.
{
const N='#0f1530',B='#2f5fe6',S='#5b8cff',C='#27aee8',W='#fff',G='#26304f',P='#dfe8ff',M='#3e6fe8',L='#b9c8f5';
const cl=(x,a=0,b=1)=>Math.min(b,Math.max(a,x)),sg=(t,a,b)=>cl((t-a)/(b-a)),out=x=>1-(1-x)**3,io=x=>x<.5?4*x**3:1-(2-2*x)**3/2,bk=x=>1+2.4*(x-1)**3+1.4*(x-1)**2,mix=(a,b,k)=>a+(b-a)*k;
const pop=(t,a,d=.45)=>t<a?0:bk(sg(t,a,a+d));                 // appears with a small overshoot
const win=(t,a,b,d=.35)=>out(sg(t,a,a+d))*(1-io(sg(t,b,b+d)));  // visible between a and b
const g=(k,s,x=0,y=0)=>`<g transform="translate(${x} ${y})"><g data-k="${k}">${s}</g></g>`;
const r=(x,y,w,h,q,f,e='')=>`<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${q}" fill="${f}" ${e}/>`;
const c=(x,y,q,f,e='')=>`<circle cx="${x}" cy="${y}" r="${q}" fill="${f}" ${e}/>`;
const T=(s,x,y,z=16,f=W,e='')=>`<text x="${x}" y="${y}" font-size="${z}" fill="${f}" ${e}>${s}</text>`;
const mid='text-anchor="middle"';
const lock=(x,y,h,f=W)=>`<svg x="${x-h*.366}" y="${y-h/2}" width="${h*.732}" height="${h}" style="color:${f};width:${h*.732}px;height:${h}px" viewBox="28 19 52 71"><use href="#lock"/></svg>`;
const bub=(w,h,s,me,f)=>`<path d="${me?`M18 0H${w-18}Q${w} 0 ${w} 18V${h-6}Q${w} ${h} ${w-6} ${h}H18Q0 ${h} 0 ${h-18}V18Q0 0 18 0`:`M18 0H${w-18}Q${w} 0 ${w} 18V${h-18}Q${w} ${h} ${w-18} ${h}H6Q0 ${h} 0 ${h-6}V18Q0 0 18 0`}Z" fill="${f||(me?M:G)}"/>${s}`;
const say=(s,w,me,f,tf)=>bub(w,38,T(s,14,24.5,15.5,tf||W),me,f);
const av=(x,y,q,l,f,tf=W)=>c(x,y,q,f)+T(l,x,y+q*.36,q,tf,mid+' font-weight="700"');
const phone=(x,y,w,h,s,f='#10162b')=>`<g transform="translate(${x} ${y})">${r(0,0,w,h,w*.15,'#05070f')}${r(w*.035,w*.035,w*.93,h-w*.07,w*.12,f)}${s}</g>`;
const heart='M0 7C-14 -3 -8 -13 0 -6C8 -13 14 -3 0 7Z',tick='M-9 0L-3 7L10 -7';
const ck=(x,y,q,f=C)=>c(x,y,q,f)+`<path d="${tick}" transform="translate(${x} ${y}) scale(${q/18})" fill="none" stroke="#0b0f1e" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>`;
const hill=(w,h,u='')=>r(0,0,w,h,0,'#bfe6fa')+`<g ${u}>${c(w*.74,h*.27,h*.12,W)}</g><path d="M${-w*.1} ${h}Q${w*.3} ${h*.1} ${w*.68} ${h}Z" fill="${B}"/><path d="M${w*.35} ${h}Q${w*.75} ${h*.35} ${w*1.15} ${h}Z" fill="${N}"/>`;
const S_={};

const ico=(x,y,h,f=W)=>`<svg x="${x-h*.558}" y="${y-h/2}" width="${h*1.115}" height="${h}" style="color:${f};width:${h*1.115}px;height:${h}px" viewBox="25 28 58 52"><use href="#xl"/></svg>`;
// ---- the app's own screens, in its own units (a phone 411 wide): positions, colours, icons and words are those of XLo
const INK='#0b0f1e',MIST='#eef2ff',MUT='#b8c2de',LINE='#1b2240',A_='#5b8cff',BO='font-weight="700"',RE='font-weight="500"';
const I={tick:'M4.5,12.5 L9.5,17.5 L19.5,7',doc:'M5,3.5 L19,3.5 L19,20.5 L5,20.5 Z M8,8 L16,8 M8,12 L16,12 M8,16 L13,16',home:'M3.5,10.5 L12,3.5 L20.5,10.5 L20.5,20.5 L14.5,20.5 L14.5,14.5 L9.5,14.5 L9.5,20.5 L3.5,20.5 Z',find:'M10.5,3.5 A7,7 0 1 1 10.5,17.5 A7,7 0 1 1 10.5,3.5 Z M15.6,15.6 L20.5,20.5',bell:'M5,17 L19,17 L17.5,14.5 L17.5,9.5 A5.5,5.5 0 0 0 6.5,9.5 L6.5,14.5 Z M9.5,20 A2.7,2.7 0 0 0 14.5,20',mail:'M3.5,5.5 L20.5,5.5 L20.5,18.5 L3.5,18.5 Z M3.5,7.5 L12,13.5 L20.5,7.5',reply:'M9.5,4 L14.5,4 A6.5,6.5 0 0 1 14.5,17 L12,17 L8,20.5 L8,16.8 A6.5,6.5 0 0 1 9.5,4 Z',mark:'M6,3.5 L18,3.5 L18,20.5 L12,16 L6,20.5 Z',share:'M12,15 L12,3.5 M7.5,8 L12,3.5 L16.5,8 M4.5,14 L4.5,20.5 L19.5,20.5 L19.5,14',photo:'M3.5,5 L20.5,5 L20.5,19 L3.5,19 Z M3.5,16 L9,11 L13,15 L16,12.5 L20.5,16 M15.5,8.5 L15.6,8.5',gif:'M5,4.5 L19,4.5 A1.5,1.5 0 0 1 20.5,6 L20.5,18 A1.5,1.5 0 0 1 19,19.5 L5,19.5 A1.5,1.5 0 0 1 3.5,18 L3.5,6 A1.5,1.5 0 0 1 5,4.5 Z M10,10 A2.2,2.2 0 1 0 10,14 L10,12.3 L8.8,12.3 M12.8,9.5 L12.8,14.5 M15.5,14.5 L15.5,9.5 L18,9.5 M15.5,12 L17.6,12',add:'M12,3.5 A8.5,8.5 0 1 1 12,20.5 A8.5,8.5 0 1 1 12,3.5 Z M12,8 L12,16 M8,12 L16,12',plus:'M12,4.5 L12,19.5 M4.5,12 L19.5,12',swap:'M3.5,8.5 L7,5 L10.5,8.5 M7,5.5 L7,18 L13,18 M20.5,15.5 L17,19 L13.5,15.5 M17,18.5 L17,6 L11,6',like:'M12,20.5 C7,16.8 3,13.3 3,8.9 A4.7,4.7 0 0 1 12,6.8 A4.7,4.7 0 0 1 21,8.9 C21,13.3 17,16.8 12,20.5 Z',more:'M5,10.4 A1.6,1.6 0 1 1 5,13.6 A1.6,1.6 0 1 1 5,10.4 Z M12,10.4 A1.6,1.6 0 1 1 12,13.6 A1.6,1.6 0 1 1 12,10.4 Z M19,10.4 A1.6,1.6 0 1 1 19,13.6 A1.6,1.6 0 1 1 19,10.4 Z',star:'M12,3.5 L14,10 L20.5,12 L14,14 L12,20.5 L10,14 L3.5,12 L10,10 Z',del:'M4,6.5 L20,6.5 M9,6.5 L9,4 L15,4 L15,6.5 M6,6.5 L7,20 L17,20 L18,6.5 M10,10.5 L10,16 M14,10.5 L14,16',x:'M5 5L19 19M19 5L5 19',back:'M20 12H4M11 5L4 12L11 19'};
const ic=(n,x,y,s=18,f=MUT,full)=>`<path d="${I[n]}" transform="translate(${x-s/2} ${y-s/2}) scale(${s/24})" ${full?`fill="${f}"`:`fill="none" stroke="${f}" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"`}/>`;
const PP={Ada:['#064e3b','#d1fae5'],Leo:['#1e3a8a','#dbeafe'],Marta:['#064e3b','#d1fae5'],Nora:['#262626','#e5e5e5'],Omar:['#1e3a8a','#dbeafe']};
const HA={Ada:'adabakes.04',Leo:'leonardo.31',Marta:'martarun.12',Nora:'northgate.27',Omar:'omarwrites.40'};
const face=(n,x,y,q=20)=>c(x,y,q,PP[n][0])+T(n[0],x,y+q*.37,q*1.05,PP[n][1],mid+' '+BO);
const mn=n=>`<tspan ${BO} fill="${MIST}">${n}</tspan>`;
const num=(n,x,y,f=MUT)=>n?T(n,x+13,y+4.5,13,f,RE):'';
const acts=(y,n,x0=73,lk,sh)=>[['reply',n],['swap',sh],['like',lk],['mark'],['share']].map(([k,q],i)=>{const x=x0+(386-x0)*i/4;return ic(k,x,y)+num(q,x,y)}).join('');
const dots=(y,x=377)=>ic('more',x,y,20,MUT,1);
// One post as the timeline shows it: 101.5 high, plus 24 for each line after the first. `o` can add likes (lk), shares (sh),
// a line above that says why it is there (why, 24 more) and a picture ([height, drawing], 16 more than its height).
const post=(y,n,ago,lines,re,to,o={})=>{const w=o.why?24:0,m=(lines.length-1)*24+(to?18:0),q=o.pic?o.pic[0]+16:0,H=101.5+m+q;return `<g transform="translate(0 ${y})">${r(0,-.5,411,H+w+.5,0,INK)}${w?ic(o.why[0],48,16,16,MUT,o.why[0]==='like')+T(o.why[1],64,21,14,MUT,BO):''}<g transform="translate(0 ${w})">${face(n,36,34.5)}<text x="64" y="31" font-size="16" fill="${MUT}" ${RE}>${mn(n)}<tspan dx="8">@${HA[n]} · ${ago}</tspan></text>${dots(24.5)}${to?T('Replying to @'+to,64,49,14,MUT,RE):''}${lines.map((s,i)=>T(s,64,51+i*24+(to?18:0),16,MIST,RE)).join('')}${o.pic?`<g transform="translate(64 ${66+m})">${o.pic[1]}</g>`:''}${acts(78+m+q,re,73,o.lk,o.sh)}${r(0,H-.5,411,.8,0,LINE)}</g></g>`};
const pill=(k,s,x2,y,w,f=A_,tf=W)=>g(k,r(-w/2,-20,w,40,20,f)+T(s,0,5.7,16,tf,mid+' '+BO),x2-w/2,y+20);
const nav=(H,on=0,n=2)=>r(0,H-52.5,411,53,0,INK)+r(0,H-52.5,411,.8,0,LINE)+['home','find','bell','mail'].map((k,i)=>ic(k,51.5+i*102.7,H-26,26,i===on?MIST:MUT,i===on&&k==='home')).join('')+(n?r(259,H-44.5,17,17,8.5,A_)+T(n,267.5,H-31.7,12,W,mid+' '+BO):'');
const plus=(H,k)=>g(k,c(0,0,28,A_)+ic('plus',0,0,24,W),367,H-97);
const TOP=101.5;  // the bar and the two tabs: the first post starts here
const top_=me=>{const tab=(s,x,on,w)=>T(s,x,83.5,16,on?MIST:MUT,mid+' '+(on?BO:RE))+(on?r(x-w/2,97,w,4,2,A_):'');return r(0,0,411,TOP,0,INK)+face('Nora',32,26.5,16)+ico(205.5,26.5,25,A_)+tab('For you',102.75,!me,56)+tab('Following',308.25,me,72)+r(0,101,411,.8,0,LINE)};
const bar_=s=>r(0,0,411,53,0,INK)+ic('back',28,26.5,24,MIST)+T(s,66,32.5,18,MIST,BO);
const tools=(H,lines)=>lines.map((s,i)=>T(s,16,H-84+i*20,14,A_,RE)).join('')+r(0,H-49,411,.8,0,LINE)+ic('photo',28,H-23.5,24,A_)+ic('gif',76,H-23.5,24,A_)+c(340,H-23.5,10,'none',`stroke="${LINE}" stroke-width="2"`)+ic('add',383,H-23.5,24,A_);
const NOTE=['Everyone can read and copy this post. It may leave the','network after a while.'];
const typed=(k,x=71,y=94.5)=>`<text data-k="${k}" x="${x}" y="${y}" font-size="16" fill="${MIST}" ${RE}></text>`;
// the phone around a screen: `id` must be unique in the page
let dn=0;const dev=(x,y,w,H,s)=>{const id='dv'+dn++;return `<g transform="translate(${x} ${y}) scale(${w/435})">${r(0,0,435,H+58,54,'#05070f')}<clipPath id="${id}"><rect width="411" height="${H+34}" rx="42"/></clipPath><g transform="translate(12 12)" clip-path="url(#${id})">${r(0,0,411,H+34,0,INK)}<g transform="translate(0 34)">${s}</g>${r(0,0,411,34,0,INK)}${T('9:41',34,24,15,MIST,BO)}${c(205.5,18,9,'#000')}</g></g>`};
const press=(e,k,t,a)=>{const u=sg(t,a,a+.35);e[k].set(0,0,1-Math.sin(u*Math.PI)*.12)};
const type=(e,k,s,t,a,b)=>{const n=Math.round(s.length*sg(t,a,b));e[k].textContent=s.slice(0,n)+(t>a-.4&&t<b+.6&&Math.floor(t*2.4)%2?'|':'')};
const HI='Hello from the north gate';

const BREAD=['New bread recipe, first try. It’s flat.'],COAT=['Who left a red coat at my place? It’s been','here since Sunday.'],LAKE=['Long day. The lake was worth it, even with','the rain.'],RADIO=['Does anyone still fix radios? Mine only','gets the weather.'];
const FEED=post(0,'Ada','4m',BREAD,1,'',{lk:3})+post(101.5,'Leo','47m',COAT,2,'',{sh:1})+post(227,'Nora','3h',['The market opens at nine.'],1,'',{lk:2})+post(328.5,'Ada','5h',LAKE,'','',{lk:4})+post(454,'Marta','7h',['Ten kilometres before breakfast.'],3)+post(555.5,'Leo','9h',RADIO,1)+post(681,'Nora','11h',['Rain on the stalls again.']);
const list_=(s,k='')=>`<g transform="translate(0 ${TOP})"><g ${k&&`data-k="${k}"`}>${s}</g></g>`;
// "For you": posts from everybody, with the reason above. A picture from somebody you don't follow stays covered until you tap it.
const PIC=(k='')=>[186,r(0,0,331,186,16,'#141a2e')+T('Image from someone you don’t follow. Tap',165.5,87,14,MUT,mid+' '+RE)+T('to see it.',165.5,107,14,MUT,mid+' '+RE)+(k?`<clipPath id="${k}c"><rect width="331" height="186" rx="16"/></clipPath><g data-k="${k}" clip-path="url(#${k}c)">${hill(331,186)}</g>`:'')];
const FY=k=>post(0,'Ada','4m',BREAD,1,'',{lk:3,why:['reply','Leo replied']})+post(125.5,'Marta','1h',['The lake, before the rain.'],'','',{sh:1,why:['swap','Ada shared'],pic:PIC(k)})+post(453,'Leo','47m',COAT,2,'',{sh:1})+post(578.5,'Omar','2h',['First post. Is anybody here?'],'','',{why:['star','New voice']})+post(704,'Marta','7h',['Ten kilometres before breakfast.'],3);

S_.hero={v:[300,632],p:12,still:8.5,h:()=>dev(0,0,300,857,`<g data-k="home">${list_(g('new',post(0,'Nora','now',[HI]))+`<g data-k="old">${FEED}</g>`)}${top_(1)}${nav(857)}${plus(857,'fab')}</g><g data-k="wr">${r(0,0,411,857,0,INK)}${ic('x',28,26.5,24,MIST)}${pill('bt','Post',395,6.5,66)}${face('Nora',36,89)}${typed('tx')}${tools(857,NOTE)}</g>`),
 f(t,e){const wr=win(t,1.6,5.6,.3),z=1-io(sg(t,11.3,11.7)),k=t>5.6?out(sg(t,5.8,6.4))*z:0;press(e,'fab',t,1.1);press(e,'bt',t,5.2);type(e,'tx',HI,t,2.3,4.6);e.wr.set(0,(1-wr)*30,1,wr);e.old.set(0,k*101.5);e.new.set(0,(1-k)*-101.5,1,k)}};

// the opening: XLo as it is today, a feature at a time. CAP is the label above the phone: [words, from, to].
const CAP=[['Posts, and why you see them',.8,3.9],['Like, reply, share, keep',4.3,7.1],['Pictures wait for your tap',7.6,10.8],['Whole articles, signed',11.3,17.6],['Say it under your username',18.1,24.2]],RED='#ff5674',OP='Found the owner of the red coat';
S_.open={v:[480,580],p:25,still:3,h:()=>dev(54,46,372,857,`<g data-k="fy">${list_(post(0,'Ada','4m',BREAD,1,'',{why:['reply','Leo replied']})+g('hb',ic('like',0,0,18,MUT),229.5,102)+g('hr',ic('like',0,0,18,RED,1),229.5,102)+`<text data-k="hn" x="242.5" y="106.5" font-size="13" ${RE}></text>`
 +post(125.5,'Marta','1h',['The lake, before the rain.'],'','',{sh:1,why:['swap','Ada shared'],pic:PIC('opic')})+post(453,'Leo','2h',['Read this one on the train.'],2,'',{lk:5,why:['star','New voice'],pic:ACARD('o')})+`<rect data-k="tp" x="64" y="543" width="331" height="264" rx="16" fill="#fff"/>`+post(858.5,'Ada','5h',LAKE,'','',{lk:4}),'sc')}${top_()}</g>
<g data-k="fo">${list_(g('n',post(0,'Nora','now',[OP]))+`<g data-k="old">${FEED}</g>`)}${top_(1)}</g>
<g data-k="art">${r(0,0,411,857,0,INK)}<clipPath id="orb"><rect y="53" width="411" height="804"/></clipPath><g clip-path="url(#orb)"><g data-k="as">${T(ART,16,96,25,MIST,BO)}${face('Omar',36,137)}${T('Omar',64,133,16,MIST,BO)}${T('@'+HA.Omar,64,152,14,MUT,RE)}${ic('tick',27,187,18,A_)}${T('Signed by this account, unchanged',44,192,14,MUT,RE)}<clipPath id="orc"><rect width="379" height="213" rx="16"/></clipPath><g transform="translate(16 214)" clip-path="url(#orc)">${hill(379,213)}</g>${['For nine years the last train left at six. Now','there is one at midnight again, and people are','already bringing pillows.','','I took it on the first night. Eleven of us, one','guitar, and a conductor who knew every stop','by the smell of the bakeries.'].map((x,i)=>T(x,16,464+i*26,17,MIST,RE)).join('')}</g></g>${bar_('Article')}</g>
<g data-k="wr">${r(0,0,411,857,0,INK)}${ic('x',28,26.5,24,MIST)}${pill('bt','Post',395,6.5,66)}${face('Nora',36,89)}${typed('tx')}</g>`)+g('cp',`<rect data-k="cpb" y="-22" height="44" rx="22" fill="#fff"/><text data-k="cpt" y="6.5" font-size="19" font-weight="700" text-anchor="middle" fill="${N}"></text>`,240,40),
 f(t,e){const n=CAP.findIndex(x=>t<x[2]+.3),[w,a0,a1]=CAP[n<0?CAP.length-1:n],cv=pop(t,a0)*(1-io(sg(t,a1,a1+.25)));if(e.cpt.textContent!==w){e.cpt.textContent=w;let z=0;try{z=e.cpt.getComputedTextLength()}catch{}z=(z||w.length*9.8)+44;e.cpb.setAttribute('width',z);e.cpb.setAttribute('x',-z/2)}e.cp.set(0,(1-cv)*14,1,cl(cv));
  const end=1-io(sg(t,24.4,24.9)),lk=pop(t,5);e.hb.set(0,0,1,t<5?1:0);e.hr.set(0,0,lk,cl(lk));e.hn.textContent=t<5?3:4;e.hn.setAttribute('fill',t<5?MUT:RED);
  e.sc.set(0,-125.5*io(sg(t,7.2,8))-327.5*io(sg(t,11,11.9)));e.opic.set(0,0,1,out(sg(t,9,9.4)));e.tp.set(0,0,1,Math.sin(sg(t,12.9,13.3)*Math.PI)*.14);
  const a=win(t,13.3,17.5,.35);e.art.set((1-a)*60,0,1,a);e.as.set(0,-120*io(sg(t,14.8,16.8)));
  const q=win(t,18,21.3,.3);e.wr.set(0,(1-q)*30,1,q);type(e,'tx',OP,t,18.6,20.6);press(e,'bt',t,20.9);
  const k=out(sg(t,21.6,22.3));e.fy.set(0,0,1,t<18.4?cl(sg(t,0,.4)):0);e.fo.set(0,0,1,t>18.4?end:0);e.old.set(0,k*101.5);e.n.set(0,(1-k)*-101.5,1,k)}};

S_.word={v:[900,300],p:9,still:6,h:()=>{const w='font-weight="700" letter-spacing="-5"';return `<g data-k="x">${T('X',0,170,170,'currentColor',w+' text-anchor="end"')}</g><g data-k="say">${T('Say',0,170,170,'currentColor',w+' text-anchor="end"')}</g><g data-k="lo">${T('Lo',0,170,170,'var(--link)',w)}</g>${['X, what you don’t know yet','SayLo, our private messenger','XLo'].map((x,i)=>`<g data-k="c${i}">${T(i<2?x:'Public posts, real name optional',450,262,34,'var(--soft)',mid)}</g>`).join('')}`},
 f(t,e){const s=win(t,2.5,5,.5),j=io(sg(t,4.9,5.7))*(1-io(sg(t,8.4,8.8))),a=win(t,.1,2.1,.4);e.x.set(mix(505,440,j),0,1,Math.max(a,j));e.say.set(480,j*50,1,s*(1-j));e.lo.set(mix(480,440,j),0,1,Math.max(s,j));e.c0.set(0,0,1,a);e.c1.set(0,0,1,win(t,2.6,4.9));e.c2.set(0,0,1,j)}};

S_.loud={v:[800,400],p:9,still:4.6,h:()=>`${T('SayLo',200,52,24,L,mid)}${T('XLo',600,52,24,L,mid)}${r(399,40,2,320,1,'#33406f')}`
 +g('a',bub(184,56,T('See you at eight',20,35,20),1),108,110)+av(108,300,34,'N',C,INK)+av(292,300,34,'L',S,INK)+`<path data-k="ln" d="M150 300H250" stroke="${S}" stroke-width="4" stroke-dasharray="2 13" stroke-linecap="round"/>`+g('lk',lock(0,0,42,S),200,250)
 +g('b',`<g transform="translate(-164 -46) scale(.8)">${r(-6,-8,422,118,18,INK)}<clipPath id="lc"><rect width="411" height="100"/></clipPath><g clip-path="url(#lc)">${post(0,'Nora','now',['The market opens at nine.'])}</g></g>`,600,140)+[0,1,2].map(i=>`<path data-k="w${i}" d="M${560-i*22} ${212+i*14}Q600 ${242+i*22} ${640+i*22} ${212+i*14}" fill="none" stroke="${S}" stroke-width="4" stroke-linecap="round"/>`).join('')+['A','L','M','R','S'].map((l,i)=>g('p'+i,av(0,0,24,l,[S,C,'#ffd23f','#7dffb0','#ff8a5c'][i],INK),480+i*60,322)).join(''),
 f(t,e){const z=1-io(sg(t,8.3,8.7)),a=pop(t,.2)*z,b=pop(t,1.4)*z;e.a.set(0,(1-a)*20,1,cl(a));e.b.set(0,0,b,cl(b));e.lk.set(0,0,1+Math.sin(t*2)*.04);e.ln.setAttribute('stroke-dashoffset',-t*24);
  for(let i=0;i<3;i++)e['w'+i].setAttribute('opacity',(cl(b)*(.25+.75*Math.max(0,Math.sin(t*4-i*.9)))).toFixed(2));for(let i=0;i<5;i++){const q=pop(t,2.1+i*.22)*z;e['p'+i].set(0,-Math.max(0,Math.sin(t*3-i*.7))*6*cl(q),q,cl(q))}}};

// signing in, one screen per step. The second is SayLo's own question.
S_.s1={v:[300,632],p:6,still:0,h:()=>dev(0,0,300,857,ico(48,48,43,A_)+T('One account for all your apps',24,144,24,MIST,BO)+['SayLo asks for your OK, then gives XLo your','username and lets it publish the posts you','write. XLo never gets keys, chats or money.'].map((s,i)=>T(s,24,181+i*24,16,MUT,RE)).join('')+pill('b','Sign in with SayLo',198,257,174)),f(t,e){press(e,'b',t,2.2)}};
S_.s2={v:[300,632],p:6,still:0,h:()=>{const L2=(y,a,f=MUT)=>a.map((s,i)=>T(s,205.5,y+i*20,14,f,mid+' '+RE)).join('');return dev(0,0,300,857,`<g transform="translate(0 60)">`+r(169.5,94,72,72,20,'#2f5fe6')+ico(205.5,130,32)+T('XLo wants to sign you in with SayLo',205.5,207,16,MIST,mid+' '+BO)+L2(236,['app.xlo.android'])+L2(288,['It will know your username, northgate.27, and','your account on the Polkadot network.'])+L2(344,['It will publish public posts in your name, without','asking you each time. Anyone can read them,','and they may stay on the network.'],MIST)+L2(420,['It can’t read your chats, write in them','or move money.'])+L2(476,['The app chooses its own name and icon. Allow it','only if you’ve just asked to sign in.'])+'</g>'+g('b',r(-181.5,-28,363,56,28,A_)+T('Allow',0,6,17,INK,mid+' '+BO),205.5,741)+r(24,777,363,56,28,'#36406a')+T('Don’t allow',205.5,811,17,MIST,mid+' '+BO))},f(t,e){press(e,'b',t,3.6)}};
S_.s3={v:[300,632],p:8,still:4,h:()=>dev(0,0,300,857,list_(FY())+top_()+nav(857)+plus(857,'fab')),f(t,e){press(e,'fab',t,5)}};

const tile=(s,H=560)=>dev(26,18,348,H,s);
S_.order={v:[400,260],p:8,still:5,h:()=>tile(list_(g('n',post(0,'Leo','now',['Found the owner. Coat’s gone home.']))+`<g data-k="o">${post(0,'Ada','4m',BREAD,1,'',{lk:3})}${post(101.5,'Leo','47m',['Who left a red coat at my place?'],2)}${post(203,'Ada','5h',['Long day.'])}</g>`)+top_(1)),
 f(t,e){const k=out(sg(t,1.8,2.4))*(1-io(sg(t,7.2,7.6)));e.o.set(0,k*101.5);e.n.set(0,(1-k)*-101.5,1,k)}};

const TH=['We walked the whole river today','Eleven bridges, one ice cream','Tomorrow, the other bank'];
S_.thread={v:[400,260],p:9,still:7,h:()=>tile(ic('x',28,26.5,24,MIST)+pill('b','Post all',395,6.5,95)+TH.map((_,i)=>`<g data-k="r${i}">${i?r(35.2,89+i*54-32,1.6,10,.8,'#36406a'):''}${face('Nora',36,89+i*54)}${typed('t'+i,70,94.5+i*54)}${ic('x',378,85+i*54,16,MUT)}</g>`).join('')),
 f(t,e){const z=1-io(sg(t,8.4,8.8));TH.forEach((s,i)=>{const a=.4+i*2.1;type(e,'t'+i,s,t,a+.3,a+1.7);e['r'+i].set(0,0,1,(i?out(sg(t,a-.1,a+.2)):1)*z)});press(e,'b',t,7.2)}};

S_.reply={v:[400,260],p:8,still:5,h:()=>tile(`<g data-k="s">${face('Leo',36,87.5)}${T('Leo',64,84,16,MIST,BO)}${T('@'+HA.Leo,64,102,14,MUT,RE)}${dots(87.5)}${T('Who left a red coat at my place?',16,139,18,MIST,RE)}${T('18:42 · 30 Dec 2026',16,171,14,MUT,RE)}${r(16,189,379,.8,0,LINE)}${acts(212.5,1,25)}${r(0,236,411,.8,0,LINE)}${g('p',post(236,'Nora','now',['That’s mine, sorry! Coming to get it.'],0,HA.Leo))}</g>`+bar_('Post')),
 f(t,e){const k=io(sg(t,1.2,2))*(1-io(sg(t,7.2,7.7))),q=out(sg(t,2.2,2.7))*(1-io(sg(t,7,7.4)));e.s.set(0,-112*k);e.p.set(0,(1-q)*20,1,q)}};

S_.photo={v:[400,260],p:8,still:5,h:()=>tile(ic('x',28,26.5,24,MIST)+pill('b','Post',395,6.5,66)+face('Nora',36,89)+typed('tx')+g('ph',`<clipPath id="phc"><rect x="-80" y="-80" width="160" height="160" rx="16"/></clipPath><g clip-path="url(#phc)"><g transform="translate(-80 -80)">${hill(160,160)}</g></g>${c(60,-60,14,INK)}${ic('x',60,-60,16,W)}`,150,189)),
 f(t,e){const z=1-io(sg(t,7.2,7.6)),q=pop(t,2.6)*z;type(e,'tx','The lake, before the rain',t,.6,2.2);if(t>7.4)e.tx.textContent='';e.ph.set(0,0,mix(.8,1,q),cl(q));press(e,'b',t,6.4)}};

const CV=[['#1b2240',A_],['#134e5e','#71b280'],['#b24592','#f15f79'],['#e65c00','#f9d423'],['#41295a','#8e54e9'],['#232526','#5c6670']];
S_.face={v:[400,260],p:10,still:6.5,h:()=>tile(CV.map((q,i)=>`<linearGradient id="cv${i}" x1="0" y1="0" x2="1" y2="1"><stop stop-color="${q[0]}"/><stop offset="1" stop-color="${q[1]}"/></linearGradient>`).join('')+`<g data-k="s"><rect data-k="cv" y="53" width="411" height="120" fill="url(#cv0)"/>${CV.map((_,i)=>`<circle data-k="d${i}" cx="${34+i*50}" cy="207" r="17" fill="none" stroke="${LINE}" stroke-width="2"/>${c(34+i*50,207,14,`url(#cv${i})`)}`).join('')}${face('Nora',56,293,40)}${g('ph',`<clipPath id="fa"><circle r="40"/></clipPath><g clip-path="url(#fa)"><g transform="translate(-60 -40)">${hill(120,80)}</g></g>`,56,293)}<g fill="none" stroke="#dce3f5"><rect x="110" y="249" width="150" height="40" rx="20"/></g>${T('Choose a photo',185,274.7,16,MIST,mid+' '+BO)}${T('Name',16,375,14,MUT,RE)}${typed('nm',16,404)}${r(16,418,379,.8,0,LINE)}</g>`+bar_('Edit profile')),
 f(t,e){const i=t<1.4?0:t<2.3?1:2,k=io(sg(t,3.2,4))*(1-io(sg(t,9.3,9.8))),q=pop(t,4.6)*(1-sg(t,9.2,9.5));e.cv.setAttribute('fill',`url(#cv${t>9.6?0:i})`);for(let j=0;j<6;j++)e['d'+j].setAttribute('stroke',j===i?MIST:LINE);e.s.set(0,-178*k);e.ph.set(0,0,q,cl(q));type(e,'nm','Nora bakes',t,6,7.4);if(t>9.3)e.nm.textContent=''}};

S_.find={v:[400,260],p:8,still:5.5,h:()=>tile(r(16,8.5,379,52,26,'#141b34')+ic('find',42.5,34.5,22,MUT)+typed('tx',61,40)+`<g data-k="r">${T('Who to follow',16,103,18,MIST,BO)}${face('Marta',36,156.5)}${T('Marta',64,153,16,MIST,BO)}${T('@'+HA.Marta,64,172,14,MUT,RE)}${pill('b','Follow',395,136.5,84)}<g data-k="on"><rect x="285" y="137" width="110" height="39" rx="19.5" fill="${INK}" stroke="#dce3f5"/>${T('Following',340,162,16,MIST,mid+' '+BO)}</g></g>`),
 f(t,e){const z=1-io(sg(t,7.3,7.7)),q=out(sg(t,1.8,2.1))*z,o=t>4?z:0;type(e,'tx','mar',t,.7,1.6);if(t>7.5)e.tx.textContent='';e.r.set(0,0,1,q);press(e,'b',t,3.6);e.b.setAttribute('opacity',t>4?0:1);e.on.set(0,0,1,o)}};

// For you, on a whole phone: it scrolls, and a tap uncovers a picture
S_.foryou={v:[300,632],p:12,still:7.5,h:()=>dev(0,0,300,857,list_(FY('pic'),'l')+top_()+nav(857)+plus(857,'fab')),
 f(t,e){const k=io(sg(t,1.6,2.6))*(1-io(sg(t,9.8,10.8)));e.l.set(0,-110*k);e.pic.set(0,0,1,out(sg(t,4.2,4.6))*(1-sg(t,10.8,11.2)))}};

// like and share
S_.react={v:[400,260],p:8,still:5,h:()=>{const x=(i)=>73+313*i/4;return tile(list_(post(0,'Marta','2h',['Ten kilometres before breakfast.'],3))+g('sh',r(-12,-12,24,24,0,INK)+ic('swap',0,0,18,A_)+T(1,13,4.5,13,A_,RE),x(1),TOP+78)+g('lk',r(-12,-12,24,24,0,INK)+ic('like',0,0,18,'#ff5674',1)+T(1,13,4.5,13,'#ff5674',RE),x(2),TOP+78)+top_(1)+g('q',r(-197.5,0,395,140,24,'#141a2e')+ic('swap',-153.5,42,22,MIST)+T('Share',-122,48,17,MIST,BO)+`<path d="M4.5,19.5 L5.5,15.5 L16.5,4.5 L19.5,7.5 L8.5,18.5 Z M14,7 L17,10" transform="translate(-164.5 87) scale(.92)" fill="none" stroke="${MIST}" stroke-width="1.8" stroke-linejoin="round"/>`+T('Quote',-122,104,17,MIST,BO),205.5,128))},
 f(t,e){const z=1-io(sg(t,7.2,7.6)),l=pop(t,1.2)*z,s=pop(t,4.4)*z,q=win(t,2.6,4.2,.3);e.lk.set(0,0,cl(l)?mix(.6,1,l):1,cl(l*3));e.sh.set(0,0,cl(s)?mix(.6,1,s):1,cl(s*3));e.q.set(0,(1-q)*30,1,q)}};

// an alert on the phone, with XLo closed
S_.alert={v:[400,260],p:8,still:4,h:()=>dev(26,18,348,560,r(0,-34,411,594,0,'#17306f')+T('9:41',205.5,120,76,W,mid+' font-weight="600"')+T('Wednesday, 30 December',205.5,154,17,P,mid+' '+RE)+g('n',r(-189.5,-42,379,84,24,'#f1f4ff')+c(-155,0,19,'#2f5fe6')+ico(-155,1,17)+T('Leo replied to you',-122,-6,16,INK,BO)+T('That’s mine, sorry! Coming to get it.',-122,17,15,'#3b4768',RE)+T('now',172,-6,13,'#5a6584','text-anchor="end" '+RE),205.5,232)),
 f(t,e){const q=pop(t,1.2,.6)*(1-io(sg(t,7,7.5)));e.n.set(0,(1-q)*-40,mix(.9,1,q),cl(q))}};

// deleting an own post, from its menu
S_.del={v:[400,260],p:9,still:3.4,h:()=>tile(list_(g('a',post(0,'Nora','3h',['The market opens at eight.'],1))+g('b',post(0,'Ada','4m',BREAD,1,'',{lk:3})+post(101.5,'Leo','47m',COAT,2)))+top_(1)+`<g data-k="d"><rect y="-34" width="411" height="594" fill="#05070f" opacity=".6"/></g>`+g('s',r(8,0,395,120,24,'#141a2e')+ic('del',52,48,22,MIST)+T('Delete this post',70+14,54,17,MIST,BO),0,190)),
 f(t,e){const k=win(t,1.6,4.2,.3),q=io(sg(t,4.7,5.3))*(1-io(sg(t,8.2,8.6)));e.d.set(0,0,1,k);e.s.set(0,(1-k)*130,1,k>0?1:0);e.a.set(0,0,1,1-cl(q*1.4));e.b.set(0,101.5*(1-q))}};

S_.desk={v:[800,400],p:11,still:8.6,h:()=>`<g transform="translate(40 34)">${r(0,0,540,420,20,'#05070f')}${r(8,8,524,412,14,INK)}${r(8,8,58,412,14,'#121a36')}${ico(37,42,18)}${['home','find','bell','mark'].map((n,i)=>ic(n,37,96+i*46,22,i?MUT:W)).join('')}${T('For you',92,46,18,W,BO)}<clipPath id="dk"><rect x="66" y="64" width="466" height="356"/></clipPath><g clip-path="url(#dk)">${g('feed',[['Leo','Found the owner of the red coat.'],['Marta','Rain or not, I’m going for a run.'],['Omar','Second coffee. No regrets.']].map(([n,x],i)=>`<g transform="translate(0 ${i*82})">${face(n,108,34,18)}${T(n,138,29,15,MIST,BO)}${T(x,138,53,15.5,MIST,RE)}${r(66,81,466,1,0,LINE)}</g>`).join(''),0,150)}${g('mine',face('Nora',108,34,18)+T('Nora',138,29,15,MIST,BO)+T('The market opens at nine.',138,53,15.5,MIST,RE)+r(66,81,466,1,0,LINE),0,150)}${r(66,64,466,86,0,INK)}${r(84,72,430,62,18,'#1b2547')}<text data-k="ty" x="104" y="109" font-size="16" fill="${W}"></text>${g('go',r(-38,-17,76,34,17,A_)+T('Post',0,5.5,15,INK,mid+' '+BO),462,103)}</g></g>`+phone(606,72,166,360,ico(83,40,16)+g('ask',r(0,0,142,124,20,'#1f2b55')+T('Post this?',71,32,16,W,mid+' '+BO)+r(16,46,110,6,3,L)+r(16,59,74,6,3,L)+g('yes',r(-52,-17,104,34,17,A_)+T('Post',0,5.5,15,INK,mid+' '+BO),71,96),12,112)+g('ok',ck(0,0,26),83,174),INK),
 f(t,e){const s='The market opens at nine.',z=1-io(sg(t,10.2,10.8)),dn=io(sg(t,7.4,8.1))*z;e.ty.textContent=t<4.4?s.slice(0,Math.round(s.length*sg(t,.8,3))):'';const q=t>3.5&&t<3.7?.92:1;e.go.set(0,0,q);const a=pop(t,4.6);e.ask.set((1-a)*0,(1-a)*24,1,cl(a)*(1-sg(t,6.7,6.95)));e.yes.set(0,0,t>6.2&&t<6.4?.92:1);const k=pop(t,6.9);e.ok.set(0,0,k,cl(k)*z);e.feed.set(0,82*dn);e.mine.set(0,(dn-1)*82,1,dn>0?1:0)}};

// an article: first as the card inside a post, then open
const ART='The night train is back',ACARD=k=>[264,r(0,0,331,264,16,INK,`stroke="#36406a"`)+`<clipPath id="ac${k}"><path d="M16 0H315Q331 0 331 16V186H0V16Q0 0 16 0"/></clipPath><g clip-path="url(#ac${k})">${hill(331,186)}</g>`+ic('doc',26,225,24,MUT)+T(ART,50,220,16,MIST,BO)+T('Omar · @'+HA.Omar,50,242,14,MUT,RE)];
S_.article={v:[300,632],p:12,still:7,h:()=>dev(0,0,300,857,`<g data-k="home">${list_(post(0,'Marta','9m',['Read this one on the train.'],2,'',{lk:5,pic:ACARD('a')})+post(381.5,'Ada','18m',BREAD,1,'',{lk:3})+post(483,'Leo','47m',COAT,2,'',{sh:1})+post(608.5,'Nora','3h',['The market opens at nine.'],1))}${top_(1)}${nav(857)}${plus(857,'fab')}<rect data-k="tap" x="64" y="167" width="331" height="264" rx="16" fill="#fff"/></g><g data-k="art">${r(0,0,411,857,0,INK)}<clipPath id="arb"><rect y="53" width="411" height="804"/></clipPath><g clip-path="url(#arb)"><g data-k="sc">${T(ART,16,96,25,MIST,BO)}${face('Omar',36,137)}${T('Omar',64,133,16,MIST,BO)}${T('@'+HA.Omar,64,152,14,MUT,RE)}${ic('tick',27,187,18,A_)}${T('Signed by this account, unchanged',44,192,14,MUT,RE)}<clipPath id="arc"><rect width="379" height="213" rx="16"/></clipPath><g transform="translate(16 214)" clip-path="url(#arc)">${hill(379,213)}</g>${['For nine years the last train left at six. Now','there is one at midnight again, and people are','already bringing pillows.','','I took it on the first night. Eleven of us, one','guitar, and a conductor who knew every stop','by the smell of the bakeries.','','We reached the sea a little after dawn. The','café on the platform had just put the chairs','out, and nobody was in a hurry to leave.'].map((x,i)=>T(x,16,464+i*26,17,MIST,RE)).join('')}</g></g>${bar_('Article')}</g>`),
 f(t,e){const a=win(t,2.2,11,.35),k=io(sg(t,5,8.5))*(t>11.5?0:1);press(e,'fab',t,99);e.tap.set(0,0,1,Math.sin(sg(t,1.8,2.2)*Math.PI)*.14);e.art.set((1-a)*60,0,1,a);e.sc.set(0,-k*150)}};

// a text chosen in another app becomes a new post
const QU='The sea was warm all winter.';
S_.into={v:[400,260],p:8,still:5.6,h:()=>tile(ic('x',28,26.5,24,MIST)+pill('b','Post',395,6.5,66)+face('Nora',36,89)+typed('tx')+`<g data-k="pg">${r(0,-34,411,594,0,'#f4f6fc')}${r(24,0,200,13,6.5,'#aab4cf')}${r(24,28,350,9,4.5,'#d5dbea')}${r(24,46,320,9,4.5,'#d5dbea')}<rect data-k="hl" x="18" y="70" height="32" rx="6" fill="#bcd0ff"/>${T(QU,24,92,18,N,RE)}${r(24,118,340,9,4.5,'#d5dbea')}${r(24,136,210,9,4.5,'#d5dbea')}${g('sh',r(-62,-24,124,48,24,N)+ic('share',-34,0,20,W)+T('Share',-16,6,17,W,BO),205.5,196)}</g>`),
 f(t,e){const k=io(sg(t,3,3.5))*(1-io(sg(t,7.4,7.8))),q=pop(t,1.7)*(1-sg(t,7,7.1)),p=sg(t,2.5,2.9);e.hl.setAttribute('width',242*out(sg(t,.7,1.5))*(t<7.3?1:0));e.sh.set(0,0,q*(1-Math.sin(p*Math.PI)*.12),cl(q));e.pg.set(0,-k*40,1,1-k);e.tx.textContent=QU+(t>3.4&&Math.floor(t*2.4)%2?'|':'');press(e,'b',t,6.2)}};

// reading without an account
S_.guest={v:[400,260],p:9,still:3,h:()=>tile(`<g transform="translate(0 53)"><g data-k="o">${post(0,'Ada','4m',BREAD,1,'',{lk:3})+post(101.5,'Leo','47m',COAT,2,'',{sh:1})+post(227,'Nora','3h',['The market opens at nine.'],1,'',{lk:2})+post(328.5,'Ada','5h',LAKE,'','',{lk:4})}</g></g>`+r(0,0,411,53,0,INK)+ico(205.5,26.5,25,A_)+r(0,53,411,.8,0,LINE)+`<g transform="translate(0 212)">${r(0,0,411,72,0,'#141a2e')}${T('Reading is open to all.',16,31,15,MIST,BO)}${T('To write you need a username.',16,52,14,MUT,RE)}${pill('b','Sign in',395,16,86)}</g>`),
 f(t,e){e.o.set(0,-227*io(sg(t,1,4))*(1-io(sg(t,7.2,8.6))));press(e,'b',t,5.4)}};

// the bookmark
S_.keep={v:[400,260],p:7,still:4,h:()=>`<g transform="translate(24 40) scale(.857)">${r(0,-8,411,120,20,INK)}${post(0,'Nora','3h',['The market opens at nine.'],1,'',{lk:2})}${g('m',ic('mark',0,0,18,A_,1),307.75,78)}</g>`+g('c',r(-112,-24,224,48,24,W)+ic('mark',-84,0,20,B,1)+T('In your bookmarks',-64,5.5,16,N,BO),200,196),
 f(t,e){const z=1-io(sg(t,6.2,6.6)),q=pop(t,1.4)*z,c_=pop(t,2)*z;e.m.set(0,0,q,cl(q));e.c.set(0,(1-c_)*16,1,cl(c_))}};

S_.fade={v:[800,300],p:12,still:5,h:()=>`<clipPath id="fd"><rect x="60" y="30" width="680" height="240" rx="28"/></clipPath>${r(60,56,680,150,28,'#182042')}<g clip-path="url(#fd)">${Array.from({length:9},(_,i)=>g('q'+i,r(0,0,126,110,18,'#2a3a72')+av(26,28,13,'Y','#ffd23f','#0b0f1e')+r(48,24,56,7,3.5,L)+(i%3===1?`<g transform="translate(14 50)"><clipPath id="fx${i}"><rect width="98" height="46" rx="8"/></clipPath><g clip-path="url(#fx${i})">${hill(98,46)}</g></g>`:r(14,54,98,7,3.5,'#5a6aa5')+r(14,70,64,7,3.5,'#5a6aa5')),0,76)).join('')}</g>${T('Older posts leave',76,246,18,L)}${T('New ones arrive',724,246,18,L,'text-anchor="end"')}`,
 f(t,e){for(let i=0;i<9;i++){const x=60+((i*142-t*106.5)%1278+1278)%1278-142;e['q'+i].set(x,0,1,cl((x-40)/110)*cl((760-x)/60))}}};

// ---- player
const list=[],box=document.querySelectorAll('[data-s]'),btn=document.getElementById('play');
function set(x=0,y=0,s=1,o=1,q=0){this.setAttribute('transform',`translate(${x.toFixed(2)} ${y.toFixed(2)}) rotate(${q.toFixed(2)}) scale(${Math.max(s,.001).toFixed(4)})`);this.setAttribute('opacity',cl(o).toFixed(3))}
for(const b of box){const d=S_[b.dataset.s];b.innerHTML=`<svg viewBox="0 0 ${d.v[0]} ${d.v[1]}" ${d.a?`preserveAspectRatio="${d.a}"`:''} aria-hidden="true">${d.h()}</svg>`;const e={};b.querySelectorAll('[data-k]').forEach(q=>{e[q.dataset.k]=q;q.set=set});const s={d,e,on:false,t:0};b.scene=s;list.push(s);d.f(d.still,e,false,0)}
const rm=matchMedia('(prefers-reduced-motion:reduce)');let run=!rm.matches,last=0,now=0;
const see=new IntersectionObserver(a=>a.forEach(x=>x.target.scene.on=x.isIntersecting),{rootMargin:'40px'});box.forEach(b=>see.observe(b));
const tick_=ms=>{if(!run)return;const dt=Math.min(.25,(ms-last)/1000);last=ms;now+=dt;for(const s of list)if(s.on){s.t=(s.t+dt)%s.d.p;s.d.f(s.t,s.e,true,now)}requestAnimationFrame(tick_)};
const label=()=>{btn.innerHTML=`<svg viewBox="0 0 14 14" aria-hidden="true">${run?'<path d="M1 0h4v14H1zM9 0h4v14H9z" fill="#fff"/>':'<path d="M2 0l12 7-12 7z" fill="#fff"/>'}</svg><span>${run?'Pause':'Play'}</span>`;btn.setAttribute('aria-label',run?'Pause animations':'Play animations')};
const go=v=>{run=v;label();if(run){last=performance.now();requestAnimationFrame(tick_)}else for(const s of list)s.d.f(s.d.still,s.e,false,now)};
btn.addEventListener('click',()=>go(!run));rm.addEventListener('change',()=>go(!rm.matches));
go(run);
// ---- the demo: what a post carries, and what it does not
(()=>{const m=document.getElementById('msg'),n=document.getElementById('nick'),who=document.getElementById('who'),net=document.getElementById('net');
 const show=()=>{const v=n.value.toLowerCase().replace(/[^a-z]/g,'');if(v!==n.value)n.value=v;who.textContent=v?'@'+v+'.27':'Pick one';net.textContent=m.value.trim()||'Nothing yet'};
 m.addEventListener('input',show);n.addEventListener('input',show);m.form.addEventListener('submit',e=>e.preventDefault());show()})();
// ---- the menu shows where you are
(()=>{const as=[...document.querySelectorAll('.bar .in span a')],m=new Map(as.map(a=>[document.querySelector(a.getAttribute('href')),a]));const o=new IntersectionObserver(x=>x.forEach(i=>{const a=m.get(i.target);if(i.isIntersecting){as.forEach(b=>b.removeAttribute('aria-current'));a.setAttribute('aria-current','true')}else a.removeAttribute('aria-current')}),{rootMargin:'-45% 0px -54% 0px'});m.forEach((_,s)=>s&&o.observe(s))})();
}
// ---- the menu on small screens
(()=>{const bar=document.querySelector('.bar'),b=document.getElementById('menu'),open=v=>{bar.classList.toggle('open',v);b.setAttribute('aria-expanded',v)};
 b.addEventListener('click',()=>open(b.getAttribute('aria-expanded')!=='true'));document.getElementById('links').addEventListener('click',e=>e.target.closest('a')&&open(false));
 addEventListener('keydown',e=>{if(e.key==='Escape'&&bar.classList.contains('open')){open(false);b.focus()}});document.addEventListener('click',e=>bar.contains(e.target)||open(false))})();
