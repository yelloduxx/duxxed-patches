package duxxed

import app.morphe.patcher.patch.*
import app.morphe.patcher.util.addMethod
import com.android.tools.smali.dexlib2.AccessFlags
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference

// Only remove the specified void call at the application's analytics boundary.
private fun omitCall(owner: String, method: String, reference: String) {
    check(reference.endsWith(")V"))
    val m = mutableClassDefBy(owner).methods.single { m ->
        m.name == method && m.implementation?.instructions?.any {
            (it as? ReferenceInstruction)?.reference?.toString() == reference
        } == true
    }
    val code = m.implementation!!.instructions
    val index = code.indices.single { (code[it] as? ReferenceInstruction)?.reference?.toString() == reference }
    m.replaceInstruction(index, "nop")
}

// Omit an optional analytics field. Leave the network state and checks untouched.
private fun omitField(owner: String, key: String) {
    val (method, index) = mutableClassDefBy(owner).methods.flatMap { m ->
        val code = m.implementation?.instructions ?: return@flatMap emptyList()
        code.indices.filter {
            ((code[it] as? ReferenceInstruction)?.reference as? StringReference)?.string == key
        }.map { m to it + 1 }
    }.single()
    val code = method.implementation!!.instructions
    check((code[index] as? ReferenceInstruction)?.reference?.toString() ==
        "Ljava/util/Map;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;") { key }
    check(!code[index+1].opcode.name.startsWith("MOVE_RESULT")) { key }
    method.replaceInstruction(index, "nop")
}

val ads = patch(name="Без рекламы",description="Всё как в оригинальном Едадиле, только без рекламы. Главная, вкладки и иконка остаются прежними.",default=false) {
    compatibleWith(target)
    execute { applyStandard() }
}

val minimal = patch(name="duxxed",description="Без рекламы. Товары на главной, три вкладки и уточка. Достаточно этой галочки.",default=false) {
    compatibleWith(target)
    dependsOn(ads)
    execute { applyCatalog() }
}

val privacy = patch(name="Privacy",description="Privacy 4.0 · Экспериментальный патч. Ограничивает телеметрию и убирает рекламу. Можно сочетать с duxxed.",default=false) {
    compatibleWith(target)
    dependsOn(ads)
    execute {
        val app = "Lcom/edadeal/android/metrics/o;"
        val sdk = "Lio/appmetrica/analytics/AppMetrica;->"
        omitCall(app, "c", sdk + "reportEvent(Ljava/lang/String;Ljava/lang/String;)V")
        omitCall(app, "h", sdk + "reportEvent(Ljava/lang/String;Ljava/util/Map;)V")
        omitCall(app, "o", sdk + "setLocation(Landroid/location/Location;)V")
        omitCall(app, "F", "Lio/appmetrica/analytics/AppMetricaYandex;->setUserInfo(Lio/appmetrica/analytics/UserInfo;)V")
        omitCall("Lcom/edadeal/android/metrics/b;", "trackEvent",
                 "Lcom/adjust/sdk/Adjust;->trackEvent(Lcom/adjust/sdk/AdjustEvent;)V")
        omitField("Lcom/ybsdk/core/analytics/generated/delegates/CommonEvents;", "is_vpn_enabled")
        omitField("Lcom/my/target/se;", "vpn_connected")
        reduceTracking()
        disableExtraReports()
        disableSessionReplay()
        limitWebDiagnostics()
        disableCrashReports()
        disableMetricaStartup()
        limitAdRequests()
        minimizeConfiguration()
        limitCatalogMetadata()
        disableLegacyAds()
        filterSearchAnalytics()
    }
}

