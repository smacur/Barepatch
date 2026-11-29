package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

internal object ChromeTabbedOnConfigChangedFingerprint : Fingerprint(
    definingClass = "Lorg/chromium/chrome/browser/ChromeTabbedActivity;",
    name = "P1",
    returnType = "V",
    parameters = listOf("Landroid/content/res/Configuration;"),
)

@Suppress("unused")
val autoFullscreenLandscapePatch = bytecodePatch(
    name = "Auto fullscreen on landscape",
    description = "Automatically enters fullscreen when rotating to landscape while a video is playing.",
    default = false,
) {
    execute {
        val activityClass = ChromeTabbedOnConfigChangedFingerprint.classDef

        val autoFsJs =
            "if(document.fullscreenElement)return null;" +
                "const v=bp.pick(document);" +
                "if(!v||v.paused||v.ended)return null;" +
                "bp.v=v;" +
                "bp.hideControls(v);" +
                "v.requestFullscreen({navigationUI:'hide'}).catch(()=>{});" +
                "return true;"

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
                sget-object v0, Lc81;->L:Ljava/util/WeakHashMap;
                invoke-virtual { v0, p0 }, Ljava/util/WeakHashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v0
                check-cast v0, Lc81;
                if-eqz v0, :check_tab
                iget-object v0, v0, Lc81;->t:Lv81;
                if-nez v0, :end_auto_fs
                :check_tab
                invoke-virtual { p0 }, Lorg/chromium/chrome/browser/ChromeTabbedActivity;->m2()Lorg/chromium/chrome/browser/tab/Tab;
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
                const/4 v2, 0x0
                const-string v3, "$autoFsJs"
                invoke-static { v3 }, Le81;->a(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v3
                const/4 v4, 0x1
                new-instance v5, Ly71;
                invoke-direct { v5 }, Ly71;-><init>()V
                invoke-static { v1, v2, v3, v4, v5 }, Lorg/chromium/chrome/browser/bare/player/BarePlayerBridge;->b(Lorg/chromium/content_public/browser/WebContents;ILjava/lang/String;ZLorg/chromium/base/Callback;)V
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
