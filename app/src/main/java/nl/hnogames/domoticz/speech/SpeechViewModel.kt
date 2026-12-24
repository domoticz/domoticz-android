package nl.hnogames.domoticz.speech

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import nl.hnogames.domoticz.triggers.routine.FiringPath
import nl.hnogames.domoticz.triggers.routine.Observed
import nl.hnogames.domoticz.triggers.routine.RoutineSideEffects
import nl.hnogames.domoticz.BuildConfig
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerServer
import nl.hnogames.domoticz.triggers.TriggerSwitchRules
import nl.hnogames.domoticz.ui.triggers.TriggerMasterPrefs
import nl.hnogames.domoticz.triggers.run.RunListener
import nl.hnogames.domoticz.triggers.run.RunReport
import nl.hnogames.domoticz.triggers.run.MemberReport
import nl.hnogames.domoticz.triggers.run.MemberResult
import nl.hnogames.domoticz.triggers.run.SequentialRunner
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineDispatcher
import nl.hnogames.domoticz.triggers.routine.LonePhrase
import nl.hnogames.domoticz.triggers.routine.RoutinePhrases
import nl.hnogames.domoticz.triggers.routine.RoutineSave
import nl.hnogames.domoticz.triggers.routine.TodaysStarts
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters
import java.util.UUID
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.QueuedRun
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineRunLog
import nl.hnogames.domoticz.triggers.routine.RoutineRunRecord
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.ui.device.DeviceCategory
import nl.hnogames.domoticz.ui.device.DeviceJson
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.triggers.RoutineTexts
import nl.hnogames.domoticz.ui.triggers.TriggerRepository
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticz.widgets.WidgetDeadline
import java.util.Locale

/**
 * Owns the recognizer of the speech sheet, so listening survives a rotation, and runs the command that was heard
 * (or chosen). Main thread only, except the interpreting of what was heard, which runs on [VoiceWork]. A sent command raises
 * [sent] once; the sheet turns it into the page refresh. The state that the user can still act on is kept in [handle]
 * (see [SpeechSaved]); a command is sent only for a recognizer result or a tap, never for a restored state.
 */
class SpeechViewModel(private val app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app) {
    private val _state = MutableLiveData<SpeechUiState>(SpeechSaved.decode(handle.get<String>(SpeechSaved.KEY)))
    private val _level = MutableLiveData(0f)
    private val _partial = MutableLiveData("")
    private var recognizer: SpeechRecognizer? = null
    private var languageDropped = false

    /** Counts what was started; an answer of an older count (cancelled, replaced) is dropped. */
    private var gen = 0
    private var pendingWait: VoiceCatalogLoader.Wait? = null
    private var cleared = false

    /** What puts the last built-in command back, with the server it was sent to; only in memory, never saved. */
    private var pendingUndo: VoiceUndo? = null
    private var undoServerId: String? = null
    private var undoServerName: String? = null
    private val expireUndo = Runnable {
        pendingUndo = null
        post(SpeechEvent.UndoExpired)
    }

    // only touched on the VoiceWork thread
    private var index: VoiceIndex? = null

    // only touched on the main thread (the planner of a send runs there)
    private val mapper by lazy(LazyThreadSafetyMode.NONE) { DeviceUiMapper(MapperConfig()) }

    /** Capture mode (the settings record a new command): results are not matched but handed over as a phrase. */
    var captureMode = false

    val state: LiveData<SpeechUiState> = _state
    val level: LiveData<Float> = _level
    val partial: LiveData<String> = _partial

    private val _sent = MutableLiveData(false)

    /** True from the moment a command was sent until the sheet has taken it with [consumeSent]. */
    val sent: LiveData<Boolean> = _sent

    private var routineToken = 0

    /** The routine message that was read out, so a rotation does not say it again. */
    var spoken: String? = null

    /** The room run in progress. */
    private var roomRun: SequentialRunner<VoiceMultiStep>? = null

    fun consumeSent() {
        _sent.value = false
    }

    val current: SpeechUiState get() = _state.value ?: SpeechUiState.Idle

    /** The enabled commands, in the order of the settings. */
    fun commands(): List<SpeechInfo> = starts().shownPhrases().orEmpty().filter { it.isEnabled }

    /** Whether phrases of routines are missing because the routines cannot be read. */
    fun routinesUnreadable(): Boolean = starts().routinesUnreadable()

    private fun starts() = TodaysStarts.index(app, SharedPrefUtil(app))

    private fun phrases(): List<SpeechInfo>? = starts().phrases()

    /** The routines whose phrase may be a part of a sentence with several commands. */
    private fun lonePhrases(): List<LonePhrase> = runCatching {
        RoutinePhrases.lone(RoutineStore.of(app), UsefulBits.getDisplayLocale(app))
    }.getOrDefault(emptyList())

    private fun setState(s: SpeechUiState) {
        _state.value = s
        handle[SpeechSaved.KEY] = SpeechSaved.encode(s)
    }

    private fun post(event: SpeechEvent) {
        setState(SpeechReducer.reduce(current, event))
    }

    /** A new start of something: what was waited for is dropped. */
    private fun bump() {
        dropUndo()
        gen++
        pendingWait?.cancel()
        pendingWait = null
    }

    /** The dialog for the phrase is shown: the offer is kept, should the process die meanwhile. */
    fun saving(): VoiceSaveOffer? {
        val offer = (current as? SpeechUiState.Sent)?.save ?: return null
        handle[SAVE_KEY] = VoiceSaveAs.encode(offer)
        return offer
    }

