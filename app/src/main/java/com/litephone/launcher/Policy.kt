package com.litephone.launcher

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import java.text.DateFormat
import java.util.Date

/** Decides which apps may open. */
object Policy {

    // The apps you asked for. Phone/Messages/Camera are looked up on the device;
    // these are the Samsung (then Google) package names used as a fallback.
    val PHONE = listOf("com.samsung.android.dialer", "com.google.android.dialer")
    val MESSAGES = listOf("com.samsung.android.messaging", "com.google.android.apps.messaging")
    private val CAMERA = listOf("com.sec.android.app.camera", "com.google.android.GoogleCamera")
    private val NAMED_APPS = listOf(
        "com.spotify.music",               // Spotify
        "com.audible.application",         // Audible
        "com.anthropic.claude",            // Claude
        "com.openai.chatgpt",              // ChatGPT
        "com.microsoft.office.outlook",    // Outlook
        "com.instructure.candroid",        // Canvas Student
        "com.duosecurity.duomobile",       // Duo Mobile
        "com.google.android.gm",           // Gmail
        "com.mainichinote.app",            // 毎日ノート (personal Japanese notebook)
        "org.scholarsgarden.game",         // The Scholar's Garden (personal game)
        "com.amazon.kindle",               // Kindle
    )

    /**
     * Parts of Android that must never be blocked: the status bar and notification
     * shade, calls and emergency screens, permission pop-ups, share sheet, photo
     * and file pickers, Google sign-in, fingerprint prompts, contacts (part of the
     * phone app) and the clock (so alarms can always be turned off).
     */
    private val ALWAYS_ALLOWED = setOf(
        "android",
        "com.google.android.apps.walletnfcrefapp",  // Google Wallet: tap to pay must always work
        "com.android.vpndialogs",                   // "Allow VPN connection?" (Tailscale)
        "com.android.systemui",
        "com.android.intentresolver",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.credentialmanager",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.samsung.android.app.telephonyui",
        "com.android.stk",
        "com.android.emergency",
        "com.samsung.android.emergency",
        "com.android.cellbroadcastreceiver",
        "com.google.android.cellbroadcastreceiver",
        "com.samsung.android.biometrics.app.setting",
        "com.samsung.android.app.routines",             // Modes and Routines (Work, Sleep, Driving...)
        "com.samsung.android.samsungpass",              // Samsung Pass (autofill and passkeys)
        "com.samsung.android.samsungpassautofill",
        "com.samsung.android.authfw",
        "com.google.android.gms",
        "com.android.providers.media.module",
        "com.google.android.providers.media.module",
        "com.android.photopicker",
        "com.google.android.photopicker",
        "com.android.documentsui",
        "com.google.android.documentsui",
        "com.samsung.android.app.sharelive",
        "com.android.contacts",
        "com.samsung.android.app.contacts",
        "com.google.android.contacts",
        "com.sec.android.app.clockpackage",
        "com.google.android.deskclock",
    )

    const val SETTINGS = "com.android.settings"

    val FILES_APPS = listOf(
        "com.microsoft.office.officehubrow",            // Microsoft 365
        "com.microsoft.office.word",
        "com.microsoft.office.excel",
        "com.microsoft.office.powerpoint",
        "com.microsoft.office.onenote",
        "com.microsoft.skydrive",                       // OneDrive
        "com.google.android.apps.docs",                 // Google Drive
        "com.google.android.apps.docs.editors.docs",
        "com.google.android.apps.docs.editors.sheets",
        "com.google.android.apps.docs.editors.slides",
        "com.adobe.reader",                             // Adobe Acrobat
    )
    val EVERYDAY_APPS = listOf(
        "com.life360.android.safetymapd",               // Life360
        "com.samsung.android.calendar",
        "com.google.android.calendar",
        "com.samsung.android.app.notes",
        "com.sec.android.app.popupcalculator",
        "com.sec.android.gallery3d",
        "com.sec.android.app.myfiles",
        "com.sec.android.app.clockpackage",
        "com.google.android.apps.maps",
        "com.google.android.apps.walletnfcrefapp",      // Google Wallet
    )

