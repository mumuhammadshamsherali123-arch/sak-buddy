(function(){
const API='https://adn-academy-api.onrender.com/api/agent';
const $=s=>document.querySelector(s);
const B=window.Buddy||null;
const hist=[];let fails=0,busy=false,alive=false,pend=null,ttsRes=null,curAudio=null;
function bubble(t,sm){const b=$('#bubble');if(!t){b.style.display='none';return}b.style.display='block';b.innerHTML=(sm?'<small>'+esc(sm)+'</small>':'')+esc(t)}
const esc=s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
function mic(on){$('#mic').style.display=on?'block':'none'}
function btns(on){$('#btns').style.display=on?'flex':'none'}
function emoOf(t){if(/😊|😄|मुबारक|खुश|शुक्र|वाह|बहुत अच्छ|ماشاءاللہ|مبارک|خوش/.test(t))return'happy';if(/माफ़|माफ|सॉरी|दुख|افسوس|معذرت|sorry/i.test(t))return'sad';if(/\?|؟/.test(t))return'think';return'neutral'}
const NETQ={};
window.onNet=(id,ok,d,ct)=>{const f=NETQ[id];if(!f)return;delete NETQ[id];f({ok:ok,d:d,ct:ct})};
function net(url,obj,bin,ms){return new Promise(res=>{const body=JSON.stringify(obj);
 if(B&&B.net){const id=Math.random().toString(36).slice(2);NETQ[id]=res;B.net(id,url,body,!!bin);setTimeout(()=>{if(NETQ[id]){delete NETQ[id];res({ok:false})}},ms||80000)}
 else fetch(url,{method:'POST',headers:{'Content-Type':'application/json'},body}).then(async x=>{if(!x.ok)return res({ok:false});if(bin){return res({ok:true,blob:await x.blob()})}res({ok:true,d:await x.text()})}).catch(()=>res({ok:false}))})}
function b64blob(d,ct){const s=atob(d),u=new Uint8Array(s.length);for(let i=0;i<s.length;i++)u[i]=s.charCodeAt(i);return new Blob([u],{type:ct||'audio/mpeg'})}
function say(text,emo){return new Promise(async res=>{bubble(text);Avatar.emotion(emo||emoOf(text));
 let done=false;const fin=()=>{if(done)return;done=true;Avatar.speaking(false);Avatar.emotion('neutral');ttsRes=null;res()};
 ttsRes=fin;
 try{const lg=/[\u0600-\u06FF]/.test(text)?'ur':'hi';const r=await net(API.replace('/agent','/tts'),{text:text.slice(0,500),lang:lg},true,7000);
  if(r.ok){const bl=r.blob||b64blob(r.d,r.ct);const au=new Audio(URL.createObjectURL(bl));curAudio=au;
   let an=null,buf=null;try{const AC=window.AudioContext||window.webkitAudioContext;const c=new AC();const src=c.createMediaElementSource(au);an=c.createAnalyser();an.fftSize=256;src.connect(an);an.connect(c.destination);buf=new Uint8Array(an.frequencyBinCount)}catch(e){}
   au.onplay=()=>{Avatar.speaking(true);(function tick(){if(done)return;if(an){an.getByteFrequencyData(buf);let s=0;for(let i=2;i<40;i++)s+=buf[i];Avatar.level(Math.min(1,s/(38*140)))}if(!au.ended&&!done)requestAnimationFrame(tick)})()};
   au.onended=fin;au.onerror=()=>{if(!done)nativeSay(text,fin)};
   await au.play();return}}catch(e){}
 nativeSay(text,fin)})}
function nativeSay(text,fin){Avatar.speaking(true);Avatar.level(null);if(B&&B.tts){window.onTtsDone=()=>{fin()};B.tts(text);setTimeout(fin,Math.min(30000,2500+text.length*120))}else setTimeout(fin,1200+text.length*70)}
function listen(){if(!alive)return;mic(true);if(B&&B.listen)B.listen('hi-IN');else{mic(false)}}
window.onVoice=async t=>{mic(false);fails=0;if(!alive)return;await handle(String(t||''))};
window.onVoiceErr=async c=>{mic(false);if(!alive)return;if(c==='1'||c==='2'){await say('नेट में दिक्कत है।','sad');hide();return}fails++;if(fails>=2){await say('ठीक है, जब ज़रूरत हो बुला लीजिए।','happy');hide();return}bubble('सुन नहीं पाया… फिर बोलिए');listen()};
function hide(){alive=false;mic(false);btns(false);bubble('');try{if(curAudio)curAudio.pause()}catch(e){}Avatar.speaking(false);if(B&&B.hide)B.hide()}
function yesNo(t){const s=t.toLowerCase();if(/(^|\s)(haan|han|ha|yes|ok|okay|kar do|karo|theek hai|thik hai)(\s|$)|हाँ|हां|हा |कर दो|करो|ठीक है|जी|جی|ہاں|کر دو|کرو/.test(s))return true;if(/nahi|nahin|no|mat|नहीं|नही|मत|نہیں|نا |مت/.test(s))return false;return null}
async function handle(t){busy=true;bubble(t,'आपने कहा');const s=t.toLowerCase();
 if(pend){const yn=yesNo(s);const p=pend;if(yn===null){await say('हाँ या नहीं बोलिए।','think');listen();return}pend=null;btns(false);
  if(yn){const r=B&&B.act?B.act(p.k,p.a||'',p.b||''):'यह यहाँ नहीं चलेगा';if(r==='ok'){await say('हो गया।','happy')}else await say(r,'sad')}else await say('ठीक है, रद्द कर दिया।');
  hide();return}
 const pc=window.phoneCmd?phoneCmd(t):null;
 if(pc){if(['call','sms','wa'].includes(pc.k)){pend=pc;btns(true);await say(pc.d+' — करूँ?','think');listen();return}
  const r=B&&B.act?B.act(pc.k,pc.a||'',pc.b||''):'यह यहाँ नहीं चलेगा';
  if(r==='ok'){bubble('✔ '+pc.d);Avatar.emotion('happy');setTimeout(hide,500)}else{await say(r,'sad');hide()}
  return}
 if(/^(बंद|band|bas|bye|alvida|अलविदा|بس|بند|خدا حافظ|शुक्रिया|धन्यवाद|shukriya|شکریہ)|बस करो|बस रहने दो/.test(s)){await say('अल्लाह हाफ़िज़!','happy');hide();return}
 Avatar.emotion('think');bubble('सोच रहा हूँ…',t);
 let r;for(let k=0;k<2&&!r;k++){const x=await net(API,{message:'सिर्फ़ उतना ही जवाब दो जितना पूछा गया, एक-दो छोटे वाक्य, कोई अतिरिक्त बात नहीं। सवाल: '+t,history:hist.slice(-4)},false,80000);if(x.ok){try{r=JSON.parse(x.d).reply||'जवाब नहीं मिला'}catch(e){}}}
 if(!r)r='नेट या सर्वर में दिक्कत है, थोड़ी देर बाद फिर कोशिश कीजिए।';
 hist.push({r:'u',t});hist.push({r:'a',t:r});await say(r);hide()}
$('#yes').onclick=()=>{if(pend){const p=pend;pend=null;btns(false);const r=B&&B.act?B.act(p.k,p.a||'',p.b||''):'यह यहाँ नहीं चलेगा';say(r==='ok'?'हो गया।':r,r==='ok'?'happy':'sad').then(hide)}};
$('#no').onclick=()=>{pend=null;btns(false);say('ठीक है, रद्द कर दिया।').then(hide)};
$('#x').onclick=()=>hide();
window.onWake=async()=>{alive=true;fails=0;pend=null;$('#x').style.display='block';await say('जी बोलिए, मैं क्या कर सकता हूँ?','happy');listen()};
if(!B)document.body.classList.add('pv');
// ---- phone commands (safe: always confirmed, call/SMS/WhatsApp only prepared)
const APPALIAS={'यूट्यूब':'youtube','یوٹیوب':'youtube','व्हाट्सएप':'whatsapp','वाट्सएप':'whatsapp','व्हाट्सऐप':'whatsapp','واٹس ایپ':'whatsapp','कैमरा':'camera','کیمرہ':'camera','गैलरी':'gallery','گیلری':'gallery','फोन':'phone','क्रोम':'chrome','सेटिंग':'settings','कैलकुलेटर':'calculator','घड़ी':'clock','फेसबुक':'facebook','इंस्टाग्राम':'instagram','टेलीग्राम':'telegram','मैप्स':'maps'};
window.phoneCmd=function(t){const s=t.toLowerCase().replace(/[।?!.]+$/,'').trim();
 const has=a=>a.some(w=>s.includes(w)),strip=a=>{let r=s;a.forEach(w=>{r=r.split(w).join(' ')});return r.replace(/\s+/g,' ').trim()};
 const num=(s.match(/\+?\d[\d\s-]{6,}\d/)||[''])[0].replace(/[\s-]/g,'');
 if(has(['torch','flashlight','टॉर्च','फ्लैश','ٹارچ'])){const off=has(['off','band','बंद','بند']);return{k:'torch',a:off?'off':'on',d:'टॉर्च '+(off?'बंद':'चालू')+' करना'}}
 if(has(['volume','वॉल्यूम','आवाज़ ','awaz','آواز','ویلیوم'])){const up=has(['badha','बढ़ा','बढा','up','زیادہ','بڑھا','increase']);const dn=has(['kam','कम','down','घटा','low','کم']);if(up||dn)return{k:'vol',a:up?'up':'down',d:'आवाज़ '+(up?'बढ़ाना':'घटाना')}}
 if(has(['alarm','अलार्म','الارم'])){const m=s.match(/(\d{1,2})\s*[:.]\s*(\d{2})/)||s.match(/(\d{1,2})\s*(?:baje|बजे|بجے|am|pm|a\.m|p\.m)?/);if(m){let hh=+m[1],mm=+(m[2]||0);if(/pm|p\.m|शाम|रात|sham|raat|شام|رات/.test(s)&&hh<12)hh+=12;if(hh<24&&mm<60)return{k:'alarm',a:String(hh),b:String(mm),d:'अलार्म '+hh+':'+(mm<10?'0':'')+mm+' लगाना'}}}
 if(has(['whatsapp','व्हाट्सएप','वाट्सएप','व्हाट्सऐप','واٹس'])&&num){const msg=strip(['whatsapp','व्हाट्सएप','वाट्सएप','व्हाट्सऐप','message','मैसेज','भेजो','bhejo','send',num,'पर','par','को','ko','واٹس ایپ','پر']);return{k:'wa',a:num.replace('+',''),b:msg,d:'WhatsApp पर '+num+' का चैट खोलना'+(msg?' और संदेश तैयार करना (भेजना आप दबाएँगे)':'')}}
 if(has(['sms','एसएमएस','ایس ایم ایس'])&&num){const msg=strip(['sms','एसएमएस','message','मैसेज','भेजो',num,'पर','par']);return{k:'sms',a:num,b:msg,d:'SMS तैयार करना (भेजना आप दबाएँगे)'}}
 if(has(['call','कॉल','کال','phone laga','फोन लगा','dial'])&&num)return{k:'call',a:num,d:num+' का डायल स्क्रीन खोलना (कॉल आप दबाएँगे)'};
 if(has(['youtube','यूट्यूब','یوٹیوب'])&&has(['search','dhundo','ढूंढो','खोजो','चलाओ','play','dekho','देखो','تلاش'])){const q=strip(['youtube','यूट्यूब','یوٹیوب','search','dhundo','ढूंढो','खोजो','पर','par','चलाओ','play','dekho','देखो','تلاش','پر']);if(q)return{k:'yt',a:q,d:'YouTube पर खोजना: '+q}}
 if(has(['map','नक्शा','नेविगेट','navigate','रास्ता','raasta','راستہ','نقشہ'])){const q=strip(['maps','map','नक्शा','में','mein','नेविगेट','navigate','रास्ता','raasta','dikhao','दिखाओ','راستہ','نقشہ']);if(q)return{k:'map',a:q,d:'नक्शे पर खोजना: '+q}}
 if(has(['wifi','वाईफाई','वाई-फाई','وائی فائی'])&&has(['setting','सेटिंग','khol','खोल','کھول']))return{k:'settings',a:'wifi',d:'Wi-Fi सेटिंग खोलना'};
 if(has(['bluetooth','ब्लूटूथ','بلوٹوتھ'])&&has(['setting','सेटिंग','khol','खोल','کھول']))return{k:'settings',a:'bt',d:'Bluetooth सेटिंग खोलना'};
 if(has(['camera','कैमरा','کیمرہ'])&&has(['khol','खोल','open','کھول']))return{k:'camera',d:'कैमरा खोलना'};
 if(has(['google','search','dhundo','ढूंढो','खोजो','تلاش کرو','सर्च'])&&!has(['kholo','खोलो'])){const q=strip(['google','search','dhundo','ढूंढो','खोजो','پر','par','सर्च','karo','करो','تلاش','کرو']);if(q&&s.length>6)return{k:'web',a:q,d:'Google पर खोजना: '+q}}
 if(has(['band karo','band kar','बंद करो','बंद कर','بند کرو','بند کر','close','kill'])){let q=strip(['band karo','band kar do','band kar','बंद करो','बंद कर दो','बंद कर','بند کرو','بند کر دو','close','kill','app','ऐप','ایپ','इसे','इस','यह','ye','ko','को','please','do','दो']);if(q)q=APPALIAS[q]||q;if(q||has(['app','ऐप','ایپ','इसे','यह','ye ']))return{k:'close',a:q,d:(q?q+' ':'ऐप ')+'बंद करना'}}
 const ov=['open','kholo','khol do','khol','खोलो','खोल दो','खोल','کھولو','کھول دو','کھول','chalu karo','चालू करो'];
 if(has(ov)){let q=strip(ov.concat(['app','ऐप','ایپ','को','ko','please','pls']));if(q){q=APPALIAS[q]||q;return{k:'open',a:q,d:'ऐप खोलना: '+q}}}
 return null};
})();
