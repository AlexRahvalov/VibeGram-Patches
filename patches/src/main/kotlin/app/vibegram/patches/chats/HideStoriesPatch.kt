package app.vibegram.patches.chats

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import app.vibegram.patches.settings.vibeGramSettingsPatch
import com.android.tools.smali.dexlib2.Opcode

/**
 * Hides the Stories shelf in Chats and story rings on avatars, controlled by
 * a live toggle under "Настройки VibeGram -> Чаты -> Истории" (default off).
 *
 * Verified against Telegram Android org.telegram.messenger 13.4.6 (build 74211):
 * - Lp1b;->H()Z (StoriesController.hasStories)
 * - Lp1b;->I()Z (StoriesController.hasSelfStories)
 * - Lp1b;->J(J)Z (StoriesController.hasStories(long dialogId))
 * - Lp1b;->K(J)Z (StoriesController.hasUnreadStories(long dialogId))
 */
@Suppress("unused")
val hideStoriesPatch = patch(
    name = "Hide Stories",
    description = "Optionally hide the Stories shelf and story rings on avatars via VibeGram Settings.",
    default = true
) {
    compatibleWith(
        Compatibility(
            name = "Telegram Android",
            packageName = "org.telegram.messenger",
            targets = listOf(AppTarget(version = "13.4.6"))
        )
    )

    dependsOn(vibeGramSettingsPatch)

    execute {
        val appCreateMatch = storiesAppOnCreateFingerprint.matchAll(1..1).single()
        val initIndex = appCreateMatch.instructionMatches.first().index + 1
        appCreateMatch.method.addInstructions(
            initIndex,
            """
                invoke-static {p0}, LVibeGramHideStories;->init(Landroid/content/Context;)V
            """
        )

        val hasStoriesMatch = hasStoriesFingerprint.matchAll(1..1).single()
        hasStoriesMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramHideStories;->isEnabled()Z
                move-result v0
                if-eqz v0, :vg_stories_has_default
                const/4 v0, 0x0
                return v0
                :vg_stories_has_default
            """
        )

        val hasSelfStoriesMatch = hasSelfStoriesFingerprint.matchAll(1..1).single()
        hasSelfStoriesMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramHideStories;->isEnabled()Z
                move-result v0
                if-eqz v0, :vg_stories_self_default
                const/4 v0, 0x0
                return v0
                :vg_stories_self_default
            """
        )

        val hasPeerStoriesMatch = hasPeerStoriesFingerprint.matchAll(1..1).single()
        hasPeerStoriesMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramHideStories;->isEnabled()Z
                move-result v0
                if-eqz v0, :vg_stories_peer_default
                const/4 v0, 0x0
                return v0
                :vg_stories_peer_default
            """
        )

        val hasUnreadStoriesMatch = hasUnreadStoriesFingerprint.matchAll(1..1).single()
        hasUnreadStoriesMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramHideStories;->isEnabled()Z
                move-result v0
                if-eqz v0, :vg_stories_unread_default
                const/4 v0, 0x0
                return v0
                :vg_stories_unread_default
            """
        )
    }
}

private val storiesAppOnCreateFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Landroid/app/Application;",
            name = "onCreate",
            parameters = emptyList(),
            returnType = "V"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lorg/telegram/messenger/a;" &&
            method.name == "onCreate" &&
            method.parameterTypes.isEmpty() &&
            method.returnType == "V"
    }
)

private val hasStoriesFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Lp1b;",
            name = "I",
            parameters = emptyList(),
            returnType = "Z"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lp1b;" &&
            method.name == "H" &&
            method.parameterTypes.isEmpty() &&
            method.returnType == "Z"
    }
)

private val hasSelfStoriesFingerprint = Fingerprint(
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET_OBJECT,
            definingClass = "Lorg/telegram/tgnet/tl/TL_stories\$PeerStories;",
            name = "stories",
            type = "Ljava/util/ArrayList;"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lp1b;" &&
            method.name == "I" &&
            method.parameterTypes.isEmpty() &&
            method.returnType == "Z"
    }
)

private val hasPeerStoriesFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Lp1b;",
            name = "L",
            parameters = listOf("J"),
            returnType = "Z"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lp1b;" &&
            method.name == "J" &&
            method.parameterTypes.size == 1 &&
            method.parameterTypes[0].toString() == "J" &&
            method.returnType == "Z"
    }
)

private val hasUnreadStoriesFingerprint = Fingerprint(
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET,
            definingClass = "Lorg/telegram/tgnet/tl/TL_stories\$PeerStories;",
            name = "max_read_id",
            type = "I"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lp1b;" &&
            method.name == "K" &&
            method.parameterTypes.size == 1 &&
            method.parameterTypes[0].toString() == "J" &&
            method.returnType == "Z"
    }
)