    val BANKING_APPS = listOf(
        "com.chase.sig.android",                        // Chase
        "com.infonow.bofa",                             // Bank of America
        "com.wf.wellsfargomobile",                      // Wells Fargo
        "com.konylabs.capitalone",                      // Capital One
        "com.citi.citimobile",                          // Citi
        "com.usbank.mobilebanking",                     // U.S. Bank
        "com.pnc.ecommerce.mobile",                     // PNC
        "com.truist.mobile",                            // Truist
        "com.discoverfinancial.mobile",                 // Discover
        "com.americanexpress.android.acctsvcs.us",      // American Express
        "com.ally.MobileBanking",                       // Ally
        "com.sofi.mobile",                              // SoFi
        "com.onedebit.chime",                           // Chime
        "com.navyfederal.android",                      // Navy Federal
        "com.usaa.mobile.android.usaa",                 // USAA
        "com.tdbank",                                   // TD Bank
        "com.citizensbank.androidapp",                  // Citizens
        "com.clairmail.fth",                            // Fifth Third
        "com.regions.mobbanking",                       // Regions
        "com.key.android",                              // KeyBank
        "com.huntington.m",                             // Huntington
        "com.venmo",                                    // Venmo
        "com.paypal.android.p2pmobile",                 // PayPal
        "com.squareup.cash",                            // Cash App
        "com.zellepay.zelle",                           // Zelle
        "com.syf.synchronybank",                        // Synchrony Bank
        "com.syf.mysynchrony",                          // MySynchrony (store cards)
        "com.ifactorinc.android.avista",                // Avista Utilities
        "com.creditkarma.mobile",                       // Credit Karma
        "com.truebill",                                 // Rocket Money
        "com.fidelity.android",                         // Fidelity
        "com.schwab.mobile",                            // Charles Schwab
        "com.vanguard",                                 // Vanguard
    )
    val FOOD_APPS = listOf(
        "com.punchh.mod",                               // MOD Pizza
        "com.dutchbros.loyalty",                        // Dutch Bros
        "com.dd.doordash",                              // DoorDash
        "com.ubercab.eats",                             // Uber Eats
        "com.grubhub.android",                          // Grubhub
        "com.instacart.client",                         // Instacart
        "com.starbucks.mobilecard",                     // Starbucks
        "com.chickfila.cfaflagship",                    // Chick-fil-A
        "com.mcdonalds.app",                            // McDonald's
        "com.chipotle.ordering",                        // Chipotle
        "com.dominospizza",                             // Domino's
        "com.yum.pizzahut",                             // Pizza Hut
        "com.papajohns.android",                        // Papa John's
        "com.tacobell.ordering",                        // Taco Bell
        "com.panera.bread",                             // Panera
        "com.dunkinbrands.otgo",                        // Dunkin'
        "com.subway.mobile.subwayapp03",                // Subway
        "com.wendys.nutritiontool",                     // Wendy's
        "com.emn8.mobilem8.nativeapp.bk",               // Burger King
        "com.kroger.mobile",                            // Kroger
        "com.publix.main",                              // Publix
        "com.safeway.client.android.safeway",           // Safeway
    )
    val SHOPPING_APPS = listOf(
        "com.amazon.mShop.android.shopping",            // Amazon
        "com.walmart.android",                          // Walmart
        "com.target.ui",                                // Target
        "com.costco.app.android",                       // Costco
        "com.rfi.sams.android",                         // Sam's Club
        "com.ebay.mobile",                              // eBay
        "com.etsy.android",                             // Etsy
        "com.bestbuy.android",                          // Best Buy
        "com.thehomedepot",                             // Home Depot
        "com.lowes.android",                            // Lowe's
        "com.ingka.ikea.app",                           // IKEA
        "com.kohls.mcommerce.opal",                     // Kohl's
        "com.nike.omega",                               // Nike
        "com.cvs.launchers.cvs",                        // CVS
        "com.usablenet.mobile.walgreen",                // Walgreens
        "com.shopify.arrive",                           // Shop (package tracking)
    )

