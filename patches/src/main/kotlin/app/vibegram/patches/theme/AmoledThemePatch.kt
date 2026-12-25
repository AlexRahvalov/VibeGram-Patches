package app.vibegram.patches.theme

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch

/** Applies the verified core AMOLED palette through Telegram's DEX color resolver. */
@Suppress("unused")
val amoledThemePatch = patch(
    name = "AMOLED Theme",
    description = "Use a true-black base palette for Telegram's main surfaces.",
    default = false
) {
    compatibleWith(
        Compatibility(
            name = "Telegram Android",
            packageName = "org.telegram.messenger",
            targets = listOf(AppTarget(version = "13.4.6"))
        )
    )

    execute {
        val resolver = Fingerprint(
            filters = emptyList(),
            custom = { method, classDef ->
                classDef.type == "Lhjb;" &&
                    method.name == "w0" &&
                    method.parameterTypes.map { it.toString() } == listOf("I", "Ldjb;") &&
                    method.returnType == "I"
            }
        ).matchAll(1..1).single()

        resolver.method.addInstructions(
            0,
            """
                sget v0, Lhjb;->d6:I
                if-ne p0, v0, :vg_amoled_1
                const v0, -16777216
                return v0
                :vg_amoled_1
                sget v0, Lhjb;->a7:I
                if-ne p0, v0, :vg_amoled_2
                const v0, -16777216
                return v0
                :vg_amoled_2
                sget v0, Lhjb;->s8:I
                if-ne p0, v0, :vg_amoled_3
                const v0, -16777216
                return v0
                :vg_amoled_3
                sget v0, Lhjb;->v8:I
                if-ne p0, v0, :vg_amoled_4
                const v0, -1
                return v0
                :vg_amoled_4
                sget v0, Lhjb;->mi:I
                if-ne p0, v0, :vg_amoled_5
                const v0, -14671840
                return v0
                :vg_amoled_5
                sget v0, Lhjb;->i6:I
                if-ne p0, v0, :vg_amoled_end
                const v0, -13421773
                return v0
                :vg_amoled_end
            """
        )
    }
}
