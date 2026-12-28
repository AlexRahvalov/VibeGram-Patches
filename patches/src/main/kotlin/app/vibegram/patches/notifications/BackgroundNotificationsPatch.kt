package app.vibegram.patches.notifications

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.newInstance
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.vibegram.patches.settings.vibeGramSettingsPatch
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import org.w3c.dom.Element

/**
 * Two-stage background notification delivery:
 * 1. Repairs Google Firebase Push (FCM) registration by supplying Telegram's official
 *    Google Play certificate SHA-1 in Firebase Installations' "X-Android-Cert" header (Lle4.c).
 * 2. If custom API credentials are used or Telegram's server/GMS turns down FCM registration
 *    (Lx87.l4 / Lts7.onComplete), automatically falls back to Telegram's native Keep-Alive
 *    NotificationsService promoted to a quiet Foreground Service + Background Connection,
 *    while respecting any manual user overrides in Telegram Settings.
 *
 * Verified against Telegram Android org.telegram.messenger 13.4.6 (build 74211).
 */
@Suppress("unused")
val backgroundNotificationsPatch = patch(
    name = "Background Notifications",
    description = "Repair Google Firebase push (FCM) registration and automatically fall back to Telegram's Keep-Alive service when using a custom API ID.",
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
        val appCreateMatch = bgNotifAppOnCreateFingerprint.matchAll(1..1).single()
        val initIndex = appCreateMatch.instructionMatches.first().index + 1
        appCreateMatch.method.addInstructions(
            initIndex,
            """
                invoke-static {p0}, LVibeGramBackgroundNotifications;->init(Landroid/content/Context;)V
            """
        )

        val certMatch = firebaseCertHeaderFingerprint.matchAll(1..1).single()
        val addPropMatch = certMatch.instructionMatches.last()
        val addPropInsn = addPropMatch.instruction as FiveRegisterInstruction
        val certReg = addPropInsn.registerE
        certMatch.method.addInstructions(
            addPropMatch.index,
            """
                invoke-static {v$certReg}, LVibeGramBackgroundNotifications;->resolveFirebaseCertHash(Ljava/lang/String;)Ljava/lang/String;
                move-result-object v$certReg
            """
        )

        val regSendMatch = registerDeviceSendFingerprint.matchAll(1..1).single()
        val sendCallMatch = regSendMatch.instructionMatches.last()
        val sendInsn = sendCallMatch.instruction as FiveRegisterInstruction
        val delegateReg = sendInsn.registerE
        regSendMatch.method.addInstructions(
            sendCallMatch.index,
            """
                invoke-static {v$delegateReg}, LVibeGramBackgroundNotifications;->wrapPushRegisterDelegate(Lorg/telegram/tgnet/RequestDelegate;)Lorg/telegram/tgnet/RequestDelegate;
                move-result-object v$delegateReg
            """
        )

        val fbFailMatch = firebaseCompleteFingerprint.matchAll(1..1).single()
        val failStrIndex = fbFailMatch.instructionMatches.first().index
        fbFailMatch.method.addInstructions(
            failStrIndex + 2,
            """
                invoke-static {}, LVibeGramBackgroundNotifications;->onFirebaseRegistrationFailed()V
            """
        )

        val startSvcMatch = startPushServiceFingerprint.matchAll(1..1).single()
        startSvcMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramBackgroundNotifications;->handleStartPushService()Z
                move-result v0
                if-eqz v0, :vg_stock_push_service
                return-void
                :vg_stock_push_service
            """
        )

        val pushConnMatch = pushConnectionEnabledFingerprint.matchAll(1..1).single()
        pushConnMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramBackgroundNotifications;->overridePushConnectionEnabled()I
                move-result v0
                if-ltz v0, :vg_stock_push_conn
                return v0
                :vg_stock_push_conn
            """
        )

        val svcStartMatch = notificationsServiceStartFingerprint.matchAll(1..1).single()
        svcStartMatch.method.addInstructions(
            0,
            """
                invoke-static {p0}, LVibeGramBackgroundNotifications;->onNotificationsServiceStart(Landroid/app/Service;)V
            """
        )

        val svcDestroyMatch = notificationsServiceDestroyFingerprint.matchAll(1..1).single()
        svcDestroyMatch.method.addInstructions(
            0,
            """
                invoke-static {p0}, LVibeGramBackgroundNotifications;->onNotificationsServiceDestroy(Landroid/app/Service;)V
            """
        )

        document("AndroidManifest.xml").use { doc ->
            val manifest = doc.documentElement
            val permissions = listOf(
                "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_SPECIAL_USE"
            )
            val existingPerms = doc.getElementsByTagName("uses-permission")
            val presentPerms = mutableSetOf<String>()
            for (i in 0 until existingPerms.length) {
                val node = existingPerms.item(i) as? Element ?: continue
                presentPerms.add(node.getAttribute("android:name"))
            }
            for (perm in permissions) {
                if (perm !in presentPerms) {
                    val el = doc.createElement("uses-permission")
                    el.setAttribute("android:name", perm)
                    manifest.appendChild(el)
                }
            }

            val apps = doc.getElementsByTagName("application")
            val appEl = if (apps.length > 0) apps.item(0) as? Element else null
            if (appEl != null) {
                val services = appEl.getElementsByTagName("service")
                for (i in 0 until services.length) {
                    val s = services.item(i) as? Element ?: continue
                    val name = s.getAttribute("android:name")
                    if (name == "org.telegram.messenger.NotificationsService" ||
                        name == ".NotificationsService"
                    ) {
                        s.setAttribute("android:stopWithTask", "false")
                        s.setAttribute("android:foregroundServiceType", "specialUse")
                        val props = s.getElementsByTagName("property")
                        var hasSubtype = false
                        for (p in 0 until props.length) {
                            val propEl = props.item(p) as? Element ?: continue
                            if (propEl.getAttribute("android:name") ==
                                "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                            ) {
                                hasSubtype = true
                                break
                            }
                        }
                        if (!hasSubtype) {
                            val prop = doc.createElement("property")
                            prop.setAttribute(
                                "android:name",
                                "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                            )
                            prop.setAttribute(
                                "android:value",
                                "Keep-alive background connection when Firebase push is unavailable"
                            )
                            s.appendChild(prop)
                        }
                    }
                }
            }
        }
    }
}