    // ---- Home screen categories ------------------------------------------------

    const val OTHER = "Other"

    /** Default category order on the home screen. */
    val CATEGORY_NAMES = listOf(
        "Phone & Messages", "My Apps", "School", "Notes & Tasks", "Sign-in & Security", "AI", "Music & Books", "Camera & Photos",
        "Banking & Money", "Food", "Shopping", "Everyday", OTHER,
    )

    /** Where each known app goes. The first category listed for an app wins. */
    private val BUILTIN_CATEGORY: Map<String, String> by lazy {
        val m = LinkedHashMap<String, String>()
        fun put(cat: String, pkgs: List<String>) = pkgs.forEach { m.putIfAbsent(it, cat) }
        put("Phone & Messages", PHONE + MESSAGES + VOICEMAIL_APPS + listOf(
            "com.microsoft.office.outlook", "com.google.android.gm",
            "com.samsung.android.app.contacts", "com.google.android.contacts", "com.android.contacts",
        ))
        put("AI", listOf("com.anthropic.claude", "com.anthropic.aibo", "com.openai.chatgpt"))
        put("Music & Books", listOf("com.spotify.music", "com.audible.application", "com.amazon.kindle", WebRules.YOUTUBE_APP))
        put("Camera & Photos", CAMERA + listOf("com.sec.android.gallery3d", "com.google.android.apps.photos"))
        put("My Apps", MY_APPS)
        put("Sign-in & Security", AUTHENTICATOR_APPS + PASSWORD_MANAGERS)
        put("Notes & Tasks", NOTES_APPS)
        put("School", listOf(
            "com.instructure.candroid", "com.microsoft.teams", "us.zoom.videomeetings",
            "com.google.android.apps.classroom", "com.quizlet.quizletandroid", ZOTERO, "com.mainichinote.app",
        ) + FILES_APPS)
        put("Banking & Money", BANKING_APPS + listOf("com.samsung.android.spay", "com.google.android.apps.walletnfcrefapp"))
        put("Food", FOOD_APPS)
        put("Shopping", SHOPPING_APPS)
        put("Everyday", EVERYDAY_APPS + Weather.WEATHER_APPS + listOf(MYCHART, SETTINGS, WebPass.PLAY_STORE, "com.ubercab", "me.lyft.android"))
        m
    }

    fun categoryOf(ctx: Context, app: AppEntry): String {
        Prefs.categoryOverride(ctx, app.pkg)?.let { return it }
        BUILTIN_CATEGORY[app.pkg]?.let { return it }
        val dialer = try {
            ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        } catch (e: Exception) {
            null
        }
        if (app.pkg == dialer) return "Phone & Messages"
        if (looksLikeBanking(app)) return "Banking & Money"
        return OTHER
    }

    /** Category by package alone (the user's choice, else the built-in one). */
    fun categoryOfPackage(ctx: Context, pkg: String): String? =
        Prefs.categoryOverride(ctx, pkg) ?: BUILTIN_CATEGORY[pkg]

    /** Food apps never show notifications. */
    fun isFoodApp(ctx: Context, pkg: String): Boolean = categoryOfPackage(ctx, pkg) == "Food"

    class Category(val name: String, val apps: List<AppEntry>)

    /** Non-empty categories in the user's order; apps inside keep the allowed-list order. */
    fun categories(ctx: Context): List<Category> {
        val groups = allowedEntries(ctx).groupBy { categoryOf(ctx, it) }
        return Prefs.categoryOrder(ctx).mapNotNull { name -> groups[name]?.let { Category(name, it) } }
    }

    fun appsIn(ctx: Context, category: String): List<AppEntry> =
        allowedEntries(ctx).filter { categoryOf(ctx, it) == category }

    private val BANK_WORDS = Regex("\\b(bank|banking|credit union|fcu|cu|federal|financial|savings)\\b")