    /**
     * The phrase the user confirmed in the dialog. Stores a voice trigger as the add flow does; sends nothing. The phrase
     * is checked against the catalog off the main thread; it is also stored when the sheet was closed meanwhile.
     */
    fun saveAs(raw: String) {
        val offer = VoiceSaveAs.decode(handle.remove<String>(SAVE_KEY)) ?: return
        val ctx = localized()
        val g = gen
        post(SpeechEvent.SaveStarted)
        fun refuse(text: Int, vararg args: Any) = saveDone(g, offer, ctx.getString(text, *args), saved = false)
        val repo = TriggerRepository.create(app)
        val rows = runCatching { repo.rows(TriggerKind.SPEECH) }.getOrNull() ?: return refuse(R.string.speech_save_as_failed)
        val claimed = routinePhrases() ?: return refuse(R.string.speech_save_as_no_routines)
        withSaveRules(ctx, offer.serverId, { it to it.check(raw, offer, rows, claimed) }) { checked ->
            val (rules, result) = checked ?: return@withSaveRules refuse(R.string.speech_save_as_unchecked)
            when (result) {
                is VoiceSaveCheck.Exists -> refuse(R.string.speech_save_as_exists, result.phrase)
                is VoiceSaveCheck.Unusable -> saveDone(
                    g, offer, ctx.getString(R.string.speech_save_as_unusable, result.phrase), saved = false,
                    toast = ctx.getString(R.string.speech_save_as_unusable_toast),
                )
                is VoiceSaveCheck.Ok -> {
                    // another save or a routine may have taken the phrase while it was checked
                    val now = routinePhrases() ?: return@withSaveRules refuse(R.string.speech_save_as_no_routines)
                    val taken = runCatching { rules.taken(result.entry.id, repo.rows(TriggerKind.SPEECH), now) }
                        .getOrElse { return@withSaveRules refuse(R.string.speech_save_as_failed) }
                    if (taken != null) refuse(R.string.speech_save_as_exists, taken)
                    else store(g, offer, result.entry, repo, ctx)
                }
            }
        }
    }

    private fun store(g: Int, offer: VoiceSaveOffer, entry: SpeechInfo, repo: TriggerRepository, ctx: Context) {
        if (RoutineStarters.OWN_STARTERS) {
            val normalize = SpeechMatcher("", "", UsefulBits.getDisplayLocale(app))::normalize
            val routine = RoutinePhrases.routine(entry, normalize(entry.id), UUID.randomUUID().toString())
            // the store checks under its own lock that no routine took the phrase meanwhile
            val result = RoutineSideEffects.of(app).around {
                runCatching {
                    RoutineStore.of(app).saveEdited(routine, null, schema2 = true, shareStarters = true, normalize = normalize)
                }.getOrNull()
            }
            if (result !is RoutineSave.Saved) {
                val note = when (result) {
                    RoutineSave.SourceUsed -> ctx.getString(R.string.speech_save_as_exists, entry.id)
                    RoutineSave.OldTrigger -> ctx.getString(R.string.routine_old_trigger)
                    else -> ctx.getString(R.string.speech_save_as_failed)
                }
                saveDone(g, offer, note, saved = false)
                return
            }
        } else if (runCatching { repo.add(TriggerKind.SPEECH, entry) }.isFailure) {
            saveDone(g, offer, ctx.getString(R.string.speech_save_as_failed), saved = false)
            return
        }
        var note = ctx.getString(R.string.speech_save_as_done, entry.id, offer.word)
        var toast = note
        // the master switch, as the add flow of the hub turns it on
        if (!TriggerMasterPrefs.isOn(app, TriggerKind.SPEECH)) {
            val verdict = TriggerSwitchRules.verdict(
                TriggerKind.SPEECH, EntitlementRepository.isPremium(), true,
                PermissionGate.isUsable(app, Feature.SPEECH), true,
            )
            if (verdict == TriggerSwitchRules.Verdict.ALLOW) {
                TriggerMasterPrefs.set(app, TriggerKind.SPEECH, true)
                repo.masterChanged(TriggerKind.SPEECH, true)
            } else {
                note += " " + ctx.getString(R.string.speech_save_as_off)
                toast = ctx.getString(R.string.speech_save_as_off_toast)
            }
        }
        saveDone(g, offer, note, saved = true, toast = toast)
    }

    /**
     * Shows what became of a save in the sheet it came from. When that sheet is gone or shows something newer, it is
     * told as a [toast], which Android 12 and up cuts off after two lines.
     */
    private fun saveDone(g: Int, offer: VoiceSaveOffer, note: String, saved: Boolean, toast: String = note) {
        if (!cleared && g == gen && (current is SpeechUiState.Sent || current == SpeechUiState.Idle))
            post(SpeechEvent.Saved(offer, note, saved))
        else Toast.makeText(app, toast, Toast.LENGTH_LONG).show()
    }

    /** The phrases routines use; null when that cannot be told. */
    private fun routinePhrases(): Set<String>? = runCatching {
        val store = RoutineStore.of(app)
        if (store.cannotTell()) return@runCatching null
        val used = store.usedSources(TriggerKind.SPEECH)
        // with phrases of their own, routines also answer to names no source holds
        if (RoutineStarters.OWN_STARTERS) used + RoutinePhrases.all(routines()) else used
    }.getOrNull()

