package nl.hnogames.domoticz.ui.onboarding

import nl.hnogames.domoticz.ui.message.MessageKind
import nl.hnogames.domoticz.ui.message.AppMessages
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.google.android.material.button.MaterialButton
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.security.AppLock
import nl.hnogames.domoticz.security.HeldResult
import nl.hnogames.domoticz.onboarding.OnboardingActivity
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.ui.routines.RoutineConfirmDialog
import nl.hnogames.domoticz.ui.routines.editor.RoutineReviewActivity
import nl.hnogames.domoticz.ui.servers.CodePrompt
import nl.hnogames.domoticz.ui.servers.ConnectionTestResult
import nl.hnogames.domoticz.ui.servers.EditorNotice
import nl.hnogames.domoticz.ui.servers.ServerEditorController
import nl.hnogames.domoticz.ui.servers.ServerFormBinder
import nl.hnogames.domoticz.ui.servers.ServersActivity
import nl.hnogames.domoticz.ui.servers.TestedAddress
import nl.hnogames.domoticz.ui.servers.describe
import nl.hnogames.domoticz.ui.servers.showText
import nl.hnogames.domoticz.routines.engine.ImportWayOut
import nl.hnogames.domoticz.utils.InsetsUtil
import nl.hnogames.domoticz.utils.SharedPrefUtil

/**
 * The pages of the first start, one for each [OnboardingStep] of the [OnboardingController]. The form pages show the
 * cards of the server editor.
 */
class OnboardingFragment : Fragment() {
    private val codePrompt = CodePrompt()
    private val model: OnboardingViewModel by viewModels()
    private val controller get() = model.controller

    private lateinit var permissions: PermissionManager
    private var views: Views? = null
    private var form: ServerFormBinder? = null
    private var moreOpen = false
    private var shownStep: OnboardingStep? = null