    /** Local banks and credit unions can't all be listed by name, so spot them by name. */
    fun looksLikeBanking(app: AppEntry): Boolean =
        BANK_WORDS.containsMatchIn(app.label.lowercase()) ||
            app.pkg.contains("bank", ignoreCase = true) || app.pkg.contains("creditunion", ignoreCase = true)

    val AUTHENTICATOR_APPS = listOf(
        "com.duosecurity.duomobile",                    // Duo Mobile
        "com.azure.authenticator",                      // Microsoft Authenticator
        "com.google.android.apps.authenticator2",       // Google Authenticator
        "com.authy.authy",                              // Twilio Authy
        "com.okta.android.auth",                        // Okta Verify
        "com.lastpass.authenticator",                   // LastPass Authenticator
        "com.bitwarden.authenticator",                  // Bitwarden Authenticator
        "com.twofasapp",                                // 2FAS
        "com.beemdevelopment.aegis",                    // Aegis
        "com.yubico.yubioath",                          // Yubico Authenticator
        "com.symantec.mobile.idsafe",                   // Symantec VIP Access
        "com.entrust.identityGuard.mobile",             // Entrust Identity
    )

    val NOTES_APPS = listOf(
        "com.samsung.android.app.notes",                // Samsung Notes
        "com.microsoft.office.onenote",                 // OneNote
        "com.google.android.keep",                      // Google Keep
        "notion.id",                                    // Notion
        "com.evernote",                                 // Evernote
        "md.obsidian",                                  // Obsidian
        "com.logseq.app",                               // Logseq
        "com.automattic.simplenote",                    // Simplenote
        "com.standardnotes",                            // Standard Notes
        "net.cozic.joplin",                             // Joplin
        "com.steadfastinnovation.android.projectpapyrus", // Squid
        "com.myscript.nebo",                            // Nebo
        "com.microsoft.todos",                          // Microsoft To Do
        "com.todoist",                                  // Todoist
        "com.ticktick.task",                            // TickTick
        "com.samsung.android.app.reminder",             // Samsung Reminder
    )

    val PASSWORD_MANAGERS = listOf(
        "com.x8bit.bitwarden",                          // Bitwarden
        "com.onepassword.android",                      // 1Password
        "com.lastpass.lpandroid",                       // LastPass
        "com.dashlane",                                 // Dashlane
        "proton.android.pass",                          // Proton Pass
        "com.callpod.android_apps.keeper",              // Keeper
        "com.nordpass.android.app",                     // NordPass
        "io.enpass.app",                                // Enpass
        "com.kunzisoft.keepass.free",                   // KeePassDX
        "com.kunzisoft.keepass.libre",
    )

    /** MyChart (Epic): health records, appointments, messages with doctors. */
    const val MYCHART = "epic.mychart.android"

    /** Zotero: research papers library and PDF reader. */
    const val ZOTERO = "org.zotero.android"

    /** Visual voicemail: Samsung's and the carriers' apps. */
    val VOICEMAIL_APPS = listOf(
        "com.samsung.vvm",                              // Samsung Visual Voicemail
        "com.att.mobile.android.vvm",                   // AT&T Visual Voicemail
        "com.tmobile.vvm.application",                  // T-Mobile Visual Voicemail
        "com.motricity.verizon.ssodownloadable",        // Verizon Voicemail
    )

    /** Apps you made yourself. */
    val MY_APPS = listOf(
        "com.mainichinote.app",                         // 毎日ノート
        "org.scholarsgarden.game",                      // The Scholar's Garden
        "com.casey.statreview",                         // Stat Review
        "com.tailscale.ipn",                            // Tailscale
    )

    class DefaultsUpdate(
        val version: Int,
        val packages: List<String>,
        val inMoreApps: Boolean,
        val removed: List<String> = emptyList(),
    )

