package com.nuvio.tv.core.server

import android.content.Context
import android.content.res.Configuration
import com.nuvio.tv.R
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale

/** The phone pages with one part each: a photo for a profile, and words for the search. */
internal object PhonePages {

    fun photo(raw: Context, word: String): String {
        val context = raw.inAppLanguage()
        return page(
            context, word, R.string.profile_photo_title,
            style = """
#frame{position:relative;width:min(80vw,320px);aspect-ratio:1;margin:0 auto;border-radius:50%;overflow:hidden;background:#141414;touch-action:none}
#frame canvas{width:100%;height:100%;display:block}
input[type=range]{width:100%;margin:20px 0 4px;accent-color:#fff}
input[type=file]{position:absolute;opacity:0;width:1px;height:1px}
""",
            body = """
<div id="edit" class="hidden"><div id="frame"><canvas id="view" width="400" height="400"></canvas></div>
<label for="zoom">${context.html(R.string.profile_photo_web_zoom)}</label><input id="zoom" type="range" min="1" max="4" step="0.01" value="1"></div>
<input id="file" type="file" accept="image/*">
<button id="send" class="hidden">${context.html(R.string.profile_photo_web_send)}</button>
<button id="pick">${context.html(R.string.profile_photo_web_pick)}</button>
<div class="note">${context.html(R.string.profile_photo_stays)}</div>
""",
            script = PHOTO_SCRIPT,
            texts = mapOf(
                "sent" to context.getString(R.string.profile_photo_web_sent),
                "bad" to context.getString(R.string.profile_photo_web_bad),
                "other" to context.getString(R.string.profile_photo_web_other)
            )
        )
    }

    fun search(raw: Context, word: String, typed: String): String {
        val context = raw.inAppLanguage()
        return page(
            context, word, R.string.search_from_phone, style = "",
            body = """
<label for="words">${context.html(R.string.search_phone_field)}</label>
<input id="words" type="search" maxlength="$MAX_SEARCH" autocomplete="off" autofocus value="${escape(typed)}">
<button id="clear">${context.html(R.string.search_phone_clear)}</button>
""",
            script = SEARCH_SCRIPT, texts = emptyMap()
        )
    }

    const val MAX_SEARCH = 200

    private fun page(
        context: Context, word: String, title: Int, style: String, body: String, script: String, texts: Map<String, String>
    ): String {
        val rtl = context.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        val data = buildJsonObject {
            put("word", word)
            put("lost", context.getString(R.string.phone_page_lost))
            texts.forEach { (name, text) -> put(name, text) }
        }.toString().replace("<", "\\u003c")
        return """<!DOCTYPE html>
<html lang="${escape(context.resources.configuration.locales[0].language)}" dir="${if (rtl) "rtl" else "ltr"}"><head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${context.html(title)}</title>
<style>
*{box-sizing:border-box;margin:0;padding:0;-webkit-tap-highlight-color:transparent}
body{font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;background:#000;color:#fff;display:flex;justify-content:center;min-height:100vh;padding:16px}
main{max-width:460px;width:100%}
header{text-align:center;padding:16px 0 20px}header img{height:40px}
h1{font-size:22px;font-weight:600;text-align:center;margin-bottom:20px}
label{display:block;font-size:14px;color:rgba(255,255,255,.65);margin:14px 0 8px}
input[type=search]{width:100%;padding:14px 18px;border-radius:12px;border:1px solid rgba(255,255,255,.25);background:#111;color:#fff;font:inherit;font-size:18px}
button{width:100%;margin-top:14px;padding:15px;border-radius:12px;border:0;background:#fff;color:#000;font:inherit;font-size:16px;font-weight:600}
button.second{background:#222;color:#fff}
button:disabled{opacity:.5}
.note{font-size:13px;color:rgba(255,255,255,.55);margin-top:16px;text-align:center}
.msg{font-size:15px;margin-top:14px;min-height:22px;text-align:center}
.hidden{display:none}
$style</style></head><body><main>
<header><img src="/logo.png?t=$word" alt="${context.html(R.string.app_name)}"></header><h1>${context.html(title)}</h1>
$body<div class="msg" id="msg" role="status"></div></main>
<script>
const T=$data,el=i=>document.getElementById(i),say=t=>{el('msg').textContent=t};
const post=body=>fetch('/send',{method:'POST',headers:{'${PhonePageServer.WORD_HEADER}':T.word},body});
$script</script></body></html>"""
    }