    private val backup = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            held.hold(0, uri.toString())
            releaseHeld()
        }
    }

    /** A picked backup which waits for the app lock. */
    private var held = HeldResult()

    private fun releaseHeld() =
        held.release(AppLock.isLocked(requireContext())) { _, uri -> restore(uri.toUri()) }

    private class Views(root: View) {
        val scroll: NestedScrollView = root.findViewById(R.id.onboarding_scroll)
        val art: View = root.findViewById(R.id.onboarding_art)
        val title: TextView = root.findViewById(R.id.onboarding_title)
        val text: TextView = root.findViewById(R.id.onboarding_text)
        val addressCard: View = root.findViewById(R.id.server_card_address)
        val loginCard: View = root.findViewById(R.id.server_card_login)
        val homeCard: View = root.findViewById(R.id.server_card_home)
        val progress: View = root.findViewById(R.id.onboarding_progress)
        val result: TextView = root.findViewById(R.id.onboarding_result)
        val allow: View = root.findViewById(R.id.onboarding_allow)
        val connect: View = root.findViewById(R.id.onboarding_connect)
        val demo: View = root.findViewById(R.id.onboarding_demo)
        val restore: View = root.findViewById(R.id.onboarding_restore)
        val next: MaterialButton = root.findViewById(R.id.onboarding_next)
        val retry: View = root.findViewById(R.id.onboarding_retry)
        val changeAddress: View = root.findViewById(R.id.onboarding_change_address)
        val changeLogin: View = root.findViewById(R.id.onboarding_change_login)
        val saveAnyway: View = root.findViewById(R.id.onboarding_save_anyway)
        val damaged: View = root.findViewById(R.id.onboarding_damaged)
        val servers: View = root.findViewById(R.id.onboarding_servers)
        val noLogin: View = root.findViewById(R.id.onboarding_no_login)
        val skip: View = root.findViewById(R.id.onboarding_skip)
        val back: View = root.findViewById(R.id.onboarding_back)
    }

    /** A certificate question can keep a test waiting; say so after a while. */
    private val stillWaiting = Runnable {
        views?.result?.showText(getString(R.string.server_editor_test_waiting))
    }
    private var waiting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        moreOpen = savedInstanceState?.getBoolean(STATE_MORE) == true
        held = HeldResult(uri = savedInstanceState?.getString(STATE_HELD_URI))
        permissions = PermissionManager.forFragment(this) { feature, granted -> onPermission(feature, granted) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_onboarding_flow, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        InsetsUtil.padFullScreenForm(view)
        val v = Views(view)
        views = v
        v.connect.setOnClickListener { controller.connect() }
        v.demo.setOnClickListener { controller.tryDemo() }
        v.restore.setOnClickListener { chooseBackup() }
        v.next.setOnClickListener { controller.next() }
        v.retry.setOnClickListener { controller.test() }
        v.changeAddress.setOnClickListener { controller.changeAddress() }
        v.changeLogin.setOnClickListener { controller.changeLogin() }
        v.saveAnyway.setOnClickListener { controller.saveAnyway() }
        v.noLogin.setOnClickListener { controller.withoutLogin() }
        v.skip.setOnClickListener { controller.skip() }
        v.back.setOnClickListener { controller.back() }
        v.allow.setOnClickListener { permissions.request(Feature.LOCAL_NETWORK) }
        v.servers.setOnClickListener { startActivity(Intent(requireContext(), ServersActivity::class.java)) }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = controller.back()
        })
        RoutineConfirmDialog.listen(childFragmentManager, viewLifecycleOwner) { action, payload ->
            if (action == ACTION_REVIEW) startActivity(RoutineReviewActivity.intent(requireContext()))
            else if (action == ACTION_WAY_OUT) ImportWayOut.valueOf(payload).intent(requireContext())?.let { startActivity(it) }
        }
        model.changes.observe(viewLifecycleOwner) { render() }
    }

    private fun onPermission(feature: Feature, granted: Boolean) {
        if (feature == Feature.LOCAL_NETWORK) {
            if (granted) controller.test()
        } else if (feature == Feature.LOCAL_SSID) {
            // the networks to choose from can be read now
            render()
        }
    }

    override fun onResume() {
        super.onResume()
        // access can have been given in the system settings
        render()
        releaseHeld()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_MORE, form?.moreOpen ?: moreOpen)
        outState.putString(STATE_HELD_URI, held.uri)
    }

    override fun onDestroyView() {
        views?.result?.removeCallbacks(stillWaiting)
        waiting = false
        codePrompt.dismiss()
        form?.let {
            moreOpen = it.moreOpen
            it.destroy()
        }
        form = null
        views = null
        shownStep = null
        super.onDestroyView()
    }

    private fun render() {
        val v = views ?: return
        controller.finished?.let {
            (requireActivity() as OnboardingActivity).finishOnboarding(it)
            return
        }
        val step = controller.step
        val editor = controller.editor
        if (editor != null) {
            if (form == null) {
                form = ServerFormBinder(v.scroll, { requireNotNull(controller.editor) }, { permissions }, ::render)
                    .also { it.moreOpen = moreOpen }
            }
            form?.render()
        }
        renderPage(v, step)
        renderTest(v, step, editor)
        if (editor != null) {
            form?.renderDialog(permissions.isIdle())
            codePrompt.render(requireContext(), editor, editor.draft.name)
            // kept until the card of the field is the one on screen
            editor.focus?.takeIf { OnboardingController.stepOf(it) == step }?.let {
                editor.focusShown()
                form?.showField(it)
            }
            showNotice(editor)
        }
    }

    private fun renderPage(v: Views, step: OnboardingStep) {
        val welcome = step == OnboardingStep.WELCOME
        val (title, text) = when (step) {
            OnboardingStep.WELCOME -> R.string.wizard_welcome to R.string.onboarding_welcome_text
            OnboardingStep.ADDRESS -> R.string.onboarding_address_title to R.string.onboarding_address_text
            OnboardingStep.LOGIN -> R.string.onboarding_login_title to R.string.onboarding_login_text
            OnboardingStep.TEST -> R.string.onboarding_test_title to null
            OnboardingStep.HOME -> R.string.onboarding_home_title to R.string.onboarding_home_text
            OnboardingStep.DONE -> R.string.onboarding_done_title to R.string.onboarding_done_text
        }
        v.title.setText(title)
        v.text.isVisible = text != null
        text?.let { v.text.setText(it) }
        v.art.isVisible = welcome || step == OnboardingStep.DONE
        v.addressCard.isVisible = step == OnboardingStep.ADDRESS
        v.loginCard.isVisible = step == OnboardingStep.LOGIN
        v.homeCard.isVisible = step == OnboardingStep.HOME
        v.connect.isVisible = welcome
        v.demo.isVisible = welcome
        v.restore.isVisible = welcome
        // the way out of a list that nothing is written to
        val damaged = step != OnboardingStep.WELCOME && step != OnboardingStep.DONE && controller.listDamaged
        v.damaged.isVisible = damaged
        v.servers.isVisible = damaged
        v.noLogin.isVisible = step == OnboardingStep.LOGIN
        v.skip.isVisible = step == OnboardingStep.HOME
        v.back.isVisible = step == OnboardingStep.ADDRESS || step == OnboardingStep.LOGIN || step == OnboardingStep.TEST
        v.next.setText(if (step == OnboardingStep.DONE) R.string.onboarding_done else R.string.onboarding_next)
        if (step != shownStep) {
            if (shownStep != null) v.scroll.scrollTo(0, 0)
            shownStep = step
            // tells TalkBack that this is another page
            ViewCompat.setAccessibilityPaneTitle(v.scroll, getString(title))
        }
    }

    private fun renderTest(v: Views, step: OnboardingStep, editor: ServerEditorController?) {
        val onTest = step == OnboardingStep.TEST
        val testing = onTest && editor?.testing != null
        val result = editor?.results?.get(TestedAddress.REMOTE)?.takeIf { onTest }
        val failed = onTest && !testing && !controller.passed
        v.next.isVisible = when (step) {
            OnboardingStep.WELCOME -> false
            OnboardingStep.TEST -> controller.passed
            else -> true
        }
        v.progress.isVisible = testing
        v.retry.isVisible = failed
        v.saveAnyway.isVisible = failed
        v.changeAddress.isVisible = failed && !controller.demo
        v.changeLogin.isVisible = failed && !controller.demo
        v.allow.isVisible = failed && result == ConnectionTestResult.LocalNetworkPermission
        if (testing != waiting) {
            waiting = testing
            v.result.removeCallbacks(stillWaiting)
            if (testing) {
                v.result.showText(getString(R.string.server_editor_testing))
                v.result.postDelayed(stillWaiting, WAITING_AFTER_MS)
            }
        }
        if (!testing) v.result.showText(result?.let { requireContext().describe(it) }.orEmpty())
        v.result.isVisible = onTest && v.result.text.isNotEmpty()
    }

    private fun showNotice(editor: ServerEditorController) {
        val notice = editor.notice ?: return
        editor.noticeShown()
        val (message, kind) = when (notice) {
            EditorNotice.NOT_SAVED -> R.string.server_editor_not_saved to MessageKind.ERROR
            EditorNotice.ENTER_PASSWORD -> R.string.server_editor_enter_password to MessageKind.INFO
        }
        AppMessages.show(requireContext(), message, kind, true)
    }

    private fun chooseBackup() {
        backup.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_TITLE, "settings.txt"),
        )
    }

    /** The settings import, with its notices and the review of imported routines, as in the settings. */
    private fun restore(uri: android.net.Uri) {
        val imported = SharedPrefUtil(requireContext())
        if (!imported.loadSharedPreferencesFromFile(uri)) {
            val refusal = imported.importRefusal
            when {
                refusal == null ->
                    AppMessages.show(requireContext(), R.string.settings_import_failed, MessageKind.ERROR, true)
                imported.importWayOut != ImportWayOut.NONE -> RoutineConfirmDialog.show(
                    childFragmentManager, ACTION_WAY_OUT, imported.importWayOut.name,
                    getString(R.string.settings_import_failed), refusal, getString(imported.importWayOut.label),
                )
                else -> RoutineConfirmDialog.notice(
                    childFragmentManager, getString(R.string.settings_import_failed), refusal,
                )
            }
            return
        }
        val notice = imported.importNotice
        if (notice == null) AppMessages.show(requireContext(), R.string.settings_imported, MessageKind.SUCCESS, true)
        controller.imported(notice != null)
        if (imported.importWaiting > 0) {
            RoutineConfirmDialog.show(
                childFragmentManager, ACTION_REVIEW, "", getString(R.string.settings_imported), notice.orEmpty(),
                getString(R.string.routine_repair_review),
            )
        } else if (notice != null) {
            RoutineConfirmDialog.notice(childFragmentManager, getString(R.string.settings_imported), notice)
        }
    }

    private companion object {
        const val STATE_MORE = "more_open"
        const val STATE_HELD_URI = "held_uri"
        const val WAITING_AFTER_MS = 5_000L
        const val ACTION_REVIEW = "review_imported"
        const val ACTION_WAY_OUT = "import_way_out"
    }
}