    /** Bump when adding to the defaults; existing installs get the new apps once. */
    const val DEFAULTS_VERSION = 28
    val ADDED_IN_VERSION = listOf(
        DefaultsUpdate(2, listOf(SETTINGS), inMoreApps = false),
        DefaultsUpdate(3, listOf("com.instructure.candroid", "com.duosecurity.duomobile"), inMoreApps = false),
        DefaultsUpdate(4, FILES_APPS + EVERYDAY_APPS, inMoreApps = true),
        DefaultsUpdate(5, BANKING_APPS + FOOD_APPS + SHOPPING_APPS, inMoreApps = true),
        DefaultsUpdate(6, listOf("com.google.android.gm"), inMoreApps = false),
        DefaultsUpdate(7, listOf("com.mainichinote.app"), inMoreApps = false),
        DefaultsUpdate(8, AUTHENTICATOR_APPS, inMoreApps = false),
        DefaultsUpdate(9, NOTES_APPS, inMoreApps = false),
        DefaultsUpdate(10, PASSWORD_MANAGERS, inMoreApps = false),
        // Samsung Wallet isn't used (Google Wallet is); blocking it also stops its swipe-up.
        DefaultsUpdate(11, listOf("com.google.android.apps.walletnfcrefapp"), inMoreApps = false,
            removed = listOf("com.samsung.android.spay")),
        DefaultsUpdate(12, listOf("com.amazon.kindle"), inMoreApps = false),
        DefaultsUpdate(13, Weather.WEATHER_APPS, inMoreApps = false),
        DefaultsUpdate(14, MY_APPS, inMoreApps = false),
        DefaultsUpdate(15, VOICEMAIL_APPS, inMoreApps = false),
        DefaultsUpdate(16, listOf(ZOTERO), inMoreApps = false),
        DefaultsUpdate(17, listOf("com.casey.statreview"), inMoreApps = false),
        DefaultsUpdate(18, listOf(MYCHART), inMoreApps = false),
        DefaultsUpdate(19, listOf("com.syf.synchronybank", "com.syf.mysynchrony"), inMoreApps = false),
        DefaultsUpdate(20, listOf(WebPass.PLAY_STORE), inMoreApps = false),
        // On the home screen; its daily allowance is enforced separately (WebRules).
        DefaultsUpdate(21, listOf(WebRules.YOUTUBE_APP), inMoreApps = false),
        DefaultsUpdate(22, listOf("com.anthropic.aibo"), inMoreApps = false), // Claude Duet
        DefaultsUpdate(23, listOf("com.tailscale.ipn"), inMoreApps = false),
        DefaultsUpdate(24, listOf("com.dutchbros.loyalty"), inMoreApps = false),
        DefaultsUpdate(25, listOf("com.punchh.mod"), inMoreApps = false),
        DefaultsUpdate(26, listOf("com.life360.android.safetymapd"), inMoreApps = false),
        DefaultsUpdate(27, listOf("com.ifactorinc.android.avista"), inMoreApps = false),
        DefaultsUpdate(28, listOf("com.wendys.nutritiontool"), inMoreApps = false),
    )

    class Suggestion(val pkg: String, val group: String, val why: String)

