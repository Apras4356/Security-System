#pragma once
#include <Arduino.h>
#include <WebServer.h>
#include "Globals.h"
#include "CloudManager.h"
#include "JammingManager.h"
#include "LocalSoundManager.h"

extern bool requireAuth();
extern bool isWebAuthorized();
extern String getStyles();
extern String T(String en, String el);

// --- Live Sensor Toggle Endpoint ---
inline void handleToggleSensorApi() {
  if (!requireAuth()) return;
  String key = server.arg("key");
  bool hasVal = server.hasArg("val");
  bool val = server.arg("val") == "1" || server.arg("val") == "true";

  if (key == "laser") laserEnabled = hasVal ? val : !laserEnabled;
  else if (key == "smoke") smokeEnabled = hasVal ? val : !smokeEnabled;
  else if (key == "wifi") wifiDetectionEnabled = hasVal ? val : !wifiDetectionEnabled;
  else if (key == "jamming") jammingDetectionEnabled = hasVal ? val : !jammingDetectionEnabled;
  else {
    server.send(400, "application/json", "{\"error\":\"Unknown sensor key\"}");
    return;
  }
  saveSensorPrefs();
  requestCloudSyncNow();

  String out = "{\"ok\":true,\"laser\":" + String(laserEnabled ? "true" : "false") +
               ",\"smoke\":" + String(smokeEnabled ? "true" : "false") +
               ",\"wifi\":" + String(wifiDetectionEnabled ? "true" : "false") +
               ",\"jamming\":" + String(jammingDetectionEnabled ? "true" : "false") + "}";
  server.send(200, "application/json", out);
}

// --- RF & Jamming Analytics Endpoints ---
inline void handleRfAnalyticsApi() {
  if (!requireAuth()) return;
  server.send(200, "application/json", getRfAnalyticsJson());
}

inline void handleRfScanApi() {
  if (!requireAuth()) return;
  server.send(200, "application/json", runRfChannelScanJson());
}

// --- Local Sound Studio Endpoints ---
inline void handleLocalSoundsListApi() {
  if (!requireAuth()) return;
  server.send(200, "application/json", localSoundsListJson());
}

inline void handleLocalSoundAudioApi() {
  if (!requireAuth()) return;
  String id = server.arg("id");
  if (!localSoundServeAudio(server, id)) {
    server.send(404, "text/plain", "Sound not found");
  }
}

inline void handleLocalSoundSelectApi() {
  if (!requireAuth()) return;
  String id = server.arg("id");
  if (!localSoundQueueSelect(id)) {
    server.send(404, "application/json", "{\"error\":\"Sound not found\"}");
    return;
  }
  server.send(200, "application/json", "{\"ok\":true,\"status\":\"syncing\"}");
}

inline void handleLocalSoundDeleteApi() {
  if (!requireAuth()) return;
  String id = server.arg("id");
  if (!localSoundDelete(id)) {
    server.send(400, "application/json", "{\"error\":\"Cannot delete built-in or invalid sound\"}");
    return;
  }
  server.send(200, "application/json", "{\"ok\":true}");
}

inline void handleLocalSoundTestApi() {
  if (!requireAuth()) return;
  mouthSerialSendLine("P");
  server.send(200, "application/json", "{\"ok\":true}");
}

static bool localUploadAuthOk = false;
static bool localUploadStarted = false;

inline void handleLocalSoundUploadDone() {
  if (!isWebAuthorized() || !localUploadAuthOk) {
    localSoundAbortUpload();
    localUploadStarted = false;
    server.send(401, "application/json", "{\"error\":\"Unauthorized\"}");
    return;
  }
  bool ok = false;
  String resp = localSoundFinalizeUpload(ok);
  localUploadStarted = false;
  server.send(ok ? 201 : 400, "application/json", resp);
}

