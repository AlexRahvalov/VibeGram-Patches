package app.vibegram.patches.about

import app.morphe.patcher.patch.patch

/** Makes the empty About screen extension available in the patched app. */
@Suppress("unused")
val aboutScreenSkeletonPatch = patch(
    name = "About Screen Skeleton",
    description = "Adds the About screen with basic VibeGram project information.",
    default = false
) {
    extendWith("extensions/extension.mpe")
}