    /** Shown (if installed) at the top of the allowed-apps screen for one-tap adding. */
    val SUGGESTED = listOf(
        Suggestion("com.azure.authenticator", "School", "Sign-in codes for Microsoft school accounts"),
        Suggestion("com.google.android.apps.authenticator2", "School", "Sign-in codes"),
        Suggestion("com.microsoft.teams", "School", "Class chats and meetings"),
        Suggestion("us.zoom.videomeetings", "School", "Online classes and office hours"),
        Suggestion("com.google.android.apps.classroom", "School", "Assignments"),
        Suggestion("com.microsoft.office.officehubrow", "School", "Word, Excel and PowerPoint in one app"),
        Suggestion("com.microsoft.office.word", "School", "Papers"),
        Suggestion("com.microsoft.office.excel", "School", "Spreadsheets"),
        Suggestion("com.microsoft.office.powerpoint", "School", "Slides"),
        Suggestion("com.microsoft.office.onenote", "School", "Notes"),
        Suggestion("com.microsoft.skydrive", "School", "School files"),
        Suggestion("com.google.android.apps.docs", "School", "School files"),
        Suggestion("com.google.android.apps.docs.editors.docs", "School", "Papers"),
        Suggestion("com.google.android.apps.docs.editors.sheets", "School", "Spreadsheets"),
        Suggestion("com.google.android.apps.docs.editors.slides", "School", "Slides"),
        Suggestion("com.adobe.reader", "School", "Readings and PDFs"),
        Suggestion("com.quizlet.quizletandroid", "School", "Studying"),
        Suggestion("com.google.android.gm", "School", "School email (if your school uses Gmail)"),
        Suggestion("com.samsung.android.calendar", "Everyday", "Class schedule"),
        Suggestion("com.google.android.calendar", "Everyday", "Class schedule"),
        Suggestion("com.samsung.android.app.notes", "Everyday", "Quick notes"),
        Suggestion("com.sec.android.app.popupcalculator", "Everyday", "Calculator"),
        Suggestion("com.sec.android.gallery3d", "Everyday", "See photos you take (camera preview opens this)"),
        Suggestion("com.sec.android.app.myfiles", "Everyday", "Downloads and attachments"),
        Suggestion("com.sec.android.app.clockpackage", "Everyday", "Set alarms and timers (alarms ring either way)"),
        Suggestion("com.google.android.apps.maps", "Everyday", "Getting around"),
        Suggestion("com.google.android.apps.walletnfcrefapp", "Everyday", "Tap to pay and student ID cards"),
        Suggestion("com.ubercab", "Everyday", "Rides"),
        Suggestion("me.lyft.android", "Everyday", "Rides"),
    )

    /**
     * Settings pages showing any of this text are locked: everything about Lite
     * Phone itself (app info, accessibility, Home app, device admin, battery
     * sleep lists) and the developer options / build number used to turn on USB debugging.
     */
    val LOCKED_SETTINGS_TEXT = listOf("Lite Phone", "USB debugging", "Wireless debugging", "Build number")

    /** Apps where the allowed-apps screen shows a warning. */
    val RISKY = mapOf(
        SETTINGS to "Pages that could switch Lite Phone off stay locked",
        "com.sec.android.app.launcher" to "Lets anyone leave Lite Phone",
        "com.android.vending" to "Can install and uninstall apps",
        "com.sec.android.app.samsungapps" to "Can install and uninstall apps",
    )

    // ---- Blocking switch -------------------------------------------------------

    private val pause = Deadline("pause_until", "pause_boot")

    // Android's app installer. Always allowed: installing is fine because a new app
    // stays blocked until the passcode holder allows it.
    private val INSTALLERS = setOf(
        "com.google.android.packageinstaller", "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
    )
    private val installerWindow = Deadline("installer_until", "installer_boot")

    fun allowInstallerBriefly(ctx: Context) = installerWindow.set(ctx, 2 * 60_000L)

    /** For a one-tap Android dialog about Lite Phone (e.g. the battery exemption). */
    fun allowSettingsDialogBriefly(ctx: Context) = installerWindow.set(ctx, 30_000L)

    /** True for 2 minutes after an update asks for confirmation. */
    fun installerWindowActive(ctx: Context) = installerWindow.remainingMs(ctx) > 0

    /** True when apps that aren't allowed should be closed right now. */
    fun isEnforcing(ctx: Context): Boolean =
        Prefs.isArmed(ctx) && Passcode.isSet(ctx) && pause.remainingMs(ctx) == 0L

    fun pauseRemainingMs(ctx: Context): Long = pause.remainingMs(ctx)

    fun pauseFor(ctx: Context, ms: Long) = pause.set(ctx, ms)

    fun pauseAtLeast(ctx: Context, ms: Long) {
        if (pause.remainingMs(ctx) < ms) pause.set(ctx, ms)
    }

    fun lockNow(ctx: Context) = pause.clear(ctx)

    fun pauseEndText(ctx: Context): String =
        DateFormat.getTimeInstance(DateFormat.SHORT)
            .format(Date(System.currentTimeMillis() + pause.remainingMs(ctx)))

    // ---- Allow list ------------------------------------------------------------