inline void handleLocalSoundUploadChunk() {
  HTTPUpload &up = server.upload();
  if (up.status == UPLOAD_FILE_START) {
    localUploadAuthOk = isWebAuthorized();
    localUploadStarted = false;
    if (!localUploadAuthOk) return;
    String nm = server.arg("name");
    if (nm.length() == 0) nm = up.filename;
    localUploadStarted = localSoundBeginUpload(nm);
  } else if (up.status == UPLOAD_FILE_WRITE) {
    if (localUploadAuthOk && localUploadStarted) {
      if (!localSoundWriteUploadChunk(up.buf, up.currentSize)) {
        localUploadStarted = false;
      }
    }
  } else if (up.status == UPLOAD_FILE_ABORTED) {
    localSoundAbortUpload();
    localUploadStarted = false;
  }
}

// --- Offline /jamming RF & Jamming Analytics Workbench Page ---
inline void handleJammingPage() {
  if (!requireAuth()) return;
  server.setContentLength(CONTENT_LENGTH_UNKNOWN);
  server.send(200, "text/html", "");

  server.sendContent(
      "<!DOCTYPE html><html><head><meta charset='UTF-8'>"
      "<meta name='viewport' content='width=device-width,initial-scale=1'>"
      "<title>RF & Jamming Analytics</title>"
      "<script>try{if(localStorage.getItem('brain_local_theme')==='dark')document.documentElement.dataset.theme='dark';}catch(e){}</script>"
      + getStyles() +
      "</head><body><div class='wrap'>");

  server.sendContent(
      "<header class='hdr'><div class='brand'><strong>" +
      T("RF & Wi-Fi Jamming Analytics", "Αναλυτικά RF & Wi-Fi Jamming") +
      "</strong><span class='sub'>" +
      T("Real-time 802.11 management frame monitor (offline)", "Παρακολούθηση πακέτων 802.11 σε πραγματικό χρόνο") +
      "</span></div><div class='hdr-actions'>"
      "<button class='icon-btn' onclick='toggleTheme()'>◐</button>"
      "<a class='btn btn-sm' href='/'>" + T("← Dashboard", "← Πίνακας") + "</a></div></header>");

  server.sendContent(
      "<div class='banner status-offline' id='jamBanner'><div>"
      "<div class='eyebrow' id='jamEyebrow'>RF SHIELD</div>"
      "<h2 class='st-title' id='jamTitle'>Monitoring...</h2>"
      "<p class='st-desc' id='jamDesc'>Listening for spoofed Deauth/Disassoc frames & 2.4 GHz blackouts.</p>"
      "</div><button class='btn btn-ink' id='jamToggleBtn' onclick='toggleGuard()'>Toggle Guard</button></div>");

  server.sendContent(
      "<div class='kpi-grid'>"
      "<div class='kpi'><div class='kpi-l'>Deauth / 3s</div><div class='kpi-v' id='kDeauth'>0</div></div>"
      "<div class='kpi'><div class='kpi-l'>Disassoc / 3s</div><div class='kpi-v' id='kDisassoc'>0</div></div>"
      "<div class='kpi'><div class='kpi-l'>Lifetime Attacks</div><div class='kpi-v' id='kLife'>0</div></div>"
      "<div class='kpi'><div class='kpi-l'>Radar Node Hz</div><div class='kpi-v' id='kRadar'>0 Hz</div></div>"
      "<div class='kpi'><div class='kpi-l'>Wi-Fi RSSI / Ch</div><div class='kpi-v' id='kRssi'>—</div></div>"
      "<div class='kpi'><div class='kpi-l'>Wi-Fi Disconnects</div><div class='kpi-v' id='kDisc'>0</div></div>"
      "</div>");

  server.sendContent(
      "<section class='panel'><div class='panel-hdr'><h3>" +
      T("Deauth / Disassoc Timeline (3 min)", "Χρονολόγιο Deauth / Disassoc (3 λ)") +
      "</h3><span class='muted mono' id='thrLabel'>THR: 12 / 3s</span></div>"
      "<div class='panel-pad'><canvas id='tlCanvas' width='860' height='210' class='chart-canvas'></canvas>"
      "<div class='kv-line' style='margin-top:10px'><span>Last Source MAC</span><span class='mono' id='kMac'>None</span></div>"
      "<div class='kv-line'><span>Router BSSID</span><span class='mono' id='kBssid'>—</span></div>"
      "</div></section>");

  server.sendContent(
      "<section class='panel'><div class='panel-hdr'><h3>" +
      T("2.4 GHz Channel Occupancy & Neighbor APs", "Φάσμα Καναλιών 2.4 GHz & Γειτονικά AP") +
      "</h3><button class='btn btn-ink btn-sm' id='scanBtn' onclick='runScan()'>" +
      T("Scan 2.4 GHz Channels", "Σάρωση Καναλιών") +
      "</button></div><div class='panel-pad'>"
      "<canvas id='chCanvas' width='860' height='165' class='chart-canvas'></canvas>"
      "<div class='tbl-wrap' style='margin-top:12px'><table class='tbl'><thead><tr>"
      "<th>SSID</th><th>BSSID</th><th>CH</th><th>RSSI</th><th>Auth</th>"
      "</tr></thead><tbody id='apRows'><tr><td colspan='5' class='muted'>Click Scan to inspect 2.4 GHz spectrum.</td></tr></tbody></table></div>"
      "</div></section>");

  server.sendContent(
      "<script>"
      "let guardOn=true;"
      "function isDark(){return document.documentElement.dataset.theme==='dark';}"
      "function toggleTheme(){const n=isDark()?'light':'dark';document.documentElement.dataset.theme=n;localStorage.setItem('brain_local_theme',n);poll();}"
      "function drawTimeline(d){"
      "  const c=document.getElementById('tlCanvas'),x=c.getContext('2d'),w=c.width,h=c.height;"
      "  const dark=isDark();x.fillStyle=dark?'#111110':'#f7f6f2';x.fillRect(0,0,w,h);"
      "  const dh=d.deauthHist||[],ah=d.disassocHist||[],n=dh.length||1;"
      "  let mx=d.threshold*1.5;for(let i=0;i<n;i++)mx=Math.max(mx,dh[i]+ah[i]+2);"
      "  const py=v=>h-24-(v/mx)*(h-40);"
      "  x.strokeStyle=dark?'#2a2a26':'#e4e0d8';x.lineWidth=1;"
      "  for(let g=0;g<=3;g++){const y=16+(g/3)*(h-40);x.beginPath();x.moveTo(0,y);x.lineTo(w,y);x.stroke();}"
      "  const ty=py(d.threshold);x.strokeStyle='#b91c1c';x.setLineDash([6,4]);x.beginPath();x.moveTo(0,ty);x.lineTo(w,ty);x.stroke();x.setLineDash([]);"
      "  const bw=w/n;"
      "  for(let i=0;i<n;i++){"
      "    const tot=dh[i]+ah[i];const bx=i*bw+1;"
      "    if(dh[i]>0){x.fillStyle=tot>=d.threshold?'#ef4444':'#f59e0b';const y=py(dh[i]);x.fillRect(bx,y,Math.max(2,bw-2),h-24-y);}"
      "    if(ah[i]>0){x.fillStyle='#3b82f6';const y2=py(tot),y1=py(dh[i]);x.fillRect(bx,y2,Math.max(2,bw-2),y1-y2);}"
      "  }"
      "  x.fillStyle=dark?'#a19e95':'#5f5d57';x.font='12px monospace';x.fillText('Threshold '+d.threshold,8,Math.max(14,ty-5));"
      "}"
      "function drawChannels(chs){"
      "  const c=document.getElementById('chCanvas'),x=c.getContext('2d'),w=c.width,h=c.height;"
      "  const dark=isDark();x.fillStyle=dark?'#111110':'#f7f6f2';x.fillRect(0,0,w,h);"
      "  let mx=1;chs.forEach(k=>mx=Math.max(mx,k.count));"
      "  const bw=w/13;"
      "  chs.forEach((k,i)=>{"
      "    const bh=(k.count/mx)*(h-46);const bx=i*bw+8;const rw=Math.max(12,bw-16);"
      "    x.fillStyle=k.count>=3?'#b91c1c':k.count>=1?'#15803d':(dark?'#2a2a26':'#e4e0d8');"
      "    x.fillRect(bx,h-26-Math.max(4,bh),rw,Math.max(4,bh));"
      "    x.fillStyle=dark?'#f2f0ea':'#161614';x.font='12px monospace';x.textAlign='center';"
      "    x.fillText('C'+k.ch,bx+rw/2,h-8);"
      "    if(k.count>0)x.fillText(String(k.count),bx+rw/2,h-32-bh);"
      "  });x.textAlign='left';"
      "}"
      "function poll(){"
      "  fetch('/api/rf_analytics').then(r=>r.json()).then(d=>{"
      "    guardOn=d.enabled;"
      "    const b=document.getElementById('jamBanner');"
      "    b.className='banner '+(d.jammingDetected?'status-alarm':d.enabled?'status-armed':'status-disarmed');"
      "    document.getElementById('jamTitle').textContent=d.jammingDetected?'JAMMING DETECTED':d.enabled?'RF Shield Active':'RF Shield Disabled';"
      "    document.getElementById('jamDesc').textContent=d.jammingReason||'Rolling 3s Deauth/Disassoc monitoring + 2.4 GHz blackout scan active.';"
      "    document.getElementById('jamToggleBtn').textContent=d.enabled?'Disable Guard':'Enable Guard';"
      "    document.getElementById('kDeauth').textContent=d.deauthWindow;"
      "    document.getElementById('kDisassoc').textContent=d.disassocWindow;"
      "    document.getElementById('kLife').textContent=d.lifetimeDeauth+d.lifetimeDisassoc;"
      "    document.getElementById('kRadar').textContent=(d.radarOnline?d.radarHz+' Hz':'OFFLINE');"
      "    document.getElementById('kRssi').textContent=(d.rssi?d.rssi+' dBm':'—')+' / Ch '+d.channel;"
      "    document.getElementById('kDisc').textContent=d.disconnects;"
      "    document.getElementById('kMac').textContent=d.hasAttacker?(d.attackerMac+' ('+d.attackerRssi+' dBm)'):'None detected';"
      "    document.getElementById('kBssid').textContent=d.routerBssid;"
      "    document.getElementById('thrLabel').textContent='THR: '+d.threshold+' / 3s';"
      "    drawTimeline(d);"
      "  }).catch(()=>{});"
      "}"
      "function toggleGuard(){fetch('/api/toggle_sensor?key=jamming&val='+(guardOn?'0':'1'),{method:'POST'}).then(()=>poll());}"
      "function runScan(){"
      "  const btn=document.getElementById('scanBtn');btn.disabled=true;btn.textContent='Scanning...';"
      "  fetch('/api/rf_scan').then(r=>r.json()).then(d=>{"
      "    drawChannels(d.channels||[]);"
      "    const rows=(d.aps||[]).map(a=>'<tr><td>'+a.ssid.replace(/</g,'&lt;')+'</td><td class=\"mono\">'+a.bssid+'</td><td>'+a.ch+'</td><td class=\"mono\">'+a.rssi+' dBm</td><td>'+a.auth+'</td></tr>').join('');"
      "    document.getElementById('apRows').innerHTML=rows||'<tr><td colspan=\"5\" class=\"muted\">0 APs found (possible broadband jammer!)</td></tr>';"
      "  }).finally(()=>{btn.disabled=false;btn.textContent='Scan 2.4 GHz Channels';});"
      "}"
      "poll();setInterval(poll,2000);drawChannels(Array.from({length:13},(_,i)=>({ch:i+1,count:0})));"
      "</script></div></body></html>");
}