private fun reduceTracking() {
    val metrics = "Lcom/edadeal/android/metrics/"
    val sdk = "Lio/appmetrica/analytics/"
    val am = sdk + "AppMetrica;->"
    val app = metrics + "o;"
    val navigation = "Lcom/edadeal/android/ui/common/navigation/intents/n;"
    omitCall(navigation, "a0", am + "reportAppOpen(Landroid/app/Activity;)V")
    omitCall(navigation, "b", am + "reportAppOpen(Landroid/content/Intent;)V")
    omitCall(app, "j", am + "resumeSession(Landroid/app/Activity;)V")
    omitCall(app, "p", am + "pauseSession(Landroid/app/Activity;)V")
    omitCall(app, "y", sdk + "AppMetricaYandex;->activatePulse(Lio/appmetrica/analytics/PulseConfig;)V")
    omitCall(metrics + "h;", "L1", am + "putErrorEnvironmentValue(Ljava/lang/String;Ljava/lang/String;)V")
    omitCall("Lcom/yandex/varioqub/appmetricaadapter/impl/c;", "b",
        am + "reportEvent(Ljava/lang/String;Ljava/util/Map;)V")

    // The widget method only initializes the reporter and forwards widget events.
    val widget = mutableClassDefBy("Lcom/edadeal/android/model/widget/a;").methods.single {
        it.name == "t" && it.returnType == "V" &&
            it.parameterTypes.map { t -> t.toString() } == listOf("Landroid/content/Context;", "Ljava/lang/String;", "Ljava/util/List;")
    }
    val wc = widget.implementation!!.instructions
    check(wc.size == 15 && (wc[11] as ReferenceInstruction).reference.toString() ==
        sdk + "IReporter;->reportEvent(Ljava/lang/String;Ljava/util/Map;)V")
    widget.addInstructions(0,"return-void")

    // Use SDK opt-outs on the app's own builder. Retain initialization for startup
    // parameters, links and push. In 26.50.0 the constructor already uses v7=false
    // for automatic sessions and location. Keep Passport and the local provider intact.
    val builder = sdk + "AppMetricaYandexConfig\$Builder;"
    val init = mutableClassDefBy(app).methods.single { it.name == "<init>" }
    val ops = init.implementation!!.instructions
    fun ref(i:Int) = (ops[i] as? ReferenceInstruction)?.reference?.toString()
    fun flag(name:String) = builder + "->" + name + "(Z)" + builder
    check(init.implementation!!.registerCount == 13)
    check(ref(31) == flag("withAppOpenTrackingEnabled") && ref(33) == flag("withRevenueAutoTrackingEnabled"))
    check(ref(36) == flag("withSessionsAutoTrackingEnabled") && ref(40) == flag("withCrashReporting"))
    check(ref(42) == flag("withNativeCrashReporting") && ref(91) == flag("withLocationTracking"))
    val original = ops[30] as com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction11n
    check(original.registerA == 7 && original.narrowLiteral == 1)
    for (i in listOf(31,33,36,40,42,91)) {
        val call = ops[i] as com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
        check(call.registerC == 5 && call.registerD == (if (i == 40 || i == 42) 9 else 7))
    }
    init.replaceInstruction(30, "const/4 v7, 0x0")
    for ((i,name) in listOf(40 to "withCrashReporting",42 to "withNativeCrashReporting"))
        init.replaceInstruction(i,"invoke-virtual {v5, v7}, " + flag(name))
    val settings = listOf("withAdvIdentifiersTracking","withDataSendingEnabled")
    val known = mutableClassDefBy(builder).methods.map { it.name }.toSet()
    check(known.containsAll(settings))
    init.addInstructions(38, settings.joinToString("\n") {
        "invoke-virtual {v5, v7}, " + flag(it) + "\nmove-result-object v5"
    })

    // Avoid launching Adjust. Resolve attribution via its existing unavailable-data
    // branch, instead of leaving the asynchronous observer waiting for an SDK.
    val adjust = metrics + "b;"
    val client = "Lcom/adjust/sdk/Adjust;->"
    omitCall(adjust, "<init>", client + "initSdk(Lcom/adjust/sdk/AdjustConfig;)V")
    omitCall(adjust, "<init>", client + "getAdid(Lcom/adjust/sdk/OnAdidReadListener;)V")
    omitCall(metrics + "c;", "l", client + "trackThirdPartySharing(Lcom/adjust/sdk/AdjustThirdPartySharing;)V")
    val read = mutableClassDefBy(adjust).methods.single { it.name == "l" && it.returnType == "V" }
    val ins = read.implementation!!.instructions
    check(read.implementation!!.registerCount == 8 && ins.size == 55)
    check((ins[53] as ReferenceInstruction).reference.toString() ==
        client + "getAttribution(Lcom/adjust/sdk/OnAttributionReadListener;)V")
    read.replaceInstruction(53,"invoke-static {v7, v0}, " + adjust + "->m(Lxh2/v;Lcom/adjust/sdk/AdjustAttribution;)V")
    read.replaceInstruction(52,"nop")
    read.replaceInstruction(51,"const/4 v0, 0x0")

    val manifest = resourceFile("AndroidManifest.xml")
    var text = manifest.readText()
    for (permission in listOf("com.google.android.gms.permission.AD_ID",
        "android.permission.ACCESS_ADSERVICES_TOPICS", "android.permission.ACCESS_ADSERVICES_ATTRIBUTION")) {
        val tag = Regex("""<uses-permission\s+android:name="${Regex.escape(permission)}"\s*/>""")
        check(tag.findAll(text).count() == 1) { "Missing or ambiguous permission: $permission" }
        text = tag.replace(text, "")
    }
    manifest.writeText(text)
}