    fun isAllowed(ctx: Context, pkg: String, className: String?): Boolean {
        if (pkg == ctx.packageName) return true
        // YouTube: allowed while today's allowance lasts (unless the passcode holder set no limit).
        if (pkg == WebRules.YOUTUBE_APP) return WebRules.youtubeLeftMs(ctx) > 0
        if (pkg in ALWAYS_ALLOWED) return true
        if (pkg in Prefs.allowedSet(ctx)) return true
        if (pkg in systemHelpers(ctx)) return true
        if (pkg in INSTALLERS) return true
        // Browsers stay open; blocked sites are handled page by page (GuardService).
        if (WebRules.browsersOpen(ctx) && pkg in WebPass.browsers(ctx)) return true
        if (WebPass.isActive(ctx) && (pkg in WebPass.browsers(ctx) ||
                (pkg == WebPass.PLAY_STORE && WebPass.includesStore(ctx)))
        ) return true
        // Samsung's own home app also draws the recent-apps screen and swipe-home
        // animations. While Lite Phone is the Home app, let those show; anything
        // opened from them is still checked. (Bouncing them caused black flashes.)
        if (pkg in homePackages(ctx) &&
            (isDefaultHome(ctx) || (className != null && className.contains("Recents", ignoreCase = true)))
        ) return true
        if (isTetheringHelper(ctx, pkg)) return true
        return false
    }

    // Built-in hotspot/tethering helpers (e.g. the carrier "Tethering provision"
    // check that runs when hotspot turns on). Names differ by phone and carrier,
    // so match any preinstalled system app with "tether" in its package or label.
    private val tetherCache = HashMap<String, Boolean>()

    private fun isTetheringHelper(ctx: Context, pkg: String): Boolean = tetherCache.getOrPut(pkg) {
        try {
            val pm = ctx.packageManager
            val info = pm.getApplicationInfo(pkg, 0)
            val system = info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
            system && (pkg.contains("tether", ignoreCase = true) ||
                pm.getApplicationLabel(info).toString().contains("tether", ignoreCase = true))
        } catch (e: Exception) {
            false
        }
    }