    private const val PHOTO_SCRIPT = """
const view=el('view'),c=view.getContext('2d');let img=null,x=0,y=0,z=1;const S=400;
function draw(){const k=Math.max(S/img.width,S/img.height)*z,w=img.width*k,h=img.height*k;
x=Math.min(0,Math.max(S-w,x));y=Math.min(0,Math.max(S-h,y));
c.fillStyle='#000';c.fillRect(0,0,S,S);c.imageSmoothingQuality='high';c.drawImage(img,x,y,w,h)}
function zoom(n){n=Math.min(4,Math.max(1,n));const f=n/z;x=S/2-(S/2-x)*f;y=S/2-(S/2-y)*f;z=n;el('zoom').value=n;draw()}
el('pick').onclick=()=>el('file').click();
el('file').onchange=()=>{const f=el('file').files[0];if(!f)return;const u=URL.createObjectURL(f),i=new Image();
i.onload=()=>{img=i;z=1;el('zoom').value=1;const k=Math.max(S/i.width,S/i.height);x=(S-i.width*k)/2;y=(S-i.height*k)/2;draw();
el('edit').className='';el('send').className='';el('pick').className='second';el('pick').textContent=T.other;say('');URL.revokeObjectURL(u)};
i.onerror=()=>{say(T.bad);URL.revokeObjectURL(u)};i.src=u;el('file').value=''};
el('zoom').oninput=e=>zoom(+e.target.value);
const p=new Map();let far=0;const r=()=>S/view.clientWidth;
view.onpointerdown=e=>{view.setPointerCapture(e.pointerId);p.set(e.pointerId,[e.clientX,e.clientY]);far=0};
view.onpointermove=e=>{const o=p.get(e.pointerId);if(!o||!img)return;const n=[e.clientX,e.clientY];p.set(e.pointerId,n);
if(p.size===1){x+=(n[0]-o[0])*r();y+=(n[1]-o[1])*r();draw()}
else{const [a,b]=[...p.values()],d=Math.hypot(a[0]-b[0],a[1]-b[1]);if(far)zoom(z*d/far);far=d}};
view.onpointerup=view.onpointercancel=e=>{p.delete(e.pointerId);far=0};
el('send').onclick=()=>{if(!img)return;el('send').disabled=true;view.toBlob(async b=>{
try{const a=await post(b);say(a.ok?T.sent:T.bad)}catch(e){say(T.lost)}el('send').disabled=false},'image/jpeg',.88)};
"""

    private const val SEARCH_SCRIPT = """
const w=el('words');let busy=false,last=w.value;
async function go(){if(busy||w.value===last)return;busy=true;const v=w.value;
try{const a=await post(v);if(!a.ok)throw 0;last=v;say('')}catch(e){last=v;say(T.lost)}busy=false;go()}
w.oninput=go;w.onkeydown=e=>{if(e.key==='Enter')w.blur()};
el('clear').onclick=()=>{w.value='';w.focus();go()};
"""

    private fun Context.html(id: Int): String = escape(getString(id))

    private fun escape(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun Context.inAppLanguage(): Context {
        val tag = getSharedPreferences("app_locale", Context.MODE_PRIVATE).getString("locale_tag", null)
        if (tag.isNullOrEmpty()) return this
        val config = Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return createConfigurationContext(config)
    }
}