private val bgNotifAppOnCreateFingerprint = Fingerprint(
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

private val firebaseCertHeaderFingerprint = Fingerprint(
    filters = listOf(
        string("X-Android-Cert"),
        methodCall(
            definingClass = "Ljava/net/URLConnection;",
            name = "addRequestProperty",
            parameters = listOf("Ljava/lang/String;", "Ljava/lang/String;"),
            returnType = "V",
            location = InstructionLocation.MatchAfterImmediately()
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lle4;" &&
            method.name == "c" &&
            method.parameterTypes.map { it.toString() } == listOf("Ljava/net/URL;", "Ljava/lang/String;") &&
            method.returnType == "Ljava/net/HttpURLConnection;"
    }
)

private val registerDeviceSendFingerprint = Fingerprint(
    filters = listOf(
        newInstance("Lorg/telegram/tgnet/tl/TL_account\$registerDevice;"),
        methodCall(
            definingClass = "Lorg/telegram/tgnet/ConnectionsManager;",
            name = "sendRequest",
            parameters = listOf(
                "Lorg/telegram/tgnet/TLObject;",
                "Lorg/telegram/tgnet/RequestDelegate;"
            ),
            returnType = "I"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lx87;" &&
            method.name == "l4" &&
            method.parameterTypes.map { it.toString() } == listOf("I", "Ljava/lang/String;") &&
            method.returnType == "V"
    }
)

private val firebaseCompleteFingerprint = Fingerprint(
    filters = listOf(
        string("__FIREBASE_FAILED__")
    ),
    custom = { method, classDef ->
        classDef.type == "Lts7;" &&
            method.name == "onComplete" &&
            method.parameterTypes.map { it.toString() } == listOf("Lcom/google/android/gms/tasks/Task;") &&
            method.returnType == "V"
    }
)

private val startPushServiceFingerprint = Fingerprint(
    filters = listOf(
        string("pushService"),
        string("keepAliveService")
    ),
    custom = { method, classDef ->
        classDef.type == "Lorg/telegram/messenger/a;" &&
            method.name == "s" &&
            method.parameterTypes.isEmpty() &&
            method.returnType == "V"
    }
)

private val pushConnectionEnabledFingerprint = Fingerprint(
    filters = listOf(
        string("pushConnection"),
        string("backgroundConnection")
    ),
    custom = { method, classDef ->
        classDef.type == "Lorg/telegram/tgnet/ConnectionsManager;" &&
            method.name == "isPushConnectionEnabled" &&
            method.parameterTypes.isEmpty() &&
            method.returnType == "Z"
    }
)

private val notificationsServiceStartFingerprint = Fingerprint(
    custom = { method, classDef ->
        classDef.type == "Lorg/telegram/messenger/NotificationsService;" &&
            method.name == "onStartCommand" &&
            method.parameterTypes.map { it.toString() } == listOf("Landroid/content/Intent;", "I", "I") &&
            method.returnType == "I"
    }
)

private val notificationsServiceDestroyFingerprint = Fingerprint(
    filters = listOf(
        string("org.telegram.start")
    ),
    custom = { method, classDef ->
        classDef.type == "Lorg/telegram/messenger/NotificationsService;" &&
            method.name == "onDestroy" &&
            method.parameterTypes.isEmpty() &&
            method.returnType == "V"
    }
)
