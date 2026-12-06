import { dictionaries } from './i18n.js';

const $ = (q, root=document) => root.querySelector(q);
const $$ = (q, root=document) => [...root.querySelectorAll(q)];
const esc = value => String(value ?? '').replace(/[&<>"']/g, c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const store = {get(k, fallback){try{return localStorage.getItem(k)||fallback;}catch{return fallback;}},set(k,v){try{localStorage.setItem(k,v);}catch{}}};
let lang=store.get('ge.lang','fr'); if(!dictionaries[lang])lang='fr';
let theme=store.get('ge.theme','dark'), page='overview', user=null, snapshot=null, diagnostics={}, weather=null, csrf=null, stream=null;
let online=false, sseConnected=false, fetching=false, busy=false, query='', tab='all', drawer=null, pendingAction=null, refreshTimer=null;
const t=key=>dictionaries[lang][key] ?? dictionaries.fr[key] ?? key;
const locale=()=>({fr:'fr-FR',en:'en-GB',ar:'ar-TN'}[lang]);
const num=(value,digits=1)=>new Intl.NumberFormat(locale(),{maximumFractionDigits:digits,minimumFractionDigits:digits}).format(value||0);
const date=(value,full=false)=>value?new Intl.DateTimeFormat(locale(),full?{day:'2-digit',month:'short',hour:'2-digit',minute:'2-digit',second:'2-digit'}:{hour:'2-digit',minute:'2-digit'}).format(new Date(value)):'—';
const now=()=>snapshot?Date.now()+(snapshot.serverTime-snapshot.receivedAt):Date.now();
const state=()=>snapshot?.state;
const admin=()=>user?.role==='COORDINATOR';
const fresh=s=>s.lastSeen>0&&now()-s.lastSeen<=8000;
const testFor=s=>state()?.investigations.find(test=>test.sectorId===s.id&&test.status==='ACTIVE');
const sector=id=>state()?.sectors.find(s=>s.id===id);
const sectorName=id=>t(`sector.${id}`);
const labelStatus=s=>testFor(s)?'isolated':!fresh(s)?'stale':s.rate>s.baseline+2?'anomaly':'normal';
const statusBadge=s=>`<span class="badge ${labelStatus(s)}"><i></i>${t('network.'+labelStatus(s))}</span>`;
const matches=(...items)=>!query||items.join(' ').toLocaleLowerCase(locale()).includes(query.toLocaleLowerCase(locale()));
const iconPaths={drop:'<path d="M12 3C10 7 5 11 5 15a7 7 0 0 0 14 0c0-4-5-8-7-12Z"/><path d="m9 15 2 2 4-4"/>',grid:'<rect x="3" y="3" width="7" height="7" rx="2"/><rect x="14" y="3" width="7" height="7" rx="2"/><rect x="3" y="14" width="7" height="7" rx="2"/><rect x="14" y="14" width="7" height="7" rx="2"/>',search:'<circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/>',network:'<rect x="8" y="2" width="8" height="6" rx="1.5"/><rect x="2" y="16" width="7" height="6" rx="1.5"/><rect x="15" y="16" width="7" height="6" rx="1.5"/><path d="M12 8v4M5 16v-4h14v4"/>',flask:'<path d="M9 3h6m-5 0v7L4 19c-.7 1 .1 2 1 2h14c1 0 1.7-1 1-2l-6-9V3M7 15h10"/>',alert:'<path d="m10.2 4.2-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.8-2.8l-8-14a2 2 0 0 0-3.6 0Z"/><path d="M12 9v4m0 4h.01"/>',history:'<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',code:'<path d="m8 6-6 6 6 6m8-12 6 6-6 6M14 3l-4 18"/>',book:'<path d="M12 5c-3-2-6-2-10-1v16c4-1 7-1 10 1 3-2 6-2 10-1V4c-4-1-7-1-10 1Zm0 0v16"/>',arrow:'<path d="M5 12h14m-6-6 6 6-6 6"/>',plus:'<path d="M12 5v14M5 12h14"/>',sun:'<circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1 1m12 12 1 1M5 19l1-1M18 6l1-1"/>',moon:'<path d="M21 13A9 9 0 0 1 11 3a9 9 0 1 0 10 10Z"/>',globe:'<circle cx="12" cy="12" r="9"/><ellipse cx="12" cy="12" rx="4" ry="9"/><path d="M3 12h18"/>',bell:'<path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9ZM10 21h4"/>',logout:'<path d="M9 4H4v16h5m6-12 4 4-4 4m-8-4h12"/>',chevron:'<path d="m9 5 7 7-7 7"/>',check:'<path d="m5 12 4 4L19 6"/>',close:'<path d="m6 6 12 12M6 18 18 6"/>',flow:'<path d="M3 7h13a4 4 0 1 0-4-4M3 12h18M3 17h10a4 4 0 1 1-4 4"/>',trend:'<path d="m3 16 6-6 4 4 8-10m-6 0h6v6"/>',sensor:'<rect x="6" y="6" width="12" height="12" rx="3"/><path d="M9 2v4m6-4v4M9 18v4m6-4v4M2 9h4m-4 6h4M18 9h4m-4 6h4"/><circle cx="12" cy="12" r="2"/>',download:'<path d="M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5"/>',refresh:'<path d="M20 7a9 9 0 1 0 1 9M20 2v6h-6"/>',pause:'<path d="M8 5v14M16 5v14"/>',play:'<path d="m8 4 12 8-12 8Z"/>',shield:'<path d="M12 2 3 6v6c0 5 9 10 9 10s9-5 9-10V6L12 2Z"/><path d="m8 12 3 3 5-6"/>',cloud:'<path d="M7 19a5 5 0 1 1 1-10 7 7 0 0 1 13 3 4 4 0 0 1-1 7H7Z"/>',building:'<path d="M4 21V3h12v18m0-13h4v13M2 21h20M8 7h4m-4 4h4m-4 4h4m-3 6v-3"/>',menu:'<path d="M4 6h16M4 12h16M4 18h16"/>',lock:'<rect x="5" y="10" width="14" height="11" rx="2"/><path d="M8 10V6a4 4 0 0 1 8 0v4m-4 5v2"/>',wrench:'<path d="m14 6 4 4 4-4a7 7 0 0 1-9 9l-6 6a3 3 0 0 1-4-4l6-6a7 7 0 0 1 9-9l-4 4Z"/>',info:'<circle cx="12" cy="12" r="9"/><path d="M12 11v6m0-10h.01"/>'};
const icon=(name,cls='')=>`<svg class="icon ${cls}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${iconPaths[name]||iconPaths.drop}</svg>`;
const btn=(text,action,ico='',cls='secondary',attrs='')=>`<button class="btn ${cls}" data-action="${action}" ${attrs}>${ico?icon(ico):''}<span>${text}</span></button>`;
function prefs(){$('.skip').textContent=t('skip');document.documentElement.lang=lang;document.documentElement.dir=lang==='ar'?'rtl':'ltr';document.documentElement.dataset.theme=theme;document.title=`GoutteEnquête — ${t(page)}`;}
function languageControl(){return `<label class="lang-control">${icon('globe')}<select id="language" aria-label="${t('language')}"><option value="fr" ${lang==='fr'?'selected':''}>FR</option><option value="en" ${lang==='en'?'selected':''}>EN</option><option value="ar" ${lang==='ar'?'selected':''}>العربية</option></select></label>`;}
function topControls(){return `${languageControl()}<button class="icon-btn" data-action="theme" aria-label="${t('theme')}" title="${t('theme')}">${icon(theme==='dark'?'sun':'moon')}</button>`;}
function brand(){return `<div class="brand-mark">${icon('drop')}</div><div class="brand-word">Goutte<span>Enquête</span><small>${t('app.tag')}</small></div>`;}
async function api(path, options={}){
    try{
        const response=await fetch(path,{credentials:'same-origin',...options,headers:{...(options.body?{'Content-Type':'application/json'}:{}),...(options.method&&options.method!=='GET'?{[csrf?.headerName||'X-CSRF-TOKEN']:csrf?.token||''}:{}),...options.headers}});
        const body=response.status===204?{}:await response.json().catch(()=>({}));
        if(!response.ok){const e=new Error(body.code||'INTERNAL_ERROR');e.status=response.status;throw e;}
        return body;
    }catch(e){if(!e.status)e.message='NETWORK';throw e;}
}
async function getCsrf(){csrf=await api('/api/auth/csrf');}
function toast(text,error=false){const node=document.createElement('div');node.className=`toast ${error?'error':''}`;node.innerHTML=`${icon(error?'alert':'check')}<span>${esc(text)}</span>`;$('#toast-root').append(node);setTimeout(()=>node.remove(),5500);}
function login(error=''){
    prefs();stopStream();
    $('#app').innerHTML=`<div class="login-page"><section class="login-story"><a class="brand" href="/">${brand()}</a><div class="story-text"><div class="eyebrow">${t('login.eyebrow')}</div><h1>${t('login.title')}</h1><p>${t('login.subtitle')}</p><div class="story-features">${['login.feature1','login.feature2','login.feature3'].map(k=>`<span>${icon('check')}${t(k)}</span>`).join('')}</div></div><div class="login-water" aria-hidden="true"><div class="orbit orbit-one"></div><div class="orbit orbit-two"></div><div class="orbit orbit-three"></div><div class="water-core">${icon('drop')}</div><span class="water-node node-one">UDP</span><span class="water-node node-two">RMI</span><span class="water-node node-three">JMS</span><span class="water-node node-four">JNDI</span></div><footer>${t('authors')}<br>${t('class')}</footer></section><section class="login-form-panel"><div class="login-controls">${topControls()}</div><div class="login-card"><div class="mini-label">GOUTTEENQUÊTE / 01</div><h2>${t('login.welcome')}</h2><p class="muted">${t('login.hint')}</p><form id="login-form"><label for="username">${t('login.username')}</label><input id="username" name="username" autocomplete="username" required value="coordinateur" maxlength="40"><label for="password">${t('login.password')}</label><div class="password-wrap"><input id="password" type="password" name="password" autocomplete="current-password" required placeholder="••••••••••"><button type="button" class="icon-btn" data-action="password" aria-label="${t('login.password')}">${icon('lock')}</button></div><p id="login-error" class="form-error" role="alert">${esc(error)}</p><button type="submit" class="btn primary login-submit">${t('login.submit')}${icon('arrow')}</button></form><div class="demo-accounts"><span class="mini-label">${t('login.demo')}</span><div>${['coordinateur','yassine','mohamed'].map(name=>`<button class="account-chip" data-action="demo-account" data-id="${name}" title="${t('login.fill')}">${name}</button>`).join('')}</div><small>${t('login.demoHint')}</small></div><div class="secure-note">${icon('shield')}${t('login.secure')}</div></div><footer>${t('login.note')}</footer></section></div>`;
}
function shell(){
    prefs();
    const nav=(key,ico)=>`<button class="nav-item ${page===key?'selected':''}" data-page="${key}">${icon(ico)}<span>${t(key)}</span>${key==='incidents'?'<span id="nav-count" class="nav-count">0</span>':''}${page===key?'<i class="nav-dot"></i>':''}</button>`;
    $('#app').innerHTML=`<div class="app-shell"><aside class="sidebar"><a class="brand" href="#overview">${brand()}</a><div class="workspace-switch">${icon('building')}<div><strong>${t('campus')}</strong><small>${t('simulation')}</small></div><span class="status-light"></span></div><div class="nav-label">${t('workspace')}</div><nav>${nav('overview','grid')}${nav('investigations','flask')}${nav('network','network')}${nav('incidents','alert')}${nav('activity','history')}</nav><div class="nav-label resources">${t('resources')}</div><nav>${nav('technology','code')}${nav('guide','book')}</nav><div class="sidebar-bottom"><div class="sidebar-promise">${icon('drop')}<span>${t('footer')}</span></div><small>${t('authors')}<br>${t('class')}</small><div class="user-card"><span class="avatar">${esc(user.username.substring(0,2).toUpperCase())}</span><div><strong>${esc(user.username)}</strong><small>${t(admin()?'coordinator':'agent')}</small></div><button class="icon-btn" data-action="logout" title="${t('logout')}" aria-label="${t('logout')}">${icon('logout')}</button></div></div></aside><div class="app-body"><header class="topbar"><button class="icon-btn mobile-menu" data-action="menu" aria-label="${t('menu')}">${icon('menu')}</button><div class="breadcrumb">${t('campus')}<span>/</span><strong>${t(page)}</strong></div><div class="topbar-tools"><label class="search-box">${icon('search')}<input id="search" type="search" placeholder="${t('search')}" aria-label="${t('search')}" value="${esc(query)}"><kbd>/</kbd></label><div class="top-divider"></div>${topControls()}<button class="icon-btn notification-btn" data-page="incidents" aria-label="${t('incidents')}">${icon('bell')}<i id="notification-dot"></i></button></div></header><main id="main" tabindex="-1"></main><footer class="app-footer"><span>GoutteEnquête <b>v1.0</b> <span class="footer-separator">/</span> ${t('notice.simulation')}</span><span id="connection-status"></span></footer></div></div>`;
    render();
}
function heading(eyebrow,title,subtitle,actions=''){return `<div class="page-heading"><div><div class="eyebrow">${eyebrow}</div><h1>${title}</h1><p>${subtitle}</p></div><div class="heading-actions">${actions}</div></div>`;}
function panelHead(title,subtitle='',right=''){return `<div class="panel-heading"><div><h2>${title}</h2>${subtitle?`<p>${subtitle}</p>`:''}</div>${right}</div>`;}
function empty(ico,title,description='',action=''){return `<div class="empty-state"><div class="empty-icon">${icon(ico)}</div><h3>${title}</h3>${description?`<p>${description}</p>`:''}${action}</div>`;}
function spark(samples,color='var(--mint)',width=110,height=28){
    if(samples.length<2)return `<svg viewBox="0 0 ${width} ${height}" class="spark" aria-hidden="true"><path d="M0 ${height/2}H${width}" fill="none" stroke="var(--border)" stroke-dasharray="4 4"/></svg>`;
    const values=samples.slice(-22).map(v=>v.rate),max=Math.max(2,...values),min=0;
    const points=values.map((v,i)=>`${i/(values.length-1)*width},${height-3-(v-min)/(max-min)*(height-6)}`).join(' ');
    return `<svg viewBox="0 0 ${width} ${height}" class="spark" aria-hidden="true"><polyline points="${points}" fill="none" stroke="${color}" stroke-width="1.8" vector-effect="non-scaling-stroke"/></svg>`;
}
function chart(samples=state()?.trend||[],small=false){
    if(samples.length<2)return `<div class="chart-empty">${icon('flow')}<span>${t('chart.wait')}</span></div>`;
    const data=samples.slice(-45),W=730,H=small?170:224,L=40,R=12,T=15,B=30,max=Math.max(10,...data.map(v=>Math.max(v.rate,v.expected||0)))*1.17;
    const X=i=>L+i/(data.length-1)*(W-L-R),Y=v=>H-B-v/max*(H-T-B);
    const line=data.map((v,i)=>`${i?'L':'M'}${X(i).toFixed(1)},${Y(v.rate).toFixed(1)}`).join(' ');
    const reference=data.map((v,i)=>`${i?'L':'M'}${X(i).toFixed(1)},${Y(v.expected||0).toFixed(1)}`).join(' ');
    return `<svg class="flow-chart" viewBox="0 0 ${W} ${H}" role="img" aria-label="${t('chart.title')}"><defs><linearGradient id="chart-fill" x1="0" y1="0" x2="0" y2="1"><stop offset="0%" stop-color="#72e2bb" stop-opacity=".2"/><stop offset="100%" stop-color="#72e2bb" stop-opacity="0"/></linearGradient></defs>${[0,1,2,3,4].map(i=>{const v=max*i/4,y=Y(v);return `<line x1="${L}" y1="${y}" x2="${W-R}" y2="${y}" stroke="var(--border)" stroke-dasharray="3 5"/><text x="${L-10}" y="${y+4}" text-anchor="end" fill="var(--muted)" font-size="12">${num(v,0)}</text>`;}).join('')}<path d="${line} L${X(data.length-1)},${H-B} L${L},${H-B} Z" fill="url(#chart-fill)"/><path d="${reference}" fill="none" stroke="var(--chart-reference)" stroke-width="1.7" stroke-dasharray="5 5"/><path d="${line}" fill="none" stroke="var(--mint)" stroke-width="2.5" stroke-linejoin="round" stroke-linecap="round"/><circle cx="${X(data.length-1)}" cy="${Y(data.at(-1).rate)}" r="4" fill="var(--mint)" stroke="var(--panel)" stroke-width="2"/>${[0,Math.floor((data.length-1)/2),data.length-1].map(i=>`<text x="${X(i)}" y="${H-6}" text-anchor="${i===0?'start':i===data.length-1?'end':'middle'}" fill="var(--muted)" font-size="12">${date(data[i].time)}</text>`).join('')}</svg>`;
}
function metrics(){
    const sectors=state().sectors,flow=sectors.filter(fresh).reduce((n,s)=>n+s.rate,0),excess=sectors.filter(fresh).reduce((n,s)=>n+Math.max(0,s.rate-s.baseline),0)*60,alerts=state().incidents.filter(i=>i.status!=='RESOLVED').length;
    return `<div class="metrics-grid">${[
        ['flow','flow',num(flow),t('network.unit'),'mint'],['excess','trend',num(excess,0),lang==='ar'?'لتر/ساعة':'L/h','amber'],['alerts','alert',num(alerts,0),'','violet'],['sensors','sensor',`${num(sectors.filter(fresh).length,0)}<small>/ ${num(sectors.length,0)}</small>`,'','blue']
    ].map(([key,ico,value,unit,color])=>`<article class="metric-card"><div class="metric-top"><span>${t('metric.'+key)}</span><div class="metric-icon ${color}">${icon(ico)}</div></div><div class="metric-value">${value}<span>${unit}</span></div><div class="metric-note">${key==='sensors'?'<i class="tiny-dot"></i>':''}${t('metric.'+key+'Note')}</div></article>`).join('')}</div>`;
}
function networkPanel(compact=false){
    return `<section class="panel network-panel">${panelHead(t('network.title'),compact?'':t('network.subtitle'),compact?`<button class="text-btn" data-page="network">${t('network.all')}${icon('arrow')}</button>`:'')}<div class="network-buildings">${['A','B'].map(building=>`<div class="building-group"><div class="building-heading">${icon('building')}<strong>${t('network.building')} ${building}</strong><span>${num(3,0)} ${t('network.sectors')}</span></div><div class="building-pipe"></div>${state().sectors.filter(s=>s.building===building&&matches(s.id,sectorName(s.id))).map(s=>`<button class="sector-row ${labelStatus(s)}" data-action="sector" data-id="${s.id}"><span class="sector-code">${s.id}</span><span class="sector-label"><strong>${sectorName(s.id)}</strong><small>${statusBadge(s)}</small></span>${spark(s.samples,labelStatus(s)==='anomaly'?'var(--amber)':'var(--mint)')}<span class="sector-reading">${fresh(s)?num(s.rate):'—'}<small>${t('network.unit')}</small></span>${icon('chevron')}</button>`).join('')}</div>`).join('')}</div><div class="panel-footnote">${icon('info')}${t('network.disclaimer')}</div></section>`;
}
function incidentCards(list,compact=false){
    if(!list.length)return empty('shield',t('incidents.none'),t('incidents.noneHint'));
    return `<div class="incident-list ${compact?'compact':''}">${list.map(i=>`<article class="incident-card ${i.status==='RESOLVED'?'resolved':''}"><div class="incident-icon">${icon(i.status==='RESOLVED'?'check':'alert')}</div><div class="incident-content"><div class="incident-top"><span class="incident-id">${esc(i.id)}</span><span class="badge ${i.status==='RESOLVED'?'normal':i.status==='INVESTIGATING'?'isolated':'anomaly'}">${t('incidents.'+({OPEN:'open',INVESTIGATING:'investigating',RESOLVED:'resolved'}[i.status]))}</span></div><h3>${sectorName(i.sectorId)}</h3><p>${t('network.building')} ${esc(sector(i.sectorId)?.building)} · ${date(i.createdAt,true)}</p><div class="incident-actions">${btn(t('details'),'sector','arrow','text',`data-id="${i.sectorId}"`)}${!compact&&i.status!=='RESOLVED'?`${btn(t('incidents.start'),'start','flask','secondary',`data-id="${i.sectorId}" ${testFor(sector(i.sectorId))?'disabled':''}`)}${admin()?btn(t(sector(i.sectorId)?.leak>0?'incidents.repair':'incidents.resolve'),sector(i.sectorId)?.leak>0?'repair':'resolve',sector(i.sectorId)?.leak>0?'wrench':'check','secondary',`data-id="${i.sectorId}"`):''}`:''}</div></div></article>`).join('')}</div>`;
}
function dashboard(){
    const open=state().incidents.filter(i=>i.status!=='RESOLVED');
    return `${heading(t('dashboard.eyebrow'),t('dashboard.title'),t('dashboard.subtitle'),admin()?btn(t('dashboard.cta'),'inject','plus','primary'):'')}
    <section class="overview-hero ${open.length?'has-alert':''}"><div class="hero-copy"><span class="mini-label">${t('hero.label')}</span><h2>${t(open.length?'hero.alert':'hero.calm')}</h2><p>${t(open.length?'hero.alertDesc':'hero.desc')}</p><button class="text-btn" data-page="${open.length?'incidents':'guide'}">${t(open.length?'hero.action':'guide')}${icon('arrow')}</button></div><div class="hero-art" aria-hidden="true"><div class="hero-ring ring-a"></div><div class="hero-ring ring-b"></div><div class="hero-ring ring-c"></div><div class="hero-water">${icon('drop')}</div><span class="hero-chip chip-a">${icon('sensor')} UDP</span><span class="hero-chip chip-b"><i></i>${t('live')}</span></div><div class="hero-index">01 / 06</div></section>
    ${metrics()}<div class="dashboard-grid"><section class="panel chart-panel">${panelHead(t('chart.title'),t('chart.subtitle'),`<span class="badge normal"><i></i>${t('live')}</span>`)}<div class="chart-legend"><span><i></i>${t('chart.measured')}</span><span><i class="reference"></i>${t('chart.reference')}</span><small>${t('network.unit')}</small></div>${chart()}</section><section class="panel context-panel">${panelHead(t('weather.title'))}<div class="weather-visual">${icon(weather?.available?'sun':'cloud')}<strong>${weather?.available?`${num(weather.temperature,0)}°`:'—'}</strong><div>Sousse<small>${weather?.available?`${t('weather.humidity')} ${num(weather.humidity,0)} %`:t('weather.offline')}</small></div></div><p>${t('weather.hint')}</p><div class="context-divider"></div><div class="context-stat"><span>${icon('network')}${t('hero.status')}</span><span class="badge normal">${t('simulation')}</span></div><a class="subtle-link" href="https://open-meteo.com/" target="_blank" rel="noopener noreferrer">${t('weather.source')} ↗</a></section></div>
    <div class="dashboard-bottom">${networkPanel(true)}<section class="panel recent-panel">${panelHead(t('incidents.recent'),'',`<span class="count-pill">${num(open.length,0)}</span>`)}${incidentCards(open.slice(0,3),true)}<button class="panel-bottom-link" data-page="incidents">${t('all')}${icon('arrow')}</button></section></div>
    <div class="technology-strip"><span>${icon('shield')}${t('simulation')}</span><div>${['Sockets UDP','Java RMI','JMS · ActiveMQ','JNDI'].map(x=>`<span><i></i>${x}</span>`).join('')}<button data-page="technology" aria-label="${t('technology')}">${icon('arrow')}</button></div></div>`;
}
function testsPage(){
    const tests=state().investigations.filter(v=>(tab==='all'||(tab==='active'?v.status==='ACTIVE':v.status!=='ACTIVE'))&&matches(v.id,v.sectorId,sectorName(v.sectorId),v.actor));
    return `${heading(t('investigations'),t('investigations.title'),t('investigations.subtitle'),btn(t('investigations.new'),'start','plus','primary'))}<div class="view-toolbar"><div class="tabs">${['all','active','completed'].map(x=>`<button class="${tab===x?'selected':''}" data-tab="${x}">${t(x)}</button>`).join('')}</div><span class="muted small">${icon('lock')}${t('test.lease')}</span></div>${!tests.length?`<section class="panel">${empty('flask',query?t('filter.none'):t('investigations.none'),t('investigations.noneHint'),btn(t('investigations.new'),'start','plus','primary'))}</section>`:`<div class="test-grid">${tests.map(v=>testCard(v)).join('')}</div>`}`;
}
function testCard(v){
    const active=v.status==='ACTIVE',elapsed=now()-v.startedAt,remaining=Math.max(0,Math.ceil((v.expiresAt-now())/1000)),canAct=admin()||v.actor===user.username;
    return `<article class="panel test-card ${active?'test-active':''}"><div class="test-card-top"><div class="test-symbol">${icon('flask')}</div><span class="badge ${active?'isolated':v.status==='COMPLETED'?'normal':'stale'}">${t('test.'+v.status)}</span></div><span class="mini-label">${esc(v.id)}</span><h2>${sectorName(v.sectorId)}</h2><p class="muted">${t('network.building')} ${esc(v.building)} · ${t('test.by')} <strong>${esc(v.actor)}</strong></p><div class="test-measures"><div><span>${t('test.before')}</span><strong>${num(v.beforeRate)}<small>${t('network.unit')}</small></strong></div><div><span>${t('test.during')}</span><strong>${active?'…':num(v.duringRate)}<small>${t('network.unit')}</small></strong></div></div>${active?`<div class="lease-row"><span>${icon('history')}${t('test.remaining')}</span><b>${num(remaining,0)} ${t('seconds')}</b></div><div class="progress-track"><span style="width:${remaining/90*100}%"></span></div><p class="test-hint">${elapsed<8000?t('test.collecting'):t('test.ready')}</p><div class="test-actions">${btn(t('test.finish'),'finish','check','primary',`data-id="${v.id}" ${elapsed<8000||!canAct?'disabled':''}`)}${btn(t('cancel'),'cancel-test','','secondary',`data-id="${v.id}" ${!canAct?'disabled':''}`)}</div>`:`<div class="test-result"><span>${t('test.'+v.result)}</span>${v.status==='COMPLETED'?`<strong>−${num(v.reduction)} <small>${t('network.unit')}</small></strong>`:''}</div><p class="small muted">${t('test.resultNote')}</p>`}<div class="test-date">${date(v.startedAt,true)}</div></article>`;
}
function networkPage(){
    const filtered=state().sectors.filter(s=>matches(s.id,sectorName(s.id)));
    return `${heading(t('network'),t('network.title'),t('network.subtitle'),admin()?btn(t(state().simulatorPaused?'network.resume':'network.pause'),state().simulatorPaused?'resume':'pause',state().simulatorPaused?'play':'pause','secondary'):'')}${metrics()}${networkPanel()}<section class="panel table-panel">${panelHead(t('network.all'),t('network.pauseHint'))}<div class="table-scroll"><table><thead><tr>${['network.sector','network.building','network.rate','network.expected','network.status','network.last'].map(k=>`<th>${t(k)}</th>`).join('')}</tr></thead><tbody>${filtered.map(s=>`<tr><td><button class="table-sector" data-action="sector" data-id="${s.id}"><span class="sector-code">${s.id}</span>${sectorName(s.id)}</button></td><td>${s.building}</td><td class="numeric">${fresh(s)?num(s.rate):'—'} ${t('network.unit')}</td><td>${num(s.baseline)} ${t('network.unit')}</td><td>${statusBadge(s)}</td><td>${s.lastSeen?date(s.lastSeen,true):t('never')}</td></tr>`).join('')}</tbody></table></div></section>`;
}
function incidentsPage(){
    const items=state().incidents.filter(i=>(tab==='all'||(tab==='active'?i.status!=='RESOLVED':i.status==='RESOLVED'))&&matches(i.id,i.sectorId,sectorName(i.sectorId)));
    return `${heading(t('incidents'),t('incidents.title'),t('incidents.subtitle'),admin()?btn(t('dashboard.cta'),'inject','plus','primary'):'')}<div class="view-toolbar"><div class="tabs">${['all','active','completed'].map(x=>`<button data-tab="${x}" class="${tab===x?'selected':''}">${t(x)}</button>`).join('')}</div><span class="small muted">${t('incidents.threshold')}</span></div><section class="panel">${incidentCards(items)}</section>`;
}
function activityPage(){
    const items=state().audit.filter(a=>matches(a.actor,a.target,a.action,t('action.'+a.action),a.correlationId));
    return `${heading(t('activity'),t('activity.title'),t('activity.subtitle'),`<a class="btn secondary" href="/api/export/audit.csv">${icon('download')}${t('activity.export')}</a>`)}<section class="panel table-panel"><div class="table-scroll"><table><thead><tr>${['activity.when','activity.actor','activity.action','activity.target','activity.tech','activity.correlation'].map(k=>`<th>${t(k)}</th>`).join('')}</tr></thead><tbody>${items.map(a=>`<tr><td class="nowrap">${date(a.time,true)}</td><td><span class="actor-dot">${esc(a.actor.substring(0,1).toUpperCase())}</span>${esc(a.actor)}</td><td>${t('action.'+a.action)}</td><td><code>${esc(a.target)}</code></td><td><span class="badge ${a.technology==='UDP'?'isolated':'normal'}">${esc(a.technology)}</span></td><td><code class="correlation" title="${esc(a.correlationId)}">${esc(a.correlationId)}</code></td></tr>`).join('')}</tbody></table>${!items.length?empty('history',query?t('filter.none'):t('activity.empty')):''}</div></section>`;
}
function technologyPage(){
    const cards=[['socket','UDP','sensor',diagnostics.udpAccepted,'architecture.accepted'],['rmi','RMI','network',diagnostics.rmiCalls,'architecture.calls'],['jms','JMS','flow',diagnostics.jmsReceived,'architecture.received'],['jndi','JNDI','book',diagnostics.jndi?'✓':'—','architecture.resolved']];
    return `${heading('SOCKETS · RMI · JMS · JNDI',t('architecture.title'),t('architecture.subtitle'),`<a class="btn secondary" href="/openapi.yaml" target="_blank">${icon('code')}${t('architecture.docs')}</a>`)}<div class="tech-cards">${cards.map(([key,badge,ico,value,note])=>`<article class="panel tech-card"><div class="tech-card-top"><span class="tech-icon">${icon(ico)}</span><code>${badge}</code></div><h2>${t('architecture.'+key)}</h2><p>${t('architecture.'+key+'Desc')}</p><div class="tech-number">${typeof value==='number'?num(value,0):value??'—'}<small>${t(note)}</small></div></article>`).join('')}</div><section class="panel architecture-panel">${panelHead(t('technology'))}<div class="architecture-flow"><div class="arch-node">${icon('sensor')}<strong>${t('architecture.sensors')}</strong><code>6 × JSON + HMAC</code></div><span class="arch-link">UDP →</span><div class="arch-node primary-node">${icon('flask')}<strong>${t('architecture.core')}</strong><code>RMI Registry · H2</code></div><span class="arch-link">← RMI →</span><div class="arch-node">${icon('code')}<strong>${t('architecture.http')}</strong><code>HTTP · SSE</code></div><span class="arch-link">↔</span><div class="arch-node">${icon('grid')}<strong>${t('architecture.browser')}</strong><code>FR · EN · العربية</code></div></div><div class="architecture-bus"><span>JNDI lookup</span><div><strong>ActiveMQ</strong><code>Topic: goutte.events</code><code>Queue: goutte.missions</code></div><span>Transactional outbox</span></div><p class="panel-footnote">${icon('info')}${t('architecture.note')}</p></section><div class="two-columns"><section class="panel proof-panel">${panelHead(t('architecture.metrics'),'',btn(t('architecture.inspect'),'inspect','refresh','text'))}<dl class="diagnostic-list">${[['architecture.accepted','udpAccepted'],['architecture.rejected','udpRejected'],['architecture.sent','jmsSent'],['architecture.received','jmsReceived'],['architecture.missions','missionsReceived'],['architecture.outbox','outboxPending']].map(([k,key])=>`<div><dt>${t(k)}</dt><dd>${diagnostics[key]===null?'—':num(diagnostics[key],0)}</dd></div>`).join('')}</dl><pre id="api-response" class="api-response" hidden></pre></section><section class="panel deployment-panel"><span class="mini-label">DOCKER · JAVA 17 · SPRING BOOT</span><h2>${t('simulation')}</h2><p>${t('architecture.docker')}</p><code class="command-line">docker compose up --build</code><div class="security-note">${icon('shield')}<p>${t('architecture.security')}</p></div></section></div>`;
}
function guidePage(){return `${heading(t('guide'),t('guide.title'),t('guide.subtitle'),admin()?btn(t('reset'),'reset','refresh','secondary'):'')}<section class="panel guide-panel">${[1,2,3,4,5].map(n=>`<div class="guide-step"><span>${String(n).padStart(2,'0')}</span><div><h2>${t('guide.step'+n)}</h2><p>${t('guide.desc'+n)}</p></div>${icon(['plus','flask','search','check','shield'][n-1])}</div>`).join('')}</section><div class="two-columns"><section class="panel prose-panel">${icon('info')}<h2>${t('guide.limits')}</h2><p>${t('guide.limitsText')}</p></section><section class="panel prose-panel">${icon('shield')}<h2>${t('guide.roles')}</h2><p>${t('guide.rolesText')}</p></section></div><section class="credits-panel"><span class="mini-label">${t('guide.credits')}</span><p>${t('guide.creditsText')}</p></section>`;}
function render(){
    if(!user||!$('#main'))return;
    prefs();
    const activeCount=state()?.incidents.filter(i=>i.status!=='RESOLVED').length||0;
    $('#nav-count').textContent=num(activeCount,0);$('#notification-dot').hidden=!activeCount;
    $('#connection-status').innerHTML=`<i class="tiny-dot ${!online?'danger':''}"></i>${t(!online?'offline':sseConnected?'live':'reconnecting')} <span class="mono">${snapshot?date(snapshot.serverTime):''}</span>`;
    const banners=`${!online&&snapshot?`<div class="notice error">${icon('alert')}${t('notice.stale')}</div>`:''}${state()?.simulatorPaused?`<div class="notice warning">${icon('pause')}${t('notice.paused')}</div>`:''}`;
    if(!state()){$('#main').innerHTML=`<div class="initial-loading">${icon('drop')}<h2>${online?t('loading'):t('offline')}</h2>${btn(t('retry'),'refresh','refresh','primary')}</div>`;return;}
    const views={overview:dashboard,investigations:testsPage,network:networkPage,incidents:incidentsPage,activity:activityPage,technology:technologyPage,guide:guidePage};
    $('#main').innerHTML=banners+(views[page]||dashboard)();
    if(!online)$$('#main [data-action]').forEach(b=>{if(!['refresh','sector','inspect'].includes(b.dataset.action))b.disabled=true;});
    if(drawer&&!pendingAction)renderDrawer();
}
async function refresh(){
    if(!user||fetching)return;fetching=true;
    try{const data=await api('/api/snapshot');snapshot={...data,receivedAt:Date.now()};online=true;}
    catch(e){online=false;if(e.status===401){user=null;login();return;}}
    finally{fetching=false;if(user)render();}
}
async function refreshDiagnostics(){try{diagnostics=await api('/api/diagnostics');if(page==='technology')render();}catch{}}
function startStream(){
    stopStream();stream=new EventSource('/api/events');
    stream.addEventListener('ready',()=>{sseConnected=true;render();});
    stream.addEventListener('water-event',()=>{sseConnected=true;clearTimeout(refreshTimer);refreshTimer=setTimeout(refresh,200);});
    stream.onerror=()=>{sseConnected=false;};
}
function stopStream(){if(stream)stream.close();stream=null;sseConnected=false;}
async function enter(){
    page=location.hash.slice(1)||'overview';if(!['overview','network','incidents','investigations','activity','technology','guide'].includes(page))page='overview';
    shell();await refresh();if(!user)return;startStream();refreshDiagnostics();api('/api/weather').then(w=>{weather=w;if(page==='overview')render();}).catch(()=>{});
}
function navigate(next){if(!user)return;page=next;tab='all';drawer=null;closeOverlay();location.hash=next;shell();if(next==='technology')refreshDiagnostics();}
let previousFocus=null;
function openOverlay(content,type='modal'){
    if(!$('#overlay-root').childElementCount)previousFocus=document.activeElement;
    $('#overlay-root').innerHTML=`<div class="overlay-backdrop" data-action="close-overlay"></div><section class="${type}" role="dialog" aria-modal="true" aria-labelledby="dialog-title" tabindex="-1">${content}</section>`;
    document.body.classList.add('has-overlay');
    $('.'+type).focus();
}
function closeOverlay(){pendingAction=null;drawer=null;$('#overlay-root').innerHTML='';document.body.classList.remove('has-overlay');previousFocus?.focus();}
function modal(action,id){
    const config={inject:['inject.title','inject.desc','inject.action','INJECT'],start:['test.startTitle','test.startDesc','test.start','START_TEST'],repair:['repair.title','repair.desc','confirm','REPAIR'],resolve:['resolve.title','resolve.desc','incidents.resolve','RESOLVE'],reset:['reset.title','reset.desc','confirm','RESET'],pause:['pause.title','pause.desc','confirm','PAUSE'],'cancel-test':['test.cancel','test.lease','confirm','CANCEL_TEST']};
    const c=config[action];if(!c)return;drawer=null;pendingAction={action:c[3],sectorId:id,testId:action==='cancel-test'?id:null};
    const options=['inject','start'].includes(action)?`<label for="sector-choice">${t('test.choose')}</label><select id="sector-choice">${state().sectors.map(s=>`<option value="${s.id}" ${(id||'B2')===s.id?'selected':''}>${s.id} — ${sectorName(s.id)} (${t('network.building')} ${s.building})</option>`).join('')}</select>`:'';
    openOverlay(`<div class="dialog-top"><span class="dialog-symbol">${icon(action==='start'?'flask':action==='repair'?'wrench':'drop')}</span><button class="icon-btn" data-action="close-overlay" aria-label="${t('close')}">${icon('close')}</button></div><span class="mini-label">${t('notice.simulation')}</span><h2 id="dialog-title">${t(c[0])}</h2><p>${t(c[1])}</p>${options}<div id="command-error" class="form-error" role="alert"></div><div class="dialog-actions">${btn(t('cancel'),'close-overlay','','secondary')}${btn(t(c[2]),'confirm-command','check','primary')}</div>`);
}
function renderDrawer(){
    const s=sector(drawer);if(!s){closeOverlay();return;}
    const test=testFor(s),inc=state().incidents.find(i=>i.sectorId===s.id&&i.status!=='RESOLVED');
    const content=`<div class="dialog-top"><span class="sector-code large">${s.id}</span><button class="icon-btn" data-action="close-overlay" aria-label="${t('close')}">${icon('close')}</button></div><span class="mini-label">${t('network.building')} ${s.building}</span><h2 id="dialog-title">${sectorName(s.id)}</h2>${statusBadge(s)}<div class="drawer-reading"><strong>${fresh(s)?num(s.rate):'—'}</strong><span>${t('network.unit')}</span></div><div class="drawer-stats"><div><span>${t('network.baseline')}</span><strong>${num(s.baseline)} ${t('network.unit')}</strong></div><div><span>${t('network.last')}</span><strong>${s.lastSeen?date(s.lastSeen,true):t('never')}</strong></div></div><div class="drawer-chart">${chart(s.samples.map(v=>({...v,expected:s.baseline})),true)}</div><p class="small muted">${t('test.resultNote')}</p><div class="drawer-actions">${test?btn(t('investigations'),'goto-tests','flask','primary'):btn(t('incidents.start'),'start','flask','primary',`data-id="${s.id}" ${!fresh(s)||!online?'disabled':''}`)}${admin()?btn(t(s.leak>0?'incidents.repair':'dashboard.cta'),s.leak>0?'repair':'inject',s.leak>0?'wrench':'plus','secondary',`data-id="${s.id}" ${!online?'disabled':''}`):''}${admin()&&inc&&s.leak===0?btn(t('incidents.resolve'),'resolve','check','secondary',`data-id="${s.id}" ${!online?'disabled':''}`):''}</div><div class="drawer-note">${icon('info')}${t('network.disclaimer')}</div>`;
    if($('.drawer')){const focusId=document.activeElement?.dataset.action;$('.drawer').innerHTML=content;if(focusId)$(`[data-action="${focusId}"]`,$('.drawer'))?.focus();}
    else openOverlay(content,'drawer');
}
async function command(command,modalOpen=false){
    if(busy)return;busy=true;
    const confirm=$('[data-action="confirm-command"]');if(confirm)confirm.disabled=true;
    try{
        await api('/api/commands',{method:'POST',body:JSON.stringify({requestId:crypto.randomUUID(),...command})});
        closeOverlay();toast(t('toast.success'));await refresh();refreshDiagnostics();
    }catch(e){const message=t('error.'+e.message);if(modalOpen&&$('#command-error'))$('#command-error').textContent=message;else toast(message,true);}
    finally{busy=false;if(confirm?.isConnected)confirm.disabled=false;}
}
document.addEventListener('click',async e=>{
    const sidebar=$('.sidebar.mobile-open');if(sidebar&&!e.target.closest('.sidebar')&&!e.target.closest('[data-action=menu]')){sidebar.classList.remove('mobile-open');return;}
    const nav=e.target.closest('[data-page]');if(nav){navigate(nav.dataset.page);return;}
    const tabEl=e.target.closest('[data-tab]');if(tabEl){tab=tabEl.dataset.tab;render();return;}
    const el=e.target.closest('[data-action]');if(!el||el.disabled)return;const action=el.dataset.action,id=el.dataset.id;
    switch(action){
        case 'theme':theme=theme==='dark'?'light':'dark';store.set('ge.theme',theme);prefs();$$('[data-action="theme"]').forEach(b=>b.innerHTML=icon(theme==='dark'?'sun':'moon'));break;
        case 'menu':$('.sidebar')?.classList.toggle('mobile-open');break;
        case 'password':{const p=$('#password');p.type=p.type==='password'?'text':'password';break;}
        case 'demo-account':$('#username').value=id;$('#password').value='Goutte2027!';$('#password').focus();break;
        case 'logout':try{await api('/api/auth/logout',{method:'POST'});}catch{}user=null;snapshot=null;online=false;closeOverlay();await getCsrf();login();break;
        case 'refresh':await refresh();refreshDiagnostics();break;
        case 'sector':drawer=id;pendingAction=null;renderDrawer();break;
        case 'close-overlay':if(!busy)closeOverlay();break;
        case 'goto-tests':closeOverlay();navigate('investigations');break;
        case 'confirm-command':if(pendingAction){await command({...pendingAction,sectorId:$('#sector-choice')?.value||pendingAction.sectorId},true);}break;
        case 'finish':await command({action:'COMPLETE_TEST',testId:id});break;
        case 'resume':await command({action:'RESUME'});break;
        case 'inspect':try{const result=await api('/api/diagnostics');const output=$('#api-response');output.hidden=false;output.textContent=JSON.stringify(result,null,2);}catch(e){toast(t('error.'+e.message),true);}break;
        default:modal(action,id);
    }
});
document.addEventListener('change',e=>{if(e.target.id==='language'){lang=e.target.value;store.set('ge.lang',lang);closeOverlay();if(user)shell();else login();}});
document.addEventListener('input',e=>{if(e.target.id==='search'){query=e.target.value;render();}});
document.addEventListener('submit',async e=>{
    if(e.target.id!=='login-form')return;e.preventDefault();const submit=$('button[type="submit"]',e.target);submit.disabled=true;
    try{
        await getCsrf();
        const response=await fetch('/api/auth/login',{method:'POST',credentials:'same-origin',headers:{'Content-Type':'application/x-www-form-urlencoded',[csrf.headerName]:csrf.token},body:new URLSearchParams(new FormData(e.target))});
        if(!response.ok)throw new Error('BAD_CREDENTIALS');
        await getCsrf();user=await api('/api/me');await enter();
    }catch(e){$('#login-error').textContent=t('error.'+(e.message==='BAD_CREDENTIALS'?e.message:'NETWORK'));}
    finally{if(submit.isConnected)submit.disabled=false;}
});
document.addEventListener('keydown',e=>{
    if(e.key==='Escape'&&!busy){closeOverlay();$('.sidebar')?.classList.remove('mobile-open');}
    if(e.key==='/'&&!['INPUT','TEXTAREA','SELECT'].includes(document.activeElement?.tagName)&&user){e.preventDefault();$('#search')?.focus();}
    if(e.key==='Tab'&&$('#overlay-root').childElementCount){const focusable=$$('button:not(:disabled),select,input,a[href]', $('#overlay-root'));if(!focusable.length)return;const first=focusable[0],last=focusable.at(-1);if(e.shiftKey&&(document.activeElement===first||document.activeElement.classList.contains('modal')||document.activeElement.classList.contains('drawer'))){e.preventDefault();last.focus();}else if(!e.shiftKey&&document.activeElement===last){e.preventDefault();first.focus();}}
});
window.addEventListener('hashchange',()=>{const next=location.hash.slice(1);if(user&&next!==page&&['overview','network','incidents','investigations','activity','technology','guide'].includes(next))navigate(next);});
setInterval(()=>{if(user&&!document.hidden)refresh();},3000);
setInterval(()=>{if(user&&!document.hidden)refreshDiagnostics();},12000);
setInterval(()=>{if(user&&!document.hidden&&page==='overview')api('/api/weather').then(w=>{weather=w;}).catch(()=>{});},600000);
window.addEventListener('beforeunload',stopStream);
prefs();
try{await getCsrf();user=await api('/api/me');await enter();}catch{login();}