    private fun routines(): List<Routine> = runCatching {
        (RoutineStore.of(app).list() as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>().map { it.routine }
    }.getOrDefault(emptyList())

    /**
     * Runs [work] off the main thread with the rules for the catalog of [serverId] and gives [use] the outcome on the main
     * thread, null when that catalog cannot be read.
     */
    private fun <T : Any> withSaveRules(ctx: Context, serverId: String?, work: (VoiceSaveAs) -> T?, use: (T?) -> Unit) {
        val locale = UsefulBits.getDisplayLocale(app)
        val grammar = grammar(ctx, locale)
        val questions = questions(ctx, locale)
        VoiceCatalogLoader.get(app) { catalog ->
            if (catalog == null || catalog.serverId != serverId) {
                use(null)
                return@get
            }
            VoiceWork.executor.execute {
                val outcome = runCatching {
                    work(
                        VoiceSaveAs(
                            ctx.getString(R.string.button_state_on), ctx.getString(R.string.button_state_off), grammar, locale,
                            SpeechMatcher("", "", locale)::normalize, indexOf(catalog, locale),
                            ctx.getString(R.string.speech_tpl_and),
                        ) { questions.read(listOf(it)) != null }
                    )
                }.getOrNull()
                VoiceWork.main.post { use(outcome) }
            }
        }
    }

    /** The context of the display locale, for texts the sheet shows that the model also puts in a state. */
    fun textContext(): Context = localized()

    /** The undo is gone: it was not taken in time, or something new started. */
    private fun dropUndo() {
        VoiceWork.main.removeCallbacks(expireUndo)
        if (pendingUndo != null) {
            pendingUndo = null
            post(SpeechEvent.UndoExpired)
        }
    }

    private fun undoWindow(): Long {
        val recommended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            (app.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
                ?.getRecommendedTimeoutMillis(VoiceUndoPlan.WINDOW_MS.toInt(), AccessibilityManager.FLAG_CONTENT_CONTROLS)?.toLong()
        else null
        return VoiceUndoPlan.window(recommended ?: VoiceUndoPlan.WINDOW_MS)
    }

    private fun localized(): Context {
        val conf = Configuration(app.resources.configuration)
        conf.setLocale(UsefulBits.getDisplayLocale(app))
        return app.createConfigurationContext(conf)
    }

    /** Starts listening, unless a command is being sent or listening is on already. */
    fun start() {
        val s = current
        if (s.busy || s is SpeechUiState.Listening || s is SpeechUiState.Processing) return
        bump()
        languageDropped = false
        if (!captureMode && SharedPrefUtil(app).isSpeechTemplatesEnabled) VoiceCatalogLoader.prefetch(app)
        listen()
    }

    private fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            destroy()
            post(SpeechEvent.NoRecognizer)
            return
        }
        if (!PermissionGate.isUsable(app, Feature.SPEECH)) {
            destroy()
            post(SpeechEvent.NoPermission)
            return
        }
        destroy()
        _partial.value = ""
        _level.value = 0f
        val rec = SpeechRecognizer.createSpeechRecognizer(app)
        recognizer = rec
        rec.setRecognitionListener(Listener(rec))
        post(SpeechEvent.Start)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        if (!languageDropped)
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, UsefulBits.getDisplayLocale(app).toLanguageTag())
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        rec.startListening(intent)
    }

    /** The mic button: stops a running recognition, starts one otherwise. */
    fun toggleListening() {
        val s = current
        if (s is SpeechUiState.Listening || s is SpeechUiState.Processing) cancel() else start()
    }

    /** Ends a running recognition (also on its way to a result) and goes to Idle. A command in flight goes on. */
    fun cancel() {
        bump()
        destroy()
        _level.value = 0f
        _partial.value = ""
        post(SpeechEvent.Cancel)
    }

    /** Back from the settings: listens again when the permission or the recognizer is there now. */
    fun recheck() {
        val ready = when (current) {
            is SpeechUiState.NoPermission -> PermissionGate.isUsable(app, Feature.SPEECH)
            is SpeechUiState.Unavailable -> SpeechRecognizer.isRecognitionAvailable(app)
            else -> false
        }
        if (ready) {
            setState(SpeechUiState.Idle)
            start()
        }
    }

    private fun destroy() {
        val rec = recognizer ?: return
        recognizer = null
        try {
            rec.setRecognitionListener(null)
            rec.cancel()
            rec.destroy()
        } catch (e: Exception) {
            // already gone
        }
    }

    /** Runs a command chosen by hand: the chips. */
    fun run(info: SpeechInfo, action: SpeechAction = SpeechAction.TOGGLE) {
        if (current.busy) return
        bump()
        destroy()
        _level.value = 0f
        _partial.value = ""
        post(SpeechEvent.Run(info.name.orEmpty(), action))
        send(info, action)
    }

    /** Runs the [index]th choice of what is asked. Reads the state as it is now, so a rotation cannot send a stale list. */
    fun choose(index: Int) {
        (current as? SpeechUiState.Which)?.let {
            chooseAnswer(it, index)
            return
        }
        val asking = current as? SpeechUiState.Asking ?: return
        if (asking.checking) return
        val choice = asking.choices.getOrNull(index) ?: return
        val value = asking.value
        val action: VoiceAction = when (asking.intent) {
            VoiceIntent.ON -> VoiceAction.On
            VoiceIntent.OFF -> VoiceAction.Off
            // the family of the choice settles a SET; it is checked again when the device is fetched
            VoiceIntent.LEVEL, VoiceIntent.SETPOINT, VoiceIntent.SET ->
                VoiceAction.Value(asking.intent, value ?: return)
        }
        bump()
        destroy()
        _level.value = 0f
        _partial.value = ""
        spoken = null
        val scope = choice.scope
        if (scope != null) {
            chooseRoom(asking, choice, scope, action == VoiceAction.On)
            return
        }
        post(SpeechEvent.Run(choice.name, if (action == VoiceAction.Off) SpeechAction.OFF else SpeechAction.ON, value?.display()))
        sendTemplate(VoiceStep(choice.key, choice.name, action), asking.serverId, asking.serverName, asking.heard)
    }

    private fun chooseAnswer(which: SpeechUiState.Which, index: Int) {
        val choice = which.choices.getOrNull(index) ?: return
        val g = start(which.heard)
        // the family is taken from the catalog as it is now
        pendingWait = VoiceCatalogLoader.get(app) { catalog ->
            if (g != gen || cleared) return@get
            val candidate = catalog?.takeIf { it.serverId == which.serverId }
                ?.let { c -> (c.candidates + c.sensors).firstOrNull { it.key == choice.key } }
            if (candidate == null) show(which.heard, R.string.speech_ask_unread, choice.name)
            else read(g, which.heard, VoiceAskAgain(which.subject, choice.key, choice.name, candidate.family, which.serverId, which.serverName))
        }
    }

    /** Reads the answered device once more. */
    fun askAgain() {
        val answer = current as? SpeechUiState.Answer ?: return
        val again = answer.again ?: return
        read(start(answer.heard), answer.heard, again)
    }

    private fun start(heard: String): Int {
        bump()
        destroy()
        spoken = null
        post(SpeechEvent.Question(SpeechUiState.Reading(heard)))
        return gen
    }

    private fun show(heard: String, text: Int, vararg args: Any) =
        post(SpeechEvent.Question(SpeechUiState.Answer(heard, localized().getString(text, *args))))

    private fun refusedText(reason: VoiceRefusal) =
        if (reason == VoiceRefusal.PROTECTED) R.string.speech_ask_refused_protected else R.string.speech_ask_refused_lock

    /** Answers a question. It only ever reads: nothing on this path can send a command. */
    private fun answer(asked: VoiceAsked, locale: Locale, fillers: String) {
        spoken = null
        post(SpeechEvent.Question(SpeechUiState.Reading(asked.heard)))
        val g = gen
        pendingWait = VoiceCatalogLoader.get(app) { catalog ->
            if (g != gen || cleared) return@get
            if (catalog == null) {
                show(asked.heard, R.string.speech_ask_no_server)
                return@get
            }
            VoiceWork.executor.execute {
                val target = runCatching {
                    VoiceAnswer.find(asked.parses, catalog, fillers.split('|').toSet(), locale)
                }.getOrDefault(VoiceTarget.None)
                VoiceWork.main.post {
                    if (g != gen || cleared) return@post
                    when (target) {
                        is VoiceTarget.Read -> target.candidate.let {
                            read(
                                g, asked.heard,
                                VoiceAskAgain(target.subject, it.key, it.name, it.family, catalog.serverId, catalog.serverName),
                            )
                        }
                        is VoiceTarget.Choose -> post(
                            SpeechEvent.Question(
                                SpeechUiState.Which(
                                    asked.heard, target.subject, target.candidates.map { VoiceChoice(it.key, it.name) },
                                    catalog.serverId, catalog.serverName, target.more,
                                )
                            )
                        )
                        is VoiceTarget.Refused -> show(asked.heard, refusedText(target.reason), target.name)
                        VoiceTarget.None -> show(asked.heard, R.string.speech_ask_no_match)
                    }
                }
            }
        }
    }

    private fun read(g: Int, heard: String, what: VoiceAskAgain) {
        VoiceAnswerReader.read(app, what.serverId, what.serverName, what.key.idx) { read ->
            if (g != gen || cleared) return@read
            val ctx = localized()
            // checked again on the device as it is now
            val refused = read?.let { VoiceSendGuard.refusal(it.device) }
            val reading = if (read == null || refused != null) null else VoiceAnswer.read(
                DeviceJson.parse(read.device.jsonObject), read.units, what.subject, what.family, read.device.levelNames,
                read.serverTime,
            )
            val text = when {
                refused != null -> ctx.getString(refusedText(refused), what.name)
                reading is VoiceReading.Value -> ctx.getString(
                    R.string.speech_ask_answer, what.name, VoiceAnswerTexts.value(ctx, reading, UsefulBits.getDisplayLocale(app)),
                )
                reading == VoiceReading.Unreachable -> ctx.getString(R.string.speech_ask_unreachable, what.name)
                else -> ctx.getString(R.string.speech_ask_unread, what.name)
            }
            val age = (reading as? VoiceReading.Value)?.ageMinutes?.let { VoiceAnswerTexts.age(ctx, it) }
            post(SpeechEvent.Question(SpeechUiState.Answer(heard, text, age, what.takeIf { refused == null })))
        }
    }

    /**
     * A chosen room is planned again from the catalog as it is now (also after a killed process), and only switched when
     * it still is that room of that server with the members that were offered. Nothing else is chosen while it is read.
     */
    private fun chooseRoom(asking: SpeechUiState.Asking, choice: VoiceChoice, scope: VoiceRoomScope, on: Boolean) {
        val g = gen
        val locale = UsefulBits.getDisplayLocale(app)
        post(SpeechEvent.RoomChecking)
        pendingWait = VoiceCatalogLoader.get(app) { catalog ->
            if (g != gen || cleared || current !is SpeechUiState.Asking) return@get
            val room = catalog?.takeIf { it.serverId == asking.serverId }?.rooms?.firstOrNull {
                it.idx == choice.key.idx && VoiceText.fold(it.name, locale) == VoiceText.fold(choice.name, locale)
            }
            val plan = if (catalog != null && room != null) VoiceRooms.plan(catalog, room, scope, on) else null
            post(SpeechEvent.RoomChosen(choice.name, plan, on))
            if (plan is VoiceRoomPlan.Ready && current is SpeechUiState.SendingMany) startSteps(roomSteps(plan), plan.skipped, asking.serverId, asking.serverName)
        }
    }

    /** Runs the commands of the sentence that the sheet shows. A second tap finds another state and does nothing. */
    fun runSeveral() {
        val several = current as? SpeechUiState.Several ?: return
        bump()
        destroy()
        val event = severalTapped(several, lonePhrases())
        post(event)
        if (event == SpeechEvent.RunSeveral) startSteps(several.steps, several.skipped, several.serverId, several.serverName)
    }

    private fun roomSteps(plan: VoiceRoomPlan.Ready) = plan.steps.map { VoiceMultiStep(it, plan.room.idx, plan.scope) }

    /**
     * Switches one after another on the server of the catalog, whatever server is active by then. The run belongs to this
     * model, so it goes on over a rotation; it is not stored, so a killed process never sends again.
     */
    private fun startSteps(steps: List<VoiceMultiStep>, skippedBefore: Int, serverId: String?, serverName: String?) {
        spoken = null
        val locale = UsefulBits.getDisplayLocale(app)
        val bounds = setpointBounds(serverId, serverName)
        var changed = false
        val runner = SequentialRunner<VoiceMultiStep>(
            steps,
            SystemClock::elapsedRealtime,
            { delay, task ->
                val timer = Runnable(task)
                VoiceWork.main.postDelayed(timer, delay)
                val cancel = { VoiceWork.main.removeCallbacks(timer) }
                cancel
            },
            { planned, timeoutMs, callback ->
                val step = planned.step
                var decision: VoiceSendDecision? = null
                var alreadySo = false
                var found = true
                var blocked: SceneBlock? = null
                TriggerExecutor.runPlanned(
                    app, TriggerKind.SPEECH, TriggerEvent.FIRE, VoiceSend.target(step.key, serverId, serverName), timeoutMs,
                    { device ->
                        val model = mapper.fromDevice(device)
                        alreadySo = step.action !is VoiceAction.Value && device.statusBoolean == (step.action == VoiceAction.On)
                        val facts = VoiceDeviceFacts.of(model)
                        val room = planned.roomIdx
                        val scope = planned.scope
                        // a member of a room is also checked to still be one
                        (if (room != null && scope != null)
                            VoiceRooms.decideMember(device, step, room, scope, facts, model.category == DeviceCategory.LIGHT, locale)
                        else VoiceSend.decide(device, step.key, step.name, step.action, facts, bounds, locale)
                        ).also { decision = it }.let(VoiceSend::stepOf)
                    },
                    onNoDevice = { found = false },
                    // a step can be a scene or a group: its members are held to the same rules as for one command
                    onBlockedMember = { blocked = it },
                ) { outcome, _ ->
                    if (decision === VoiceSendDecision.Changed || !found) changed = true
                    callback(VoiceRoomRun.memberResult(outcome, decision, alreadySo, found, blocked))
                }
            },
            VoiceRoomRun.LIMITS,
        )
        roomRun = runner
        runner.start(object : RunListener<VoiceMultiStep> {
            override fun onProgress(report: MemberReport<VoiceMultiStep>, done: Int, total: Int) = post(SpeechEvent.RoomProgress(done))

            override fun onFinished(report: RunReport<VoiceMultiStep>) {
                roomRun = null
                val members = report.members.map { MemberReport(it.member.step, it.result) }
                val result = VoiceRoomRun.result(RunReport(members, report.end), skippedBefore)
                if (changed) VoiceCatalogLoader.invalidate()
                post(SpeechEvent.RoomDone(result))
                if (result.mayHaveChanged) _sent.value = true
            }
        })
    }

    /** The device being switched is finished, no other one is started. */
    fun stopRoom() {
        val runner = roomRun ?: return
        runner.stop()
        post(SpeechEvent.RoomStop)
    }

    private fun send(info: SpeechInfo, action: SpeechAction) {
        val time = System.currentTimeMillis()
        val normalize = SpeechMatcher("", "", UsefulBits.getDisplayLocale(app))::normalize
        // what waits in each queue, read before this phrase joins it
        val runLog = RoutineRunLog.of(app)
        val queued = (runCatching { RoutineStore.of(app).list() }.getOrNull() as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>().associate { it.routine.id to runLog.queued(it.routine.id) }
        SpeechRun.send(
            info, normalize,
            // the dispatch reads the store again and fails closed when it cannot be read
            claimed = { runCatching { RoutineStore.of(app).usedSources(TriggerKind.SPEECH) }.getOrDefault(emptySet()) },
            dispatch = { key ->
                FiringPath.pick(
                    RoutineStarters.OWN_STARTERS,
                    // starts only routines and never lets the phrase's own action run
                    { RoutineDispatcher.start(app, Observed.Speech(key.orEmpty()), TriggerEvent.FIRE, time, action) },
                    { RoutineDispatcher.dispatch(app, TriggerKind.SPEECH, key, TriggerEvent.FIRE, time, action) },
                )
            },
            ownMayFire = { it.ownMayFire },
            follow = { routines, key -> followRoutines(key.orEmpty(), routines.routineIds, routines.unknown, time, action, queued) },
            own = { key -> sendOwn(info, action, key) },
        )
    }

    /** The phrase's own stored action. */
    private fun sendOwn(info: SpeechInfo, action: SpeechAction, key: String?) {
        val ctx = localized()
        val texts = SpeechSendTexts(ctx.getString(R.string.speech_refused_lock), ctx.getString(R.string.trigger_server_missing))
        var blocked: SceneBlock? = null
        TriggerExecutor.runPlanned(
            app, TriggerKind.SPEECH, TriggerEvent.FIRE, SpeechSend.target(info, key), WidgetDeadline.TOTAL_MS,
            { device -> SpeechSend.plan(device, action, info.value, info.isSceneOrGroup) },
            onBlockedMember = { blocked = it },
        ) { outcome, reason ->
            val event = blocked?.let(::blockedEvent) ?: SpeechSend.event(outcome, reason, texts)
            post(event)
            if (event == SpeechEvent.SendOk) _sent.value = true
        }
    }

    /** Says what becomes of the routines the phrase asked for, until they are done or [RoutineVoice.WAIT_MS] passed. */
    private fun followRoutines(
        source: String, ids: List<String>, unknown: Boolean, time: Long, spoken: SpeechAction, queued: Map<String, QueuedRun?>,
    ) {
        val token = ++routineToken
        val ctx = localized()
        val stored = (RoutineStore.of(app).list() as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>().map { it.routine }
        if (ids.isEmpty()) {
            val own = RoutineStarters.OWN_STARTERS
            val off = RoutineVoice.off(stored, source, own, SpeechMatcher("", "", UsefulBits.getDisplayLocale(app))::normalize)
            val message = when {
                unknown -> ctx.getString(RoutineVoice.Status.UNKNOWN.text)
                off.isEmpty() -> ctx.getString((if (own) RoutineVoice.Status.NONE else RoutineVoice.Status.HELD).text)
                else -> off.joinToString("\n") { ctx.getString(RoutineVoice.Status.OFF.text, it.name) }
            }
            post(SpeechEvent.Routine(message, RoutineTone.PROBLEM))
            return
        }
        val log = RoutineRunLog.of(app)
        val routines = stored.associateBy { it.id }
        // the runs are started on this thread, so none of them has begun yet
        val statuses = ids.associateWith { RoutineVoice.atStart(time, log.accepted(it), log.last(it), spoken, queued[it]) }.toMutableMap()
        val until = SystemClock.elapsedRealtime() + RoutineVoice.WAIT_MS
        fun show() {
            val message = ids.joinToString("\n") { routineText(ctx, routines[it], statuses.getValue(it), log.last(it)) }
            post(SpeechEvent.Routine(message, RoutineVoice.tone(statuses.values)))
        }

        val poll = object : Runnable {
            override fun run() {
                if (cleared || token != routineToken || current !is SpeechUiState.Routine) return
                val late = SystemClock.elapsedRealtime() >= until
                var changed = false
                for (id in ids) {
                    if (statuses.getValue(id) != RoutineVoice.Status.STARTED) continue
                    val record = log.last(id)
                    val next = RoutineVoice.result(time, record) ?: if (late) RoutineVoice.late(time, record) else continue
                    statuses[id] = next
                    changed = true
                }
                if (changed) show()
                if (RoutineVoice.Status.STARTED in statuses.values) VoiceWork.main.postDelayed(this, RoutineVoice.POLL_MS)
                else if (RoutineVoice.Status.DONE in statuses.values) _sent.value = true
            }
        }
        show()
        VoiceWork.main.postDelayed(poll, RoutineVoice.POLL_MS)
    }

    private fun routineText(ctx: Context, routine: Routine?, status: RoutineVoice.Status, record: RoutineRunRecord?): String {
        val name = routine?.name.orEmpty()
        if (status != RoutineVoice.Status.NOT_MATCHED && status != RoutineVoice.Status.UNREADABLE)
            return ctx.getString(status.text, name)
        val checks = record?.blocked.orEmpty().mapNotNull { routine?.checks?.getOrNull(it) }
        return if (checks.isEmpty()) ctx.getString(RoutineVoice.withoutChecks(status), name)
        else ctx.getString(status.text, name, RoutineTexts.onlyIf(ctx, checks))
    }

    /** A command made from a template: the device is fetched, checked against what was heard, and only then sent. */
    private fun sendTemplate(step: VoiceStep, serverId: String?, serverName: String?, heard: String) {
        val ctx = localized()
        val texts = VoiceSendTexts(
            ctx.getString(R.string.speech_refused_lock), ctx.getString(R.string.speech_refused_protected),
            ctx.getString(R.string.speech_tpl_changed), ctx.getString(R.string.trigger_server_missing),
        )
        val locale = UsefulBits.getDisplayLocale(app)
        val bounds = setpointBounds(serverId, serverName)
        var decision: VoiceSendDecision? = null
        var blocked: SceneBlock? = null
        TriggerExecutor.runPlanned(
            app, TriggerKind.SPEECH, TriggerEvent.FIRE, VoiceSend.target(step.key, serverId, serverName), WidgetDeadline.TOTAL_MS,
            { device ->
                VoiceSend.decide(device, step.key, step.name, step.action, VoiceDeviceFacts.of(mapper.fromDevice(device)), bounds, locale)
                    .also { decision = it }.let(VoiceSend::stepOf)
            },
            onBlockedMember = { blocked = it },
        ) { outcome, reason ->
            val event = blocked?.let(::blockedEvent) ?: VoiceSend.event(outcome, reason, decision, texts) { invalidText(ctx, it) }
            val undo = (decision as? VoiceSendDecision.Send)?.undo
            if (event == SpeechEvent.SendOk && undo != null && !cleared) {
                // the window runs from the answer of the server
                val window = undoWindow()
                pendingUndo = undo
                undoServerId = serverId
                undoServerName = serverName
                VoiceWork.main.removeCallbacks(expireUndo)
                VoiceWork.main.postDelayed(expireUndo, window)
                post(SpeechEvent.SendOkUndo(SystemClock.elapsedRealtime() + window))
            } else post(event)
            // the hub's premium gate
            if (event == SpeechEvent.SendOk && !cleared && (!BuildConfig.NEW_VERSION || EntitlementRepository.isPremium())) {
                val g = gen
                withSaveRules(ctx, serverId, { it.offer(heard, step, serverId, serverName) }) { offer ->
                    if (g == gen && !cleared) offer?.let { post(SpeechEvent.SaveOffer(it)) }
                }
            }
            if (decision === VoiceSendDecision.Changed) VoiceCatalogLoader.invalidate()
            if (event == SpeechEvent.SendOk) _sent.value = true
        }
    }

    /**
     * Takes the last built-in command back, once, while the window of the sheet is open. The device is fetched again and only put
     * back when it is still the one that was changed and still as the command left it (see [VoiceUndoPlan.decide]).
     */
    fun undo() {
        val s = current as? SpeechUiState.Sent ?: return
        val until = s.undoUntil ?: return
        val undo = pendingUndo ?: return
        if (SystemClock.elapsedRealtime() >= until) return
        pendingUndo = null
        VoiceWork.main.removeCallbacks(expireUndo)
        post(SpeechEvent.UndoStart)
        val ctx = localized()
        val texts = VoiceSendTexts(
            ctx.getString(R.string.speech_refused_lock), ctx.getString(R.string.speech_refused_protected),
            ctx.getString(R.string.speech_undo_changed), ctx.getString(R.string.trigger_server_missing),
        )
        val locale = UsefulBits.getDisplayLocale(app)
        var decision: VoiceSendDecision? = null
        var blocked: SceneBlock? = null
        TriggerExecutor.runPlanned(
            app, TriggerKind.SPEECH, TriggerEvent.FIRE, VoiceSend.target(undo.key, undoServerId, undoServerName), WidgetDeadline.TOTAL_MS,
            { device ->
                VoiceUndoPlan.decide(device, undo, VoiceDeviceFacts.of(mapper.fromDevice(device)), locale)
                    .also { decision = it }.let(VoiceSend::stepOf)
            },
            onBlockedMember = { blocked = it },
        ) { outcome, reason ->
            val event = blocked?.let(::blockedEvent) ?: VoiceSend.event(outcome, reason, decision, texts) { "" }
            post(event)
            if (event == SpeechEvent.SendOk) _sent.value = true
        }
    }

    /**
     * The temperature set preferences of the unit of the server the command goes to (the one of the catalog, resolved as the
     * executor does), not of the active one; main thread, as the setpoint control of the detail sheet reads them.
     */
    private fun setpointBounds(serverId: String?, serverName: String?): VoiceSetpointBounds {
        val sign = runCatching {
            val util = StaticHelper.getServerUtil(app)
            val found = TriggerExecutor.resolveServer(util.serverList, serverId, serverName, util.activeServer) as? TriggerServer.Found
            (found?.server ?: util.activeServer).getConfigInfo(app)?.tempSign
        }.getOrNull().orEmpty().ifEmpty { "C" }
        val prefs = SharedPrefUtil(app)
        return VoiceSetpointBounds(prefs.getTemperatureSetMin(sign).toDouble(), prefs.getTemperatureSetMax(sign).toDouble())
    }

    private fun blockedEvent(block: SceneBlock): SpeechEvent = SpeechEvent.SendFailed(
        localized().getString(
            when (block) {
                SceneBlock.GUARDED -> R.string.speech_refused_scene
                SceneBlock.UNREADABLE -> R.string.speech_scene_unchecked
            }
        )
    )

    private fun invalidText(ctx: Context, invalid: VoiceSendDecision.Invalid): String =
        SpeechValueTexts.of(ctx, invalid.problem, invalid.spec)

    private fun grammar(ctx: Context, locale: Locale): VoiceGrammar = VoiceTemplates.grammar(
            ctx.getString(R.string.speech_tpl_on), ctx.getString(R.string.speech_tpl_off),
            ctx.getString(R.string.speech_tpl_level), ctx.getString(R.string.speech_tpl_set), ctx.getString(R.string.speech_tpl_fillers),
            ctx.getString(R.string.button_state_on), ctx.getString(R.string.button_state_off), locale,
            VoiceTemplates.numberWords(
                ctx.getString(R.string.speech_num_ones), ctx.getString(R.string.speech_num_tens), ctx.getString(R.string.speech_num_hundred),
                ctx.getString(R.string.speech_num_point), ctx.getString(R.string.speech_num_half), ctx.getString(R.string.speech_num_and),
                ctx.getString(R.string.speech_num_minus),
            ),
            VoiceTemplates.units(ctx.getString(R.string.speech_tpl_unit_percent), ctx.getString(R.string.speech_tpl_unit_degrees)),
            ctx.getString(R.string.speech_tpl_room_lights), ctx.getString(R.string.speech_tpl_room_all),
        )

    /** What was heard matched no saved phrase: the built-in commands read it against the catalog of the server. */
    private fun interpret(matches: List<String>?, match: SpeechMatch.NotFound, ctx: Context, locale: Locale) {
        val g = gen
        val grammar = grammar(ctx, locale)
        // what a sentence with several commands needs, read on this thread
        val andWords = ctx.getString(R.string.speech_tpl_and)
        val matcher = SpeechMatcher(ctx.getString(R.string.button_state_on), ctx.getString(R.string.button_state_off), locale)
        val saved = phrases().orEmpty()
        // null when it cannot be told which phrases routines use
        val claimed = routinePhrases()
        val lone = lonePhrases()
        val questions = questions(ctx, locale)
        pendingWait = VoiceCatalogLoader.get(app) { catalog ->
            if (g != gen || cleared) return@get
            if (catalog == null) {
                post(SpeechEvent.Heard(match))
                return@get
            }
            VoiceWork.executor.execute {
                val plan = try {
                    val idx = indexOf(catalog, locale)
                    val whole = VoiceInterpreter.interpret(matches.orEmpty(), grammar, idx)
                    VoiceSplit(grammar, idx, andWords, matcher, saved, claimed, { questions.read(listOf(it)) != null }, lone)
                        .plan(matches.orEmpty(), whole)
                } catch (e: Exception) {
                    VoicePlan.None(match.heard)
                }
                val roomPlans = (plan as? VoicePlan.Ask)?.let { ask ->
                    ask.rooms.map { VoiceRooms.plan(catalog, it.room, it.scope, ask.intent == VoiceIntent.ON) }
                }.orEmpty()
                VoiceWork.main.post {
                    if (g != gen || cleared) return@post
                    post(SpeechEvent.Template(plan, match, catalog.serverId, catalog.serverName, roomPlans))
                    val room = (plan as? VoicePlan.Room)?.result as? VoiceRoomPlan.Ready
                    if (room != null && current is SpeechUiState.SendingMany) {
                        spoken = null
                        startSteps(roomSteps(room), room.skipped, catalog.serverId, catalog.serverName)
                    }
                    (current as? SpeechUiState.Sending)?.let {
                        val step = (plan as? VoicePlan.Run)?.steps?.firstOrNull() ?: return@post
                        sendTemplate(step, catalog.serverId, catalog.serverName, match.heard)
                    }
                }
            }
        }
    }

    private fun indexOf(catalog: VoiceCatalog, locale: Locale): VoiceIndex {
        val cached = index
        return if (cached != null && cached.catalog === catalog && cached.locale == locale) cached
        else VoiceIndex(catalog, locale).also { index = it }
    }

    private fun onResults(results: Bundle?) {
        bump()
        destroy()
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val ctx = localized()
        val matcher = SpeechMatcher(
            ctx.getString(R.string.button_state_on),
            ctx.getString(R.string.button_state_off),
            UsefulBits.getDisplayLocale(app)
        )
        if (captureMode) {
            val phrase = SpeechCapture.phrase(matches, matcher::normalize)
            post(SpeechEvent.Captured(phrase, SpeechCapture.exists(phrase, phrases(), matcher::normalize)))
            return
        }
        val match = matcher.match(matches, phrases())
        val locale = UsefulBits.getDisplayLocale(app)
        val route = SpeechRouting.route(
            matches, match, questions(ctx, locale), SharedPrefUtil(app).isSpeechTemplatesEnabled, matcher::normalize,
        )
        when (route) {
            is SpeechRoute.Ask -> answer(route.asked, locale, ctx.getString(R.string.speech_tpl_fillers))
            is SpeechRoute.Interpret -> interpret(route.matches, route.match, ctx, locale)
            is SpeechRoute.Heard -> {
                post(SpeechEvent.Heard(route.match))
                (current as? SpeechUiState.Sending)?.let {
                    val m = route.match as SpeechMatch.Matched
                    send(m.info, m.action)
                }
            }
        }
    }

    private fun questions(ctx: Context, locale: Locale): VoiceQuestions = VoiceQuestions.of(
        mapOf(
            VoiceSubject.TEMPERATURE to R.string.speech_ask_temperature, VoiceSubject.HUMIDITY to R.string.speech_ask_humidity,
            VoiceSubject.SETPOINT to R.string.speech_ask_setpoint, VoiceSubject.POWER to R.string.speech_ask_power,
            VoiceSubject.ENERGY to R.string.speech_ask_energy, VoiceSubject.STATE to R.string.speech_ask_state,
            VoiceSubject.LEVEL to R.string.speech_ask_level, VoiceSubject.VALUE to R.string.speech_ask_value,
        ).mapValues { ctx.getString(it.value) },
        ctx.getString(R.string.speech_ask_leads), ctx.getString(R.string.speech_tpl_fillers),
        ctx.getString(R.string.button_state_on), ctx.getString(R.string.button_state_off), locale,
    )

    private fun onError(code: Int) {
        val kind = SpeechErrors.classify(code)
        if (kind == SpeechErrorKind.LANGUAGE && !languageDropped) {
            languageDropped = true
            listen()
            return
        }
        destroy()
        post(SpeechEvent.RecognizerError(kind))
    }

    override fun onCleared() {
        cleared = true
        VoiceWork.main.removeCallbacks(expireUndo)
        pendingUndo = null
        pendingWait?.cancel()
        pendingWait = null
        roomRun?.let {
            it.stop()
            it.detach()
        }
        destroy()
    }

    /** Events of one recognizer; those of an older one (replaced or cancelled) are dropped. */
    private inner class Listener(private val owner: SpeechRecognizer) : RecognitionListener {
        private fun live() = owner === recognizer

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onRmsChanged(rmsdB: Float) {
            if (live()) _level.value = SpeechLevel.normalize(rmsdB)
        }

        override fun onEndOfSpeech() {
            if (live()) post(SpeechEvent.EndOfSpeech)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!live()) return
            _partial.value = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        }

        override fun onResults(results: Bundle?) {
            if (live()) this@SpeechViewModel.onResults(results)
        }

        override fun onError(error: Int) {
            if (live()) this@SpeechViewModel.onError(error)
        }
    }

    private companion object {
        const val SAVE_KEY = "speech_save"
    }
}
