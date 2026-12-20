package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal object ChromeTabbedOnConfigChangedFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/chrome/browser/ChromeTabbedActivity;",
    returnType = "V",
    parameters = listOf("Landroid/content/res/Configuration;"),
    strings = listOf("ChromeTabbedActivity.performOnConfigurationChanged"),
)

internal object BarePlayerBridgeOnResultFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/chrome/browser/bare/player/BarePlayerBridge;",
    name = "onResult",
    returnType = "V",
    parameters = listOf("Lorg/chromium/base/Callback;", "Ljava/lang/String;"),
)

@Suppress("unused")
val autoFullscreenLandscapePatch = bytecodePatch(
    name = "Auto fullscreen on landscape",
    description = "Automatically enters fullscreen when rotating to landscape while a video is playing.",
    default = false,
) {
    execute {
        val activityClass = ChromeTabbedOnConfigChangedFingerprint.classDef
        val bridgeClass = BarePlayerBridgeOnResultFingerprint.classDef
        val bridgeType = bridgeClass.type

        val probePlayingJs =
            "const vids=bp.all(document,[]);" +
                "let best=null,score=-1;" +
                "for(const v of vids){" +
                "if(v.paused||v.ended)continue;" +
                "const s=bp.area(v)+1;" +
                "if(s>score){score=s;best=v;}" +
                "}" +
                "if(!best)return null;" +
                "bp.v=best;" +
                "const i=bp.info(best);" +
                "i.k='video';i.playing=true;i.a=score;" +
                "return i;"

        bridgeClass.fields.add(
            ImmutableField(
                bridgeType,
                "autoFsCb",
                "Lorg/chromium/base/Callback;",
                AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                null,
                null,
                null,
            ).toMutable(),
        )
        bridgeClass.fields.add(
            ImmutableField(
                bridgeType,
                "autoFsWc",
                "Lorg/chromium/content_public/browser/WebContents;",
                AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                null,
                null,
                null,
            ).toMutable(),
        )

        val callbackHelperMethod = ImmutableMethod(
            bridgeType,
            "onAutoFsResult",
            listOf(
                ImmutableMethodParameter("Lorg/chromium/base/Callback;", null, "cb"),
                ImmutableMethodParameter("Ljava/lang/String;", null, "res"),
            ),
            "V",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
            null,
            null,
            ImmutableMethodImplementation(8, emptyList(), null, null),
        ).toMutable()

        callbackHelperMethod.addInstructions(
            0,
            """
                sget-object v0, $bridgeType->autoFsCb:Lorg/chromium/base/Callback;
                if-eqz v0, :end_cb
                if-ne p0, v0, :end_cb
                const/4 v1, 0x0
                sput-object v1, $bridgeType->autoFsCb:Lorg/chromium/base/Callback;
                sget-object v0, $bridgeType->autoFsWc:Lorg/chromium/content_public/browser/WebContents;
                sput-object v1, $bridgeType->autoFsWc:Lorg/chromium/content_public/browser/WebContents;
                if-eqz v0, :end_cb
                invoke-interface { v0 }, Lorg/chromium/content_public/browser/WebContents;->isDestroyed()Z
                move-result v1
                if-nez v1, :end_cb
                if-eqz p1, :end_cb
                const/4 v1, 0x1
                invoke-static { p1, v1 }, Lqc1;->b(Ljava/lang/String;Z)Lpc1;
                move-result-object v1
                if-eqz v1, :end_cb
                iget-object v2, v1, Lpc1;->b:Lorg/json/JSONObject;
                if-eqz v2, :end_cb
                const-string v3, "playing"
                invoke-virtual { v2, v3 }, Lorg/json/JSONObject;->optBoolean(Ljava/lang/String;)Z
                move-result v2
                if-eqz v2, :end_cb
                iget v1, v1, Lpc1;->a:I
                sget-object v2, Lsc1;->c:Ljava/lang/String;
                const/4 v3, 0x1
                new-instance v4, Lfc1;
                const/4 v5, 0x0
                invoke-direct { v4, v5 }, Lfc1;-><init>(B)V
                invoke-static { v0, v1, v2, v3, v4 }, $bridgeType->b(Lorg/chromium/content_public/browser/WebContents;ILjava/lang/String;ZLorg/chromium/base/Callback;)V
                :end_cb
                return-void
            """.trimIndent(),
        )

        bridgeClass.methods.add(callbackHelperMethod)

        BarePlayerBridgeOnResultFingerprint.method.addInstructions(
            0,
            """
                invoke-static { p0, p1 }, $bridgeType->onAutoFsResult(Lorg/chromium/base/Callback;Ljava/lang/String;)V
            """.trimIndent(),
        )

        val helperMethod = ImmutableMethod(
            activityClass.type,
            "autoFullscreenOnLandscape",
            listOf(ImmutableMethodParameter("Landroid/content/res/Configuration;", null, "config")),
            "V",
            AccessFlags.PRIVATE.value,
            null,
            null,
            ImmutableMethodImplementation(8, emptyList(), null, null),
        ).toMutable()

        helperMethod.addInstructions(
            0,
            """
                if-eqz p1, :end_auto_fs
                iget v0, p1, Landroid/content/res/Configuration;->orientation:I
                const/4 v1, 0x2
                if-ne v0, v1, :end_auto_fs
                invoke-virtual { p0 }, Landroid/app/Activity;->isInPictureInPictureMode()Z
                move-result v0
                if-nez v0, :end_auto_fs
                invoke-virtual { p0 }, Landroid/app/Activity;->isInMultiWindowMode()Z
                move-result v0
                if-nez v0, :end_auto_fs
                sget-object v0, Lqc1;->Q:Ljava/util/WeakHashMap;
                invoke-virtual { v0, p0 }, Ljava/util/WeakHashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v0
                check-cast v0, Lqc1;
                if-eqz v0, :check_tab
                iget-object v0, v0, Lqc1;->t:Lkd1;
                if-nez v0, :end_auto_fs
                :check_tab
                invoke-virtual { p0 }, Lorg/chromium/chrome/browser/ChromeTabbedActivity;->o2()Lorg/chromium/chrome/browser/tab/Tab;
                move-result-object v0
                if-eqz v0, :end_auto_fs
                invoke-interface { v0 }, Lorg/chromium/chrome/browser/tab/Tab;->isDestroyed()Z
                move-result v1
                if-nez v1, :end_auto_fs
                invoke-interface { v0 }, Lorg/chromium/chrome/browser/tab/Tab;->getWebContents()Lorg/chromium/content_public/browser/WebContents;
                move-result-object v1
                if-eqz v1, :end_auto_fs
                invoke-interface { v1 }, Lorg/chromium/content_public/browser/WebContents;->isDestroyed()Z
                move-result v0
                if-nez v0, :end_auto_fs
                new-instance v2, Lfc1;
                const/4 v3, 0x0
                invoke-direct { v2, v3 }, Lfc1;-><init>(B)V
                sput-object v2, $bridgeType->autoFsCb:Lorg/chromium/base/Callback;
                sput-object v1, $bridgeType->autoFsWc:Lorg/chromium/content_public/browser/WebContents;
                const-string v3, "$probePlayingJs"
                invoke-static { v3 }, Lsc1;->a(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v3
                invoke-static { v1, v3, v2 }, $bridgeType->a(Lorg/chromium/content_public/browser/WebContents;Ljava/lang/String;Lorg/chromium/base/Callback;)V
                :end_auto_fs
                return-void
            """.trimIndent(),
        )

        activityClass.methods.add(helperMethod)

        ChromeTabbedOnConfigChangedFingerprint.method.addInstructions(
            0,
            """
                invoke-direct { p0, p1 }, Lorg/chromium/chrome/browser/ChromeTabbedActivity;->autoFullscreenOnLandscape(Landroid/content/res/Configuration;)V
            """.trimIndent(),
        )
    }
}
