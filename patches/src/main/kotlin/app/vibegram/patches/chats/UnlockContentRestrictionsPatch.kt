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
 * Unlocks copying, forwarding/saving, and screenshots in chats and channels
 * with content protection (noforwards / FLAG_SECURE), with live toggles under
 * "Настройки VibeGram -> Чаты -> Ограничения контента".
 *
 * Verified against Telegram Android org.telegram.messenger 13.4.6 (build 74211):
 * - Lx87;->E2(J)Z (MessagesController.isChatNoForwards(long))
 * - Lx87;->m2(Lorg/telegram/tgnet/TLRPC$Chat;)Z (MessagesController.isChatNoForwards(Chat))
 * - Lx87;->Q2(Lorg/telegram/tgnet/TLRPC$UserFull;)Z (MessagesController.isPeerNoForwards(UserFull))
 * - Lly3;->a()V (FlagSecureReason.attach)
 * - Lfyc;->c(Z)V (Window FLAG_SECURE controller)
 * - Luyb;->J0(Z)V (Media/caption viewer FLAG_SECURE & selectable text controller)
 */
@Suppress("unused")
val unlockContentRestrictionsPatch = patch(
    name = "Unlock Content Restrictions",
    description = "Allow copying, saving, and screenshots in protected chats and channels with live toggles in VibeGram Settings.",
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
        val appCreateMatch = restrictionsAppOnCreateFingerprint.matchAll(1..1).single()
        val initIndex = appCreateMatch.instructionMatches.first().index + 1
        appCreateMatch.method.addInstructions(
            initIndex,
            """
                invoke-static {p0}, LVibeGramContentRestrictions;->init(Landroid/content/Context;)V
            """
        )

        val isChatNoFwdLongMatch = isChatNoForwardsLongFingerprint.matchAll(1..1).single()
        isChatNoFwdLongMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramContentRestrictions;->isCopyForwardUnlocked()Z
                move-result v0
                if-eqz v0, :vg_nofwd_long_default
                const/4 v0, 0x0
                return v0
                :vg_nofwd_long_default
            """
        )

        val isChatNoFwdObjMatch = isChatNoForwardsChatFingerprint.matchAll(1..1).single()
        isChatNoFwdObjMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramContentRestrictions;->isCopyForwardUnlocked()Z
                move-result v0
                if-eqz v0, :vg_nofwd_chat_default
                const/4 v0, 0x0
                return v0
                :vg_nofwd_chat_default
            """
        )

        val isUserNoFwdMatch = isPeerNoForwardsUserFullFingerprint.matchAll(1..1).single()
        isUserNoFwdMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramContentRestrictions;->isCopyForwardUnlocked()Z
                move-result v0
                if-eqz v0, :vg_nofwd_user_default
                const/4 v0, 0x0
                return v0
                :vg_nofwd_user_default
            """
        )

        val flagSecureAttachMatch = flagSecureAttachFingerprint.matchAll(1..1).single()
        flagSecureAttachMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramContentRestrictions;->isScreenshotsUnlocked()Z
                move-result v0
                if-eqz v0, :vg_flag_secure_default
                return-void
                :vg_flag_secure_default
            """
        )

        val windowSecureMatch = windowFlagSecureFingerprint.matchAll(1..1).single()
        windowSecureMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramContentRestrictions;->isScreenshotsUnlocked()Z
                move-result v0
                if-eqz v0, :vg_fyc_secure_default
                const/4 p1, 0x0
                :vg_fyc_secure_default
            """
        )

        val viewerSecureMatch = viewerFlagSecureFingerprint.matchAll(1..1).single()
        viewerSecureMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramContentRestrictions;->isScreenshotsUnlocked()Z
                move-result v0
                if-eqz v0, :vg_uyb_secure_default
                const/4 p1, 0x0
                :vg_uyb_secure_default
            """
        )
    }
}

private val restrictionsAppOnCreateFingerprint = Fingerprint(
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

private val isChatNoForwardsLongFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Lx87;",
            name = "m2",
            parameters = listOf("Lorg/telegram/tgnet/TLRPC\$Chat;"),
            returnType = "Z"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lx87;" &&
            method.name == "E2" &&
            method.parameterTypes.size == 1 &&
            method.parameterTypes[0].toString() == "J" &&
            method.returnType == "Z"
    }
)

private val isChatNoForwardsChatFingerprint = Fingerprint(
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET_BOOLEAN,
            definingClass = "Lorg/telegram/tgnet/TLRPC\$Chat;",
            name = "noforwards",
            type = "Z"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lx87;" &&
            method.name == "m2" &&
            method.parameterTypes.size == 1 &&
            method.parameterTypes[0].toString() == "Lorg/telegram/tgnet/TLRPC\$Chat;" &&
            method.returnType == "Z"
    }
)

private val isPeerNoForwardsUserFullFingerprint = Fingerprint(
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET_BOOLEAN,
            definingClass = "Lorg/telegram/tgnet/TLRPC\$UserFull;",
            name = "noforwards_peer_enabled",
            type = "Z"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lx87;" &&
            method.name == "Q2" &&
            method.parameterTypes.size == 1 &&
            method.parameterTypes[0].toString() == "Lorg/telegram/tgnet/TLRPC\$UserFull;" &&
            method.returnType == "Z"
    }
)

private val flagSecureAttachFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Lly3;",
            name = "i",
            parameters = emptyList(),
            returnType = "V"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lly3;" &&
            method.name == "a" &&
            method.parameterTypes.isEmpty() &&
            method.returnType == "V"
    }
)

private val windowFlagSecureFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Landroid/view/Window;",
            name = "addFlags",
            parameters = listOf("I"),
            returnType = "V"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lfyc;" &&
            method.name == "c" &&
            method.parameterTypes.size == 1 &&
            method.parameterTypes[0].toString() == "Z" &&
            method.returnType == "V"
    }
)

private val viewerFlagSecureFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Landroid/widget/TextView;",
            name = "setTextIsSelectable",
            parameters = listOf("Z"),
            returnType = "V"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Luyb;" &&
            method.name == "J0" &&
            method.parameterTypes.size == 1 &&
            method.parameterTypes[0].toString() == "Z" &&
            method.returnType == "V"
    }
)