// --- Offline /sounds Local Alarm Sound Studio Page ---
inline void handleSoundsPage() {
  if (!requireAuth()) return;
  server.setContentLength(CONTENT_LENGTH_UNKNOWN);
  server.send(200, "text/html", "");

  server.sendContent(
      "<!DOCTYPE html><html><head><meta charset='UTF-8'>"
      "<meta name='viewport' content='width=device-width,initial-scale=1'>"
      "<title>Local Alarm Sound Studio</title>"
      "<script>try{if(localStorage.getItem('brain_local_theme')==='dark')document.documentElement.dataset.theme='dark';}catch(e){}</script>"
      + getStyles() +
      "</head><body><div class='wrap'>");

  server.sendContent(
      "<header class='hdr'><div class='brand'><strong>" +
      T("Local Alarm Sound Studio", "Τοπικό Στούντιο Ήχων Σειρήνας") +
      "</strong><span class='sub'>" +
      T("Offline 0 dBFS IMA-ADPCM library · direct 115200 baud UART sync to Mouth", "Offline βιβλιοθήκη 0 dBFS · απευθείας συγχρονισμός με Mouth") +
      "</span></div><div class='hdr-actions'>"
      "<button class='icon-btn' onclick='toggleTheme()'>◐</button>"
      "<a class='btn btn-sm' href='/'>" + T("← Dashboard", "← Πίνακας") + "</a></div></header>");

  server.sendContent(
      "<div class='kpi-grid'>"
      "<div class='kpi'><div class='kpi-l'>Mouth BT Speaker</div><div class='kpi-v' id='sBt'>—</div></div>"
      "<div class='kpi'><div class='kpi-l'>Sync Status</div><div class='kpi-v' id='sSync'>—</div></div>"
      "<div class='kpi'><div class='kpi-l'>Active CRC32</div><div class='kpi-v mono' id='sCrc'>—</div></div>"
      "<div class='kpi'><div class='kpi-l'>Brain LittleFS</div><div class='kpi-v' id='sFs'>—</div></div>"
      "</div><div id='sndMsg' class='alert' style='display:none'></div>");

  server.sendContent(
      "<section class='panel'><div class='panel-hdr'><h3>" +
      T("Upload & Loudness-Master Custom Sound (Offline)", "Ανέβασμα & Ενίσχυση Προσαρμοσμένου Ήχου") +
      "</h3><span class='tag tag-red'>MAX LOUDNESS 100%</span></div><div class='panel-pad'>"
      "<div style='display:flex;gap:10px;flex-wrap:wrap;align-items:center'>"
      "<label class='btn btn-ink' style='cursor:pointer'>Choose Audio File<input id='fIn' type='file' accept='audio/*' style='display:none'></label>"
      "<span class='muted' id='fInfo'>MP3 / WAV / M4A / OGG · trimmed ≤30s · 22.05 kHz mono IMA-ADPCM</span></div>"
      "<div id='editor' style='display:none;margin-top:12px'>"
      "<canvas id='wf' width='800' height='88' class='chart-canvas'></canvas>"
      "<div class='kpi-grid' style='margin-top:10px'>"
      "<label class='kpi'><span class='kpi-l'>Start (<span id='tS'>0</span>s)</span><input id='rS' type='range' min='0' max='10' step='0.1' value='0' style='width:100%'></label>"
      "<label class='kpi'><span class='kpi-l'>End (<span id='tE'>10</span>s)</span><input id='rE' type='range' min='0.5' max='30' step='0.1' value='10' style='width:100%'></label>"
      "<label class='kpi'><span class='kpi-l'>Name</span><input id='sName' type='text' maxlength='48' class='input' placeholder='My Siren'></label>"
      "<div class='kpi'><div class='kpi-l'>Peak Boost</div><div class='kpi-v' id='pkInfo'>—</div></div></div>"
      "<div style='display:flex;gap:8px;margin-top:10px;flex-wrap:wrap'>"
      "<button class='btn' onclick='previewMaster()'>Preview Master</button>"
      "<button class='btn btn-green' id='upBtn' onclick='uploadMaster()'>Upload to Brain</button>"
      "</div></div></div></section>");

  server.sendContent(
      "<section class='panel'><div class='panel-hdr'><h3>" +
      T("Built-in & Custom Sirens", "Προεπιλεγμένες & Προσαρμοσμένες Σειρήνες") +
      "</h3><button class='btn btn-sm' onclick='testSpeaker()'>" +
      T("Test Active on Speaker (4s)", "Δοκιμή στο Ηχείο (4δ)") +
      "</button></div><div id='sndList'></div></section>");

  // Compact dependency-free IMA-ADPCM + CRC32 + SECA encoder/decoder in browser JS
  server.sendContent(
      "<script>"
      "const IDX=[-1,-1,-1,-1,2,4,6,8,-1,-1,-1,-1,2,4,6,8];"
      "const STP=[7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,337,371,408,449,494,544,598,658,724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,4026,4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767];"
      "const CT=new Uint32Array(256);for(let i=0;i<256;i++){let c=i;for(let k=0;k<8;k++)c=c&1?0xEDB88320^(c>>>1):c>>>1;CT[i]=c>>>0;}"
      "function crc32(u,s=0){let c=0xFFFFFFFF;for(let i=s;i<u.length;i++)c=CT[(c^u[i])&255]^(c>>>8);return(c^0xFFFFFFFF)>>>0;}"
      "function master(f){let sum=0;for(let i=0;i<f.length;i++)sum+=f[i];const m=sum/f.length;let pk=0;for(let i=0;i<f.length;i++)pk=Math.max(pk,Math.abs(f[i]-m));"
      "const o=new Int16Array(f.length);if(pk<1e-6)return{pcm:o,orig:0};const d=2.5,nm=Math.tanh(d),t=new Float32Array(f.length);let pp=0;"
      "for(let i=0;i<f.length;i++){const v=Math.tanh(((f[i]-m)/pk)*d)/nm;t[i]=v;pp=Math.max(pp,Math.abs(v));}"
      "const sc=(32767*0.989)/pp;for(let i=0;i<f.length;i++)o[i]=Math.max(-32768,Math.min(32767,Math.round(t[i]*sc)));return{pcm:o,orig:pk*100};}"
      "function encSeca(pcm,sr=22050){const n=pcm.length,pl=Math.ceil(n/2),o=new Uint8Array(16+pl);let pr=0,si=0,off=16;"
      "const en=s=>{const st=STP[si];let df=s-pr,nb=0;if(df<0){nb=8;df=-df;}let dl=st>>3;if(df>=st){nb|=4;df-=st;dl+=st;}if(df>=st>>1){nb|=2;df-=st>>1;dl+=st>>1;}if(df>=st>>2){nb|=1;dl+=st>>2;}pr=Math.max(-32768,Math.min(32767,pr+(nb&8?-dl:dl)));si=Math.max(0,Math.min(88,si+IDX[nb]));return nb&15;};"
      "for(let i=0;i<n;i+=2){const lo=en(pcm[i]),hi=i+1<n?en(pcm[i+1]):0;o[off++]=(hi<<4)|lo;}"
      "const v=new DataView(o.buffer);o[0]=83;o[1]=69;o[2]=67;o[3]=65;o[4]=1;o[5]=1;v.setUint16(6,sr,true);v.setUint32(8,n,true);v.setUint32(12,crc32(o,16),true);return o;}"
      "function decSeca(u){const v=new DataView(u.buffer,u.byteOffset,u.byteLength),sr=v.getUint16(6,true),n=v.getUint32(8,true),pcm=new Int16Array(n);let pr=0,si=0,k=0;"
      "const dc=nb=>{const st=STP[si];let dl=st>>3;if(nb&4)dl+=st;if(nb&2)dl+=st>>1;if(nb&1)dl+=st>>2;pr=Math.max(-32768,Math.min(32767,pr+(nb&8?-dl:dl)));si=Math.max(0,Math.min(88,si+IDX[nb&15]));return pr;};"
      "for(let i=16;i<u.length&&k<n;i++){pcm[k++]=dc(u[i]&15);if(k<n)pcm[k++]=dc((u[i]>>4)&15);}return{pcm,sr};}"
      "let srcBuf=null,curPcm=null,curSeca=null,aCtx=null,aSrc=null;"
      "function stopPlay(){if(aSrc){try{aSrc.stop();}catch(e){}aSrc=null;}if(aCtx){aCtx.close().catch(()=>{});aCtx=null;}}"
      "function playPcm(pcm,sr){stopPlay();aCtx=new AudioContext();const b=aCtx.createBuffer(1,pcm.length,sr),ch=b.getChannelData(0);for(let i=0;i<pcm.length;i++)ch[i]=pcm[i]/32768;aSrc=aCtx.createBufferSource();aSrc.buffer=b;const g=aCtx.createGain();g.gain.value=0.5;aSrc.connect(g);g.connect(aCtx.destination);aSrc.start();}"
      "function msg(t){const e=document.getElementById('sndMsg');e.textContent=t;e.style.display='block';setTimeout(()=>e.style.display='none',3500);}"
      "function toggleTheme(){const n=document.documentElement.dataset.theme==='dark'?'light':'dark';document.documentElement.dataset.theme=n;localStorage.setItem('brain_local_theme',n);drawWf();}"
      "function drawWf(){if(!srcBuf)return;const c=document.getElementById('wf'),x=c.getContext('2d'),w=c.width,h=c.height,dark=document.documentElement.dataset.theme==='dark';"
      "x.fillStyle=dark?'#111110':'#f7f6f2';x.fillRect(0,0,w,h);const s=+rS.value/srcBuf.duration,e=+rE.value/srcBuf.duration;"
      "x.fillStyle=dark?'rgba(34,197,94,0.14)':'rgba(21,128,61,0.12)';x.fillRect(s*w,0,(e-s)*w,h);"
      "const ch=srcBuf.getChannelData(0),bs=Math.max(1,Math.floor(ch.length/120));for(let i=0;i<120;i++){let m=0;for(let j=i*bs;j<Math.min(ch.length,(i+1)*bs);j++)m=Math.max(m,Math.abs(ch[j]));"
      "const bh=Math.max(2,m*(h-12)),inW=(i/120>=s&&i/120<=e);x.fillStyle=inW?(dark?'#22c55e':'#15803d'):(dark?'#3a3a35':'#d4cfc5');x.fillRect(i*(w/120)+1,(h-bh)/2,Math.max(2,w/120-2),bh);}}"
      "async function rebuild(){if(!srcBuf)return;const s=+rS.value,e=Math.min(srcBuf.duration,Math.max(s+0.2,+rE.value));tS.textContent=s.toFixed(1);tE.textContent=e.toFixed(1);drawWf();"
      "const off=new OfflineAudioContext(1,Math.ceil((e-s)*22050),22050),sn=off.createBufferSource();sn.buffer=srcBuf;sn.connect(off.destination);sn.start(0,s,e-s);"
      "const rnd=await off.startRendering(),res=master(rnd.getChannelData(0));curPcm=res.pcm;curSeca=encSeca(res.pcm,22050);"
      "pkInfo.textContent=res.orig.toFixed(0)+'% → 99% ('+(curSeca.length/1024).toFixed(0)+' KB)';}"
      "fIn.onchange=async ev=>{const f=ev.target.files[0];if(!f)return;const ctx=new AudioContext();srcBuf=await ctx.decodeAudioData(await f.arrayBuffer());ctx.close();"
      "rS.max=Math.max(0.5,srcBuf.duration-0.5);rE.max=Math.min(30,srcBuf.duration);rS.value=0;rE.value=Math.min(15,srcBuf.duration);sName.value=f.name.replace(/\\.[^.]+$/,'').slice(0,40);"
      "editor.style.display='block';await rebuild();};"
      "rS.oninput=()=>{if(+rE.value<=+rS.value+0.5)rE.value=Math.min(srcBuf.duration,+rS.value+1);if(+rE.value-+rS.value>30)rE.value=+rS.value+30;rebuild();};"
      "rE.oninput=()=>{if(+rE.value-+rS.value>30)rS.value=+rE.value-30;rebuild();};"
      "function previewMaster(){if(curPcm)playPcm(curPcm,22050);}"
      "function uploadMaster(){if(!curSeca)return;upBtn.disabled=true;upBtn.textContent='Uploading...';"
      "const fd=new FormData();fd.append('file',new Blob([curSeca],{type:'application/octet-stream'}),'alarm.seca');"
      "fetch('/api/local_sounds/upload?name='+encodeURIComponent(sName.value||'Custom Siren'),{method:'POST',body:fd}).then(r=>r.json()).then(d=>{"
      "if(d.ok){msg('Uploaded! '+((d.size||0)/1024).toFixed(1)+' KB CRC '+d.crc);editor.style.display='none';load();}else msg(d.error||'Upload failed');})"
      ".finally(()=>{upBtn.disabled=false;upBtn.textContent='Upload to Brain';});}"
      "function prev(id){fetch('/api/local_sounds/audio?id='+encodeURIComponent(id)).then(r=>r.arrayBuffer()).then(b=>{const d=decSeca(new Uint8Array(b));playPcm(d.pcm,d.sr);});}"
      "function sel(id){fetch('/api/local_sounds/select?id='+encodeURIComponent(id),{method:'POST'}).then(()=>{msg('Syncing sound to Mouth over 115200 UART...');load();});}"
      "function delS(id){if(!confirm('Delete this sound?'))return;fetch('/api/local_sounds/delete?id='+encodeURIComponent(id),{method:'POST'}).then(()=>load());}"
      "function testSpeaker(){fetch('/api/local_sounds/test',{method:'POST'}).then(()=>msg('4s full-volume speaker test sent!'));}"
      "function load(){fetch('/api/local_sounds').then(r=>r.json()).then(d=>{"
      "sBt.textContent=d.mouthBtConnected?'Connected':'Standby';"
      "sSync.textContent=d.syncStatus||'pending';"
      "sCrc.textContent=d.activeSoundCrc||'—';"
      "sFs.textContent=((d.fsUsed/1024).toFixed(0)+' / '+(d.fsTotal/1024).toFixed(0)+' KB');"
      "sndList.innerHTML=(d.sounds||[]).map(s=>{const act=s.id===d.activeSoundId;"
      "return '<div class=\"list-row '+(act?'list-row-act':'')+'\"><div><strong>'+s.name+'</strong> '+"
      "(act?'<span class=\"tag tag-green\">ACTIVE</span> ':'')+"
      "'<span class=\"tag\">'+(s.builtin?'DEFAULT':'CUSTOM')+'</span>'+"
      "'<div class=\"muted\" style=\"font-size:12px;margin-top:3px\">'+s.dur.toFixed(1)+'s · '+(s.size/1024).toFixed(1)+' KB · Peak '+Math.round(s.peak)+'% · CRC '+s.crc+'</div></div>'+"
      "'<div style=\"display:flex;gap:6px;flex-wrap:wrap\">'+"
      "'<button class=\"btn btn-sm\" onclick=\"prev(\\''+s.id+'\\')\">Preview</button>'+"
      "(act?'':'<button class=\"btn btn-sm btn-green\" onclick=\"sel(\\''+s.id+'\\')\">Set Active</button>')+"
      "(s.builtin?'':'<button class=\"btn btn-sm btn-red\" onclick=\"delS(\\''+s.id+'\\')\">Delete</button>')+"
      "'</div></div>';}).join('');});}"
      "load();setInterval(load,4000);"
      "</script></div></body></html>");
}