// Limit changes to the optional diagnostic queue and the Tapjoy placement adapter.
// Do not intercept HTTP, edit trust anchors or block redirect domains globally.
private fun disableExtraReports() {
    val reporter = mutableClassDefBy("Lll/c;")
    val sender = reporter.methods.single { it.name == "l" && it.returnType == "V" }
    check(sender.implementation!!.instructions.any {
        ((it as? ReferenceInstruction)?.reference as? StringReference)?.string?.contains("clck.yandex.ru") == true
    })
    omitCall("Lll/c;", "n", "Lll/c;->h(Ljava/lang/String;Z)V")

    // Reuse the app's own disabled-placements branch to finish subscribers promptly.
    val adapter = mutableClassDefBy("Lqh/g2;")
    val setup = adapter.methods.single { it.name == "c" && it.returnType == "V" }
    val steps = setup.implementation!!.instructions
    check(steps.size == 18 && setup.implementation!!.registerCount == 3)
    check((steps[14] as ReferenceInstruction).reference.toString() == "Lqh/g2;->n()V")
    check((steps[16] as ReferenceInstruction).reference.toString() == "Lqh/g2;->l()V")
    check(adapter.methods.single { it.name == "m" }.implementation!!.instructions.any {
        (it as? ReferenceInstruction)?.reference?.toString()?.startsWith("Lcom/tapjoy/Tapjoy;->connect(") == true
    })
    setup.replaceInstruction(16, "invoke-direct {v1}, Lqh/g2;->n()V")
    omitCall("Lqh/g2;", "q", "Lcom/tapjoy/Tapjoy;->setCustomParameter(Ljava/lang/String;)V")
    omitCall("Lqh/g2;", "x", "Lcom/tapjoy/Tapjoy;->setUserID(Ljava/lang/String;Lcom/tapjoy/TJSetUserIDListener;)V")
}

