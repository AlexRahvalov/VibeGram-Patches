package app.vibegram.patches.notifications

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.vibegram.patches.settings.vibeGramSettingsPatch
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import org.w3c.dom.Element

/**
 * Keeps Telegram background notifications active without Google FCM, upgrades newly
 * created non-muted message channels to IMPORTANCE_HIGH (sound, vibration, and heads-up
 * pop-up out of the box), registers a dedicated top-level "Notifications" category in
 * VibeGram Settings, and runs a post-login setup wizard for Android/HyperOS permissions.
 *
 * Verified against Telegram Android org.telegram.messenger 13.4.6 (build 74211):
 * - Lorg/telegram/messenger/a;->onCreate()V
 * - Lorg/telegram/tgnet/ConnectionsManager;->isPushConnectionEnabled()Z
 * - Lorg/telegram/ui/LaunchActivity;->onCreate(Landroid/os/Bundle;)V
 * - Lsm7;->e0(JJLjava/lang/String;[JILandroid/net/Uri;IZZZI)Ljava/lang/String;
 */
@Suppress("unused")
val backgroundNotificationsPatch = patch(
    name = "Background Notifications",
    description = "Enable background notifications without FCM, high-priority sound/vibration/pop-up channels, and a dedicated Notifications settings section.",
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

        val pushConnMatch = pushConnectionEnabledFingerprint.matchAll(1..1).single()
        pushConnMatch.method.addInstructions(
            0,
            """
                invoke-static {}, LVibeGramBackgroundNotifications;->isEnabled()Z
                move-result v0
                if-eqz v0, :vg_bg_conn_default
                const/4 v0, 0x1
                return v0
                :vg_bg_conn_default
            """
        )

        val launchMatch = bgNotifLaunchOnCreateFingerprint.matchAll(1..1).single()
        val setBgIndex = launchMatch.instructionMatches.first().index + 1
        launchMatch.method.addInstructions(
            setBgIndex,
            """
                invoke-static/range {p0 .. p0}, LVibeGramBackgroundNotifications;->maybePromptOnLaunch(Landroid/app/Activity;)V
            """
        )

        val channelCreateMatch = messageChannelCreateFingerprint.matchAll(1..1).single()
        val createInsnMatch = channelCreateMatch.instructionMatches.last()
        val createInsn = createInsnMatch.instruction as FiveRegisterInstruction
        val channelReg = createInsn.registerD
        channelCreateMatch.method.addInstructions(
            createInsnMatch.index,
            """
                invoke-static {v$channelReg}, LVibeGramBackgroundNotifications;->tuneChannelBeforeCreate(Landroid/app/NotificationChannel;)V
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
                val serviceName = "app.vibegram.extension.VibeGramKeepAliveService"
                val services = appEl.getElementsByTagName("service")
                var hasService = false
                for (i in 0 until services.length) {
                    val s = services.item(i) as? Element ?: continue
                    if (s.getAttribute("android:name") == serviceName) {
                        hasService = true
                        break
                    }
                }
                if (!hasService) {
                    val svc = doc.createElement("service")
                    svc.setAttribute("android:name", serviceName)
                    svc.setAttribute("android:exported", "false")
                    svc.setAttribute("android:foregroundServiceType", "specialUse")
                    val prop = doc.createElement("property")
                    prop.setAttribute("android:name", "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE")
                    prop.setAttribute(
                        "android:value",
                        "Background service for notifications and edit history capture"
                    )
                    svc.appendChild(prop)
                    appEl.appendChild(svc)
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

private val bgNotifLaunchOnCreateFingerprint = Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Landroid/view/Window;",
            name = "setBackgroundDrawable",
            parameters = listOf("Landroid/graphics/drawable/Drawable;"),
            returnType = "V"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lorg/telegram/ui/LaunchActivity;" &&
            method.name == "onCreate" &&
            method.parameterTypes.map { it.toString() } == listOf("Landroid/os/Bundle;") &&
            method.returnType == "V"
    }
)

private val messageChannelCreateFingerprint = Fingerprint(
    filters = listOf(
        string("create new channel "),
        methodCall(
            definingClass = "Landroid/app/NotificationManager;",
            name = "createNotificationChannel",
            parameters = listOf("Landroid/app/NotificationChannel;"),
            returnType = "V"
        )
    ),
    custom = { method, classDef ->
        classDef.type == "Lsm7;" &&
            method.name == "e0" &&
            method.returnType == "Ljava/lang/String;"
    }
)
