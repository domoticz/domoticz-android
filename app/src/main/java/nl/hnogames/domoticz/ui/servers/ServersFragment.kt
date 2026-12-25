package nl.hnogames.domoticz.ui.servers

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ServerSettingsActivity
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.widgets.WidgetUpdateHelper
import nl.hnogames.domoticz.widgets.data.WidgetStore
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** The stored servers: edit, add, switch on or off, make active and delete. */
class ServersFragment : Fragment(), ServerCardAdapter.Listener {
    private val adapter = ServerCardAdapter(this)
    private var add: View? = null
    private var dialog: AlertDialog? = null

    /** What is being asked about; both survive a rotation. */
    private var deleting: Pair<String, String>? = null
    private var replacing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = savedInstanceState?.getString(STATE_ID)
        val name = savedInstanceState?.getString(STATE_NAME)
        if (id != null && name != null) deleting = id to name
        replacing = savedInstanceState?.getBoolean(STATE_REPLACE) == true
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_servers, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<RecyclerView>(R.id.server_list).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@ServersFragment.adapter
        }
        add = view.findViewById<FloatingActionButton>(R.id.server_add).apply {
            setOnClickListener { startActivity(ServerEditorActivity.intent(requireContext())) }
        }
        if (replacing) askReplace()
        deleting?.let { askDelete(it.first, it.second) }
    }

    override fun onResume() {
        super.onResume()
        // the editor may have changed the list
        reload()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_ID, deleting?.first)
        outState.putString(STATE_NAME, deleting?.second)
        outState.putBoolean(STATE_REPLACE, replacing)
    }

    override fun onDestroyView() {
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        dialog = null
        add = null
        super.onDestroyView()
    }

    private fun servers(): ServerUtil = StaticHelper.getServerUtil(requireContext(), true)

    private fun reload() {
        val servers = servers()
        val problem = ServerListModel.problem(servers.isServerListDamaged, servers.hasUnreadableServers())
        adapter.show(ServerListModel.rows(servers.serverList, servers.activeServer), problem)
        add?.isVisible = problem != ListProblem.DAMAGED
    }

    private fun find(servers: ServerUtil, row: ServerRow): ServerInfo? =
        servers.serverList.firstOrNull { ServerListModel.same(it, row.id, row.name) }

    override fun edit(row: ServerRow) {
        val server = find(servers(), row) ?: return refused(ServerUtil.Result.NOT_FOUND)
        startActivity(ServerEditorActivity.intent(requireContext(), server))
    }

    override fun enable(row: ServerRow, on: Boolean) {
        val result = servers().setServerEnabled(row.id, row.name, on)
        if (result != ServerUtil.Result.OK) refused(result) else reload()
    }

    override fun menu(anchor: View, row: ServerRow) {
        PopupMenu(anchor.context, anchor).apply {
            menu.add(Menu.NONE, MENU_EDIT, Menu.NONE, R.string.server_list_edit)
            if (!row.active && row.enabled) menu.add(Menu.NONE, MENU_ACTIVE, Menu.NONE, R.string.server_list_make_active)
            menu.add(Menu.NONE, MENU_DELETE, Menu.NONE, R.string.delete)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    MENU_EDIT -> edit(row)
                    MENU_ACTIVE -> makeActive(row)
                    MENU_DELETE -> askDelete(row.id, row.name)
                }
                true
            }
            show()
        }
    }

    private fun makeActive(row: ServerRow) {
        val server = find(servers(), row) ?: return refused(ServerUtil.Result.NOT_FOUND)
        ServerSwitcher.switchTo(requireContext(), server)
        reload()
    }

    /** Counts what uses the server, off the main thread, and asks then. */
    private fun askDelete(id: String, name: String) {
        val servers = servers()
        if (servers.serverList.size <= 1) {
            deleting = null
            return refused(ServerUtil.Result.LAST_SERVER)
        }
        val asked = id to name
        deleting = asked
        val list = ArrayList(servers.serverList)
        val successor = ServerListModel.successor(list, servers.activeServer, id, name)
        val app = requireContext().applicationContext
        WidgetStore.execute {
            val used = used(app, list, id, name)
            WidgetStore.postMain {
                if (view != null && deleting === asked && dialog == null) confirmDelete(name, successor, used)
            }
        }
    }

    /** Routines and widgets of this server; null when they cannot be read. */
    private fun used(context: Context, servers: List<ServerInfo>, id: String, name: String): Pair<Int, Int>? =
        runCatching {
            val routines = RoutineStore.of(context).ready().filterNot { it.activeServer }.map { it.serverId to it.serverName }
            val widgets = WidgetStore.dao(context).all.map { it.serverId to it.serverName }
            ServerListModel.uses(servers, id, name, routines) to ServerListModel.uses(servers, id, name, widgets)
        }.getOrNull()

    private fun confirmDelete(name: String, successor: String?, used: Pair<Int, Int>?) {
        val message = listOfNotNull(
            getString(R.string.server_list_delete_message),
            used?.let { getString(R.string.server_list_delete_used, it.first, it.second) },
            successor?.let { getString(R.string.server_list_delete_successor, it) },
        ).joinToString("\n\n")
        ask(
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.server_list_delete_title, name))
                .setMessage(message)
                .setPositiveButton(R.string.delete) { _, _ -> delete() }
                .setNegativeButton(R.string.cancel, null)
        ) { deleting = null }
    }

    private fun delete() {
        val (id, name) = deleting ?: return
        val servers = servers()
        val wasActive = servers.activeServer?.let { ServerListModel.same(it, id, name) } == true
        val result = servers.deleteServer(id, name)
        if (result != ServerUtil.Result.OK) return refused(result)
        if (wasActive) ServerSwitcher.switchTo(requireContext(), servers.activeServer)
        else WidgetUpdateHelper.requestImmediateReload(requireContext().applicationContext)
        reload()
        tell(getString(R.string.something_deleted, getString(R.string.server)))
    }

    override fun replaceList() = askReplace()

    private fun askReplace() {
        val servers = servers()
        if (!servers.isServerListDamaged) {
            replacing = false
            return
        }
        replacing = true
        val kept = servers.activeServer?.serverName
        val message = if (kept.isNullOrBlank()) getString(R.string.server_list_replace_message_empty)
        else getString(R.string.server_list_replace_message, kept)
        ask(
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.server_list_replace_title)
                .setMessage(message)
                .setPositiveButton(R.string.server_list_replace) { _, _ -> replace() }
                .setNegativeButton(R.string.cancel, null)
        ) { replacing = false }
    }

    private fun replace() {
        val replaced = servers().replaceDamagedList()
        reload()
        if (!replaced) tell(getString(R.string.server_list_replace_failed))
    }

    private fun ask(builder: MaterialAlertDialogBuilder, closed: () -> Unit) {
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        dialog = builder.create().apply {
            setOnDismissListener {
                dialog = null
                closed()
            }
            show()
        }
    }

    private fun refused(result: ServerUtil.Result) {
        reload()
        tell(getString(ServerSettingsActivity.errorMessage(result)))
    }

    private fun tell(message: String) {
        view?.let { Snackbar.make(it, message, Snackbar.LENGTH_LONG).show() }
    }

    private companion object {
        const val STATE_ID = "deleting_id"
        const val STATE_NAME = "deleting_name"
        const val STATE_REPLACE = "replacing"
        const val MENU_EDIT = Menu.FIRST
        const val MENU_ACTIVE = Menu.FIRST + 1
        const val MENU_DELETE = Menu.FIRST + 2
    }
}