    fun defaultAllowedPackages(ctx: Context): List<String> {
        val pm = ctx.packageManager
        fun installed(p: String) = try {
            pm.getApplicationInfo(p, 0); true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
        fun pick(found: String?, fallbacks: List<String>): List<String> =
            if (found != null && found != "android") listOf(found)
            else fallbacks.filter { installed(it) }.ifEmpty { fallbacks.take(1) }

        val dialer = try {
            ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        } catch (e: Exception) {
            null
        }
        val sms = try {
            Telephony.Sms.getDefaultSmsPackage(ctx)
        } catch (e: Exception) {
            null
        }
        val camera = pm.resolveActivity(
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.packageName

        return (pick(dialer, PHONE) + pick(sms, MESSAGES) + pick(camera, CAMERA) + NAMED_APPS + SETTINGS + FILES_APPS + EVERYDAY_APPS +
            BANKING_APPS + FOOD_APPS + SHOPPING_APPS + AUTHENTICATOR_APPS + NOTES_APPS + PASSWORD_MANAGERS +
            Weather.WEATHER_APPS + VOICEMAIL_APPS + ZOTERO + MYCHART).distinct()
    }

    // Keyboards and the default phone app are always allowed. Cached briefly
    // because this runs on every app switch.
    @Volatile private var helpersCache: Set<String> = emptySet()
    @Volatile private var helpersAt = 0L

    private fun systemHelpers(ctx: Context): Set<String> {
        val now = SystemClock.elapsedRealtime()
        if (now - helpersAt < 30_000 && helpersCache.isNotEmpty()) return helpersCache
        val set = HashSet<String>()
        try {
            ctx.getSystemService(InputMethodManager::class.java)
                ?.enabledInputMethodList?.forEach { set.add(it.packageName) }
        } catch (e: Exception) { }
        try {
            ctx.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { set.add(it) }
        } catch (e: Exception) { }
        // The chosen autofill service and passkey/password providers, so their
        // fingerprint or "pick a login" screens aren't closed mid-autofill.
        for (key in listOf("autofill_service", "credential_service", "credential_service_primary")) {
            try {
                Settings.Secure.getString(ctx.contentResolver, key)
                    ?.split(':')
                    ?.mapNotNull { ComponentName.unflattenFromString(it)?.packageName }
                    ?.forEach { set.add(it) }
            } catch (e: Exception) { }
        }
        helpersCache = set
        helpersAt = now
        return set
    }

    @Volatile private var homeCache: Set<String>? = null

    private fun homePackages(ctx: Context): Set<String> = homeCache
        ?: ctx.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
        ).map { it.activityInfo.packageName }.toSet().also { homeCache = it }

    /**
     * Apps were installed, removed or updated: forget everything cached about them.
     * Called from LiteApp's package-change receiver.
     */
    fun onPackagesChanged() {
        synchronized(entryCache) { entryCache.clear() }
        homeCache = null
        synchronized(tetherCache) { tetherCache.clear() }
        defaultHomeAt = 0L
        helpersAt = 0L
        WebPass.forgetBrowsers()
    }

    // ---- Home screen entries ---------------------------------------------------

    /**
     * An app's label, icon and launch intent. Built once and cached; [icon] and
     * [intent] hand out fresh copies so callers can tint or add flags freely.
     */
    class AppEntry(val pkg: String, val label: String, private val baseIcon: Drawable, private val baseIntent: Intent) {
        val icon: Drawable get() = baseIcon.constantState?.newDrawable()?.mutate() ?: baseIcon
        val intent: Intent get() = Intent(baseIntent)
    }

    // pkg -> entry, or null for "not launchable" (cached too, so we don't keep asking).
    private val entryCache = HashMap<String, AppEntry?>()

    fun entryFor(ctx: Context, pkg: String): AppEntry? {
        synchronized(entryCache) { if (entryCache.containsKey(pkg)) return entryCache[pkg] }
        val made = buildEntry(ctx, pkg)
        synchronized(entryCache) { entryCache[pkg] = made }
        return made
    }

    private fun buildEntry(ctx: Context, pkg: String): AppEntry? {
        val pm = ctx.packageManager
        val intent = pm.getLaunchIntentForPackage(pkg) ?: return null
        val info = try {
            pm.getApplicationInfo(pkg, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            return null
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return AppEntry(pkg, pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info), intent)
    }

    /** Every allowed app that's installed, in the allowed-list order. */
    fun allowedEntries(ctx: Context): List<AppEntry> =
        Prefs.allowedList(ctx).mapNotNull { entryFor(ctx, it) }

    fun isLaunchable(ctx: Context, pkg: String): Boolean = entryFor(ctx, pkg) != null

    /** Every app that has an icon in the normal app drawer. */
    fun launchableApps(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        return pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).map { it.activityInfo.packageName }
            .distinct()
            .filter { it != ctx.packageName }
            .mapNotNull { entryFor(ctx, it) }
    }

    // ---- Protection status -----------------------------------------------------

    fun isGuardEnabled(ctx: Context): Boolean {
        val enabled = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = ComponentName(ctx, GuardService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun hasNotificationAccess(ctx: Context): Boolean {
        val enabled = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
            ?: return false
        val me = ComponentName(ctx, BadgeService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    // Checked on many app switches, so remembered for 10 seconds.
    fun forgetDefaultHome() { defaultHomeAt = 0L }

    @Volatile private var defaultHomeAt = 0L
    @Volatile private var defaultHome = false

    fun isDefaultHome(ctx: Context): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - defaultHomeAt < 10_000 && defaultHomeAt != 0L) return defaultHome
        val res = ctx.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY
        )
        defaultHome = res?.activityInfo?.packageName == ctx.packageName
        defaultHomeAt = now
        return defaultHome
    }

    fun isUninstallProtected(ctx: Context): Boolean =
        ctx.getSystemService(DevicePolicyManager::class.java)
            ?.isAdminActive(AdminReceiver.component(ctx)) == true
}
