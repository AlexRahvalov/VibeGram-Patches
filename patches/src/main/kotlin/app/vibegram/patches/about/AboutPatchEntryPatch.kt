package app.vibegram.patches.about

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch

/** Adds a native Telegram settings row with its own click listener. */
@Suppress("unused")
val aboutPatchEntryPatch = patch(
    name = "About Patch Entry",
    description = "Adds an About Patch row to Telegram settings.",
    default = false
) {
    dependsOn(aboutScreenSkeletonPatch)

    execute {
        val match = aboutSettingsRowsFingerprint.matchAll(1..1).single()
        val insertionIndex = match.instructionMatches.last().index + 1

        match.method.addInstructions(
            insertionIndex,
            """
                invoke-static {p0, p1}, LVibeGramAboutEntry;->append(Lorg/telegram/ui/ActionBar/e;Ljava/util/ArrayList;)V
            """
        )
    }
}

private val aboutSettingsRowsFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Lh3c;",
            name = "m",
            parameters = listOf("Landroid/view/View;"),
            returnType = "Lh3c;"
        ),
        methodCall(
            definingClass = "Ljava/util/ArrayList;",
            name = "add",
            parameters = listOf("Ljava/lang/Object;"),
            returnType = "Z",
            location = InstructionLocation.MatchAfterWithin(2)
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lh7a;" &&
            method.name == "b0" &&
            method.parameterTypes.map { it.toString() } == listOf("Ljava/util/ArrayList;") &&
            method.returnType == "V"
    }
)
