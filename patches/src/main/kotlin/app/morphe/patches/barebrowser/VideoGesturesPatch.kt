package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch

private const val VIDEO_GESTURES_JS =
    "(function(){if(!/^https?:/.test(location.href)||window.__bm)return;window.__bm=1;var E=0.18,H=220,v=null,sx=0,sy=0,st=0,sk=0,sp=0,tm=0,pr=1," +
    "h=document.createElement('div');Object.assign(h.style,{position:'fixed',top:'12%',left:'50%'," +
    "transform:'translateX(-50%)',padding:'8px 16px',borderRadius:'20px',background:'rgba(0,0,0,0.75)'," +
    "color:'#fff',fontSize:'15px',fontWeight:'600',fontFamily:'sans-serif',zIndex:'2147483647'," +
    "pointerEvents:'none',display:'none'});" +
    "function sh(t){var p=document.fullscreenElement||document.body;if(h.parentNode!==p)p.appendChild(h);" +
    "h.textContent=t;h.style.display='block'}" +
    "function hd(){h.style.display='none'}" +
    "function f(s){if(!isFinite(s))return'0:00';s=Math.max(0,Math.floor(s));var hr=Math.floor(s/3600)," +
    "m=Math.floor((s%3600)/60),sc=('0'+(s%60)).slice(-2);return hr?hr+':'+('0'+m).slice(-2)+':'+sc:m+':'+sc}" +
    "function fv(x,y){var vs=document.querySelectorAll('video');for(var i=0;i<vs.length;i++){" +
    "var r=vs[i].getBoundingClientRect();if(r.width>50&&r.height>50&&x>=r.left&&x<=r.right&&y>=r.top&&y<=r.bottom)" +
    "return vs[i]}return null}" +
    "document.addEventListener('touchstart',function(e){if(e.touches.length!==1)return;var t=e.touches[0];" +
    "v=fv(t.clientX,t.clientY);if(!v||!v.duration)return;var r=v.getBoundingClientRect();sx=t.clientX;sy=t.clientY;" +
    "st=v.currentTime;sk=0;sp=0;var rx=(t.clientX-r.left)/r.width;if(rx<=E||rx>=1-E){tm=setTimeout(function(){" +
    "sp=1;pr=v.playbackRate||1;v.playbackRate=2;sh('2x >>')},H)}},{capture:true,passive:true});" +
    "document.addEventListener('touchmove',function(e){if(!v||e.touches.length!==1||sp||!v.duration)return;" +
    "var t=e.touches[0],dx=t.clientX-sx,dy=t.clientY-sy;if(!sk&&Math.abs(dx)>15&&Math.abs(dx)>Math.abs(dy)*1.2){" +
    "clearTimeout(tm);sk=1}if(sk){e.preventDefault();var r=v.getBoundingClientRect()," +
    "tg=Math.min(v.duration,Math.max(0,st+(dx/r.width)*v.duration));v.currentTime=tg;" +
    "sh(f(tg)+' / '+f(v.duration))}},{capture:true,passive:false});" +
    "function en(){clearTimeout(tm);if(v&&sp){v.playbackRate=pr;sp=0}sk=0;v=null;hd()}" +
    "document.addEventListener('touchend',en,true);document.addEventListener('touchcancel',en,true)})();"

internal object AttachObserverFingerprint : Fingerprint(
    definingClass = "Lg7i;",
    name = "c",
    returnType = "V",
    parameters = listOf("Lorg/chromium/content_public/browser/WebContents;"),
)

internal object DidFinishLoadFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/content/browser/webcontents/WebContentsObserverProxy;",
    name = "didFinishLoadInPrimaryMainFrame",
    returnType = "V",
    parameters = listOf(
        "Lorg/chromium/content_public/browser/Page;",
        "I",
        "I",
        "Lorg/chromium/url/GURL;",
        "Z",
        "I",
    ),
)

@Suppress("unused")
val videoGesturesPatch = bytecodePatch(
    name = "Better video gestures",
    description = "Adds responsive full-video fast seek and 2x speed on edge hold.",
    default = false,
) {
    execute {
        val attachMethod = AttachObserverFingerprint.method
        val attachIndex = attachMethod.implementation!!.instructions.size - 1
        attachMethod.addInstructions(
            attachIndex,
            """
                iget-object p1, p0, Lg7i;->q:Lorg/chromium/content_public/browser/WebContents;
                if-eqz p1, :skip_set_wc
                check-cast p1, Lorg/chromium/content/browser/webcontents/WebContentsImpl;
                iget-object p0, p1, Lorg/chromium/content/browser/webcontents/WebContentsImpl;->t:Lorg/chromium/content/browser/webcontents/WebContentsObserverProxy;
                if-eqz p0, :skip_set_wc
                iput-object p1, p0, Lg7i;->q:Lorg/chromium/content_public/browser/WebContents;
                :skip_set_wc
                return-void
            """.trimIndent(),
        )

        val loadMethod = DidFinishLoadFingerprint.method
        val loadIndex = loadMethod.implementation!!.instructions.size - 1
        loadMethod.addInstructions(
            loadIndex,
            """
                iget-object p1, p0, Lg7i;->q:Lorg/chromium/content_public/browser/WebContents;
                if-eqz p1, :skip_video_js
                const-string p4, "$VIDEO_GESTURES_JS"
                invoke-interface { p1, p4 }, Lorg/chromium/content_public/browser/WebContents;->H(Ljava/lang/String;)V
                :skip_video_js
                return-void
            """.trimIndent(),
        )
    }
}