// No UserX configuration observer, no session start even if user feedback is opened.
// Keep all sensitive-view masking code and the app feedback UI intact.
private fun disableSessionReplay() {
    val owner = "Ltk/k;"
    val adapter = mutableClassDefBy(owner)
    for ((name,ref) in listOf(
        "e" to "Ldh/i2;->h()Lcom/edadeal/android/model/calibrator/Configs;",
        "N" to "Lpro/userx/UserX;->startSession()V"
    )) {
        val m = adapter.methods.single { it.name == name && it.returnType == "V" }
        check(m.implementation!!.instructions.any { (it as? ReferenceInstruction)?.reference?.toString() == ref })
        m.addInstructions(0,"return-void")
    }
    omitCall(owner, "C", "Lpro/userx/UserX;->applyUserAttributes([Lpro/userx/userattributes/Attribute;)V")
    omitCall(owner, "D", "Lpro/userx/UserX;->setUserId(Ljava/lang/String;)V")
    val manifest = resourceFile("AndroidManifest.xml")
    var xml = manifest.readText()
    for (service in listOf("pro.userx.server.job.ApiJobService","pro.userx.server.alarm.ApiAlarmService")) {
        val tag = Regex("""<service\s[^>]*android:name="${Regex.escape(service)}"[^>]*>""")
        val before = tag.findAll(xml).single().value
        val enabled = Regex("""android:enabled="[^"]+"""")
        check(enabled.containsMatchIn(before))
        xml = xml.replace(before, enabled.replace(before, "android:enabled=\"false\""))
    }
    manifest.writeText(xml)
}

// Only the diagnostics POST subresource. Follow ordinary navigation and GET links.
private fun limitWebDiagnostics() {
    val web = mutableClassDefBy("Lhp/c\$b;").methods.single { it.name == "shouldInterceptRequest" }
    check(web.implementation!!.registerCount >= 7)
    web.addInstructions(0, """
        if-eqz p2, :privacy_pass
        invoke-interface {p2}, Landroid/webkit/WebResourceRequest;->isForMainFrame()Z
        move-result v0
        if-nez v0, :privacy_pass
        invoke-interface {p2}, Landroid/webkit/WebResourceRequest;->getMethod()Ljava/lang/String;
        move-result-object v0
        const-string v1, "POST"
        invoke-virtual {v1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
        move-result v0
        if-eqz v0, :privacy_pass
        invoke-interface {p2}, Landroid/webkit/WebResourceRequest;->getUrl()Landroid/net/Uri;
        move-result-object v0
        invoke-virtual {v0}, Landroid/net/Uri;->getHost()Ljava/lang/String;
        move-result-object v1
        const-string v2, "clck.yandex.ru"
        invoke-virtual {v2, v1}, Ljava/lang/String;->equalsIgnoreCase(Ljava/lang/String;)Z
        move-result v1
        if-eqz v1, :privacy_pass
        invoke-virtual {v0}, Landroid/net/Uri;->getPath()Ljava/lang/String;
        move-result-object v0
        const-string v1, "/click"
        invoke-virtual {v1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
        move-result v0
        if-eqz v0, :privacy_pass
        const/4 v2, 0
        new-array v2, v2, [B
        new-instance v3, Ljava/io/ByteArrayInputStream;
        invoke-direct {v3, v2}, Ljava/io/ByteArrayInputStream;-><init>([B)V
        new-instance v0, Landroid/webkit/WebResourceResponse;
        const-string v1, "text/plain"
        const-string v2, "utf-8"
        invoke-direct {v0, v1, v2, v3}, Landroid/webkit/WebResourceResponse;-><init>(Ljava/lang/String;Ljava/lang/String;Ljava/io/InputStream;)V
        return-object v0
        :privacy_pass
        nop
    """)
}

// 26.50.0 enables Crashlytics at runtime despite the manifest default.
// Keep the app's two adapters available to clients, without creating a reporter,
// subscribing to location/city changes or registering any crash/session SDK.
private fun disableCrashReports() {
    val kit = "Lcom/google/firebase/crashlytics/b;"
    val factory = mutableClassDefBy("Lph/j4\$a;").methods.single { it.name == "e" }
    val code = factory.implementation!!.instructions
    fun ref(i:Int) = (code[i] as? ReferenceInstruction)?.reference?.toString()
    check(code.size == 131 && ref(56) == kit+"->b()"+kit && ref(59) == kit+"->e(Z)V")
    check(code[57].opcode == com.android.tools.smali.dexlib2.Opcode.MOVE_RESULT_OBJECT)
    check((code[57] as com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction).registerA == 2)
    check(ref(61)?.contains("->h(Ldh/k2;"+kit+")Lmh/f;") == true)
    factory.replaceInstruction(56, "const/4 v2, 0x0")
    for (index in 57..59) factory.replaceInstruction(index, "nop")
    for ((owner, methods) in listOf(
        "Lcom/edadeal/android/metrics/f;" to setOf("G","u","w","h","y","z"),
        "Lmh/i;" to setOf("a")
    )) {
        val cls = mutableClassDefBy(owner)
        val init = cls.methods.single { it.name == "<init>" }
        val ins = init.implementation!!.instructions
        val isMain = owner.startsWith("Lcom/")
        val pos = if (isMain) 3 else 1
        check((ins[pos-1] as ReferenceInstruction).reference.toString() == "crashlytics")
        check((ins[pos] as ReferenceInstruction).reference.toString() ==
            "Lkotlin/jvm/internal/s;->k(Ljava/lang/Object;Ljava/lang/String;)V")
        check(ins.size == if (isMain) 40 else 5)
        init.replaceInstruction(pos, "nop")
        if (isMain) {
            check((ins[14] as ReferenceInstruction).reference.toString() == owner+"->b:Lbi2/a;")
            init.addInstructions(15, "return-void")
        }
        val consumers = cls.methods.filter { m ->
            m.implementation?.instructions?.any {
                (it as? ReferenceInstruction)?.reference?.toString()?.startsWith(kit+"->") == true
            } == true
        }
        check(consumers.size == methods.size && consumers.map { it.name }.toSet() == methods)
        for (m in consumers) {
            when(m.returnType) {
                "V" -> m.addInstructions(0, "return-void")
                "Lgk2/h0;" -> m.addInstructions(0, "sget-object v0, Lgk2/h0;->a:Lgk2/h0;\nreturn-object v0")
                else -> error("Unexpected reporter callback")
            }
        }
    }
    val manifest = resourceFile("AndroidManifest.xml")
    var xml = manifest.readText()
    for (component in listOf("crashlytics.FirebaseCrashlyticsKtxRegistrar",
        "crashlytics.CrashlyticsRegistrar", "sessions.FirebaseSessionsRegistrar")) {
        val id = "com.google.firebase.components:com.google.firebase."+component
        val tag = Regex("""<meta-data\s[^>]*android:name="${Regex.escape(id)}"[^>]*/>""")
        check(tag.findAll(xml).count()==1) { component }
        xml = tag.replace(xml,"")
    }
    check("com.google.firebase.messaging.FirebaseMessagingRegistrar" in xml)
    check("com.google.firebase.installations.FirebaseInstallationsRegistrar" in xml)
    manifest.writeText(xml)
}

// Suppress the AppMetrica startup network task at its scheduling decision.
// Both callback paths in n5 still return the locally available parameters.
// Do not return an incomplete URL, change security checks or touch app requests.
private fun disableMetricaStartup() {
    val prefix = "Lio/appmetrica/analytics/impl/"
    val cls = mutableClassDefBy(prefix+"Tp;")
    val gate = cls.methods.single { it.name=="g" && it.parameterTypes.isEmpty() && it.returnType=="Z" }
    check(gate.implementation!!.instructions.size == 57)
    val task = cls.methods.single { it.name=="c" && it.parameterTypes.isEmpty() }
    val ops = task.implementation!!.instructions
    check(ops.size == 24 && (ops[2] as ReferenceInstruction).reference.toString()==cls.type+"->g()Z")
    check((ops[15] as ReferenceInstruction).reference.toString()==prefix+"wg;->a("+cls.type+prefix+
        "tp;)Lio/appmetrica/analytics/networktasks/internal/NetworkTask;")
    val callback=mutableClassDefBy(prefix+"n5;").methods.single {
        it.name=="a" && it.parameterTypes.map { t -> t.toString() }==listOf(prefix+"lc;")
    }.implementation!!.instructions
    check(callback.size==43 && (callback[19] as ReferenceInstruction).reference.toString()==cls.type+"->g()Z")
    val deliver=prefix+"w7;->a(Landroid/os/ResultReceiver;"+prefix+"K4;)V"
    check(listOf(17,41).all { (callback[it] as ReferenceInstruction).reference.toString()==deliver })
    gate.addInstructions(0, "const/4 v0, 0x0\nreturn v0")
}

// Restrict only subresources in the Edadeal WebView. Never intercept a main
// frame, scan, payment, login or an unrelated /ads/ URL on a different host.
private fun limitAdRequests() {
    val web = mutableClassDefBy("Lhp/c\$b;").methods.single { it.name=="shouldInterceptRequest" }
    check(web.implementation!!.registerCount >= 7)
    web.addInstructions(0, """
        if-eqz p2, :p3_pass
        invoke-interface {p2}, Landroid/webkit/WebResourceRequest;->isForMainFrame()Z
        move-result v0
        if-nez v0, :p3_pass
        invoke-interface {p2}, Landroid/webkit/WebResourceRequest;->getUrl()Landroid/net/Uri;
        move-result-object v0
        invoke-virtual {v0}, Landroid/net/Uri;->getHost()Ljava/lang/String;
        move-result-object v1
        const-string v2, "mc.yandex.ru"
        invoke-virtual {v2, v1}, Ljava/lang/String;->equalsIgnoreCase(Ljava/lang/String;)Z
        move-result v2
        if-nez v2, :p3_skip
        const-string v2, "api.edadeal.ru"
        invoke-virtual {v2, v1}, Ljava/lang/String;->equalsIgnoreCase(Ljava/lang/String;)Z
        move-result v1
        if-eqz v1, :p3_pass
        invoke-interface {p2}, Landroid/webkit/WebResourceRequest;->getMethod()Ljava/lang/String;
        move-result-object v1
        const-string v2, "GET"
        invoke-virtual {v2, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
        move-result v1
        if-eqz v1, :p3_pass
        invoke-virtual {v0}, Landroid/net/Uri;->getPath()Ljava/lang/String;
        move-result-object v0
        if-eqz v0, :p3_pass
        const-string v1, "/api/ads/[^/]+/get"
        invoke-virtual {v0, v1}, Ljava/lang/String;->matches(Ljava/lang/String;)Z
        move-result v0
        if-eqz v0, :p3_pass
        :p3_skip
        const/4 v2, 0
        new-array v2, v2, [B
        new-instance v3, Ljava/io/ByteArrayInputStream;
        invoke-direct {v3, v2}, Ljava/io/ByteArrayInputStream;-><init>([B)V
        new-instance v0, Landroid/webkit/WebResourceResponse;
        const-string v1, "text/plain"
        const-string v2, "utf-8"
        invoke-direct {v0, v1, v2, v3}, Landroid/webkit/WebResourceResponse;-><init>(Ljava/lang/String;Ljava/lang/String;Ljava/io/InputStream;)V
        const/16 v1, 0xcc
        const-string v2, "No Content"
        invoke-virtual {v0, v1, v2}, Landroid/webkit/WebResourceResponse;->setStatusCodeAndReasonPhrase(ILjava/lang/String;)V
        return-object v0
        :p3_pass
        nop
    """)
}

// Leave the account, city, FCM registration and response reader alone. Skip
// complete name/value pairs only in the outgoing screen configuration JSON.
private fun minimizeConfiguration() {
    val prefix = "Lcom/edadeal/android/dto/ConfiguratorRequest"
    fun omit(suffix: String, length: Int, fields: Map<Int,String>) {
        val adapter = mutableClassDefBy(prefix+suffix+"JsonAdapter;")
        val dto = prefix+suffix.replace('_','$')+";"
        val writer = adapter.methods.single { it.name=="p" && it.returnType=="V" &&
            it.parameterTypes.map { t -> t.toString() } == listOf("Lcom/squareup/moshi/m;",dto) }
        val ins = writer.implementation!!.instructions
        check(ins.size == length) { "Unexpected writer: "+adapter.type }
        fun ref(i: Int) = (ins[i] as? ReferenceInstruction)?.reference?.toString()
        for ((start,key) in fields) {
            check(ref(start)==key && ref(start+1)=="Lcom/squareup/moshi/m;->A(Ljava/lang/String;)Lcom/squareup/moshi/m;") { key }
            check(ref(start+2)?.startsWith(adapter.type+"->")==true)
            check(ref(start+3)?.startsWith(dto+"->")==true)
            check(ins[start+4].opcode==com.android.tools.smali.dexlib2.Opcode.MOVE_RESULT_OBJECT)
            check(ref(start+5)=="Lcom/squareup/moshi/JsonAdapter;->l(Lcom/squareup/moshi/m;Ljava/lang/Object;)V")
            for (i in start..start+5) writer.replaceInstruction(i,"nop")
        }
    }
    omit("",34,mapOf(16 to "ads"))
    omit("_Device",70,mapOf(16 to "installReferrer", 46 to "initTimestamp", 52 to "webViewUserAgent"))
    omit("_Geo",48,mapOf(30 to "realLatitude",36 to "realLongitude"))

    // Skip preparation of advertising auction tokens, including refresh after a config change.
    val provider=mutableClassDefBy("Lqh/g;")
    val load = provider.methods.single { it.name=="g" && it.parameterTypes.isEmpty() && it.returnType=="V" }
    check(load.implementation!!.instructions.count {
        (it as? ReferenceInstruction)?.reference?.toString()==
            "Lqh/g;->f(Lcom/yandex/mobile/ads/common/BidderTokenRequest;Ljava/util/concurrent/atomic/AtomicReference;)V"
    }==3)
    load.addInstructions(0,"return-void")
}

// Only requests to the screen configuration and catalog APIs. Never edit the
// global HTTP client, login, cookies, payment, loyalty or push registration.
private fun limitCatalogMetadata() {
    val target = mutableClassDefBy("Lai/b;")
    val request = "Lam2/b0;"
    val builder = "Lam2/b0\$a;"
    val urlBuilder = "Lam2/v\$a;"
    val chain = target.methods.single { it.name=="k" && it.returnType=="Lam2/d0;" }
    val ops = chain.implementation!!.instructions
    fun ref(i:Int)=(ops[i] as? ReferenceInstruction)?.reference?.toString()
    check(chain.implementation!!.registerCount==6 && ops.size==95)
    check(ref(88)=="Lai/b;->e("+builder+request+")"+builder)
    check(ops[89].opcode==com.android.tools.smali.dexlib2.Opcode.MOVE_RESULT_OBJECT &&
        (ops[89] as com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction).registerA==5)
    check(ref(90)==builder+"->b()"+request && ref(92)=="Lam2/x\$a;->proceed("+request+")Lam2/d0;")
    val excluded = listOf("X-ADID","X-YA-UUID","X-YA-DEVICE-ID","X-Device-Init-Timestamp",
        "X-Device-Install-Referrer","X-Device-Ram-Class","X-Device-Manufacturer","X-Device-Model",
        "X-Device-Timezone","X-Real-Position-Accuracy","X-Real-Position-Latitude",
        "X-Real-Position-Longitude","X-Real-Locality-GeoID","X-Real-Locality-CountryGeoID",
        "X-App-Open-Ad-Bidder-Token","X-Interstitial-Ad-Bidder-Token","X-Rewarded-Ad-Bidder-Token")
    val omit = excluded.joinToString("\n") { k ->
        "const-string v0, \"$k\"\ninvoke-virtual {p1, v0}, $builder->m(Ljava/lang/String;)$builder"
    }
    val removeId = listOf("deviceid","deviceId","deviceID").joinToString("\n") { k ->
        "const-string v1, \"$k\"\ninvoke-virtual {v0, v1}, $urlBuilder->H(Ljava/lang/String;)$urlBuilder"
    }
    target.addMethod("privacyCatalog", listOf(AccessFlags.PRIVATE,AccessFlags.STATIC),
        parameters=listOf(request,builder),smali="""
        invoke-virtual {p0}, $request->l()Lam2/v;
        move-result-object v0
        invoke-virtual {v0}, Lam2/v;->i()Ljava/lang/String;
        move-result-object v1
        invoke-virtual {v0}, Lam2/v;->d()Ljava/lang/String;
        move-result-object v2
        const-string v3, "bfg.edadeal.ru"
        invoke-virtual {v3, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
        move-result v3
        if-eqz v3, :api
        const-string v3, "/api/v1/(launch|config|configure)"
        invoke-virtual {v2, v3}, Ljava/lang/String;->matches(Ljava/lang/String;)Z
        move-result v3
        if-nez v3, :minimize
        return-void
        :api
        const-string v3, "api.edadeal.ru"
        invoke-virtual {v3, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
        move-result v3
        if-eqz v3, :done
        const-string v3, "/api/(bfg/api/v1/(launch|config|configure)|suggest/suggest)"
        invoke-virtual {v2, v3}, Ljava/lang/String;->matches(Ljava/lang/String;)Z
        move-result v3
        if-nez v3, :minimize
        invoke-virtual {p0}, $request->h()Ljava/lang/String;
        move-result-object v1
        const-string v3, "GET"
        invoke-virtual {v3, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
        move-result v3
        if-eqz v3, :done
        const-string v3, "/api/teleport/api"
        invoke-virtual {v3, v2}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
        move-result v3
        if-eqz v3, :lists
        invoke-virtual {v0}, Lam2/v;->k()$urlBuilder
        move-result-object v0
        $removeId
        invoke-virtual {v0}, $urlBuilder->h()Lam2/v;
        move-result-object v0
        invoke-virtual {p1, v0}, $builder->u(Lam2/v;)$builder
        goto :minimize
        :lists
        const-string v3, "/api/(search|storyteller|mosaic|dundee|kobal)/.+"
        invoke-virtual {v2, v3}, Ljava/lang/String;->matches(Ljava/lang/String;)Z
        move-result v3
        if-eqz v3, :done
        :minimize
        $omit
        :done
        return-void
    """)
    // Keep the original request in p2 until the final builder is ready.
    chain.replaceInstruction(89, "move-result-object v0")
    chain.addInstructions(90,"invoke-static {p2, v0}, Lai/b;->privacyCatalog("+request+builder+")V\nmove-object p2, v0")
}

// The fallback configuration client has a separate switch for ad parameters
// and three auction headers. Its geo and account branches use different fields.
private fun disableLegacyAds() {
    val cls=mutableClassDefBy("Lqi/b;")
    for (name in listOf("e","f")) {
        val m=cls.methods.single{it.name==name}
        val ins=m.implementation!!.instructions
        val index=ins.indices.single { (ins[it] as? ReferenceInstruction)?.reference?.toString()=="Lqi/b;->e:Z" }
        val flag=ins[index]
        check(flag.opcode==com.android.tools.smali.dexlib2.Opcode.IGET_BOOLEAN &&
            (flag as ReferenceInstruction).reference.toString()=="Lqi/b;->e:Z")
        val dest=(flag as com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction).registerA
        val expected=if(name=="e") 0 else m.implementation!!.registerCount-2
        check(dest==expected && ins[index+1].opcode==com.android.tools.smali.dexlib2.Opcode.IF_EQZ)
        check((ins[index + (if(name=="e") 2 else 5)] as ReferenceInstruction).reference.toString()==
            if(name=="e") "ads" else "X-App-Open-Ad-Bidder-Token")
        m.replaceInstruction(index,"const/4 v$dest, 0x0")
    }
}
