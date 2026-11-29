package app.morphe.patches.barebrowser

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch

internal object PlayerSpeedsClinitFingerprint : Fingerprint(
    definingClass = "Lv81;",
    name = "<clinit>",
    returnType = "V",
    parameters = emptyList(),
)

@Suppress("unused")
val extraPlaybackSpeedsPatch = bytecodePatch(
    name = "Extra playback speeds",
    description = "Adds 2.5x and 3.5x-5.0x (in 0.5x steps) to Bare Browser fullscreen player speed menu.",
    default = false,
) {
    execute {
        PlayerSpeedsClinitFingerprint.method.addInstructions(
            0,
            """
                const/16 v0, 0xe
                new-array v0, v0, [D
                fill-array-data v0, :speed_array
                sput-object v0, Lv81;->Y0:[D
                return-void

                :speed_array
                .array-data 8
                    0x3fd0000000000000L
                    0x3fe0000000000000L
                    0x3fe8000000000000L
                    0x3ff0000000000000L
                    0x3ff4000000000000L
                    0x3ff8000000000000L
                    0x3ffc000000000000L
                    0x4000000000000000L
                    0x4004000000000000L
                    0x4008000000000000L
                    0x400c000000000000L
                    0x4010000000000000L
                    0x4012000000000000L
                    0x4014000000000000L
                .end array-data
            """.trimIndent(),
        )
    }
}
