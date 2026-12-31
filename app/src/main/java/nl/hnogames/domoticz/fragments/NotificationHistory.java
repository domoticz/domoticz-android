
package nl.hnogames.domoticz.fragments;

import nl.hnogames.domoticz.ui.message.MessageKind;
import nl.hnogames.domoticz.ui.message.AppMessage;
import nl.hnogames.domoticz.ui.message.AppMessages;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.lifecycle.ViewModelProvider;
import androidx.appcompat.widget.SearchView;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.view.MenuItemCompat;
import androidx.fragment.app.Fragment;

import com.stfalcon.chatkit.messages.MessageHolders;
import com.stfalcon.chatkit.messages.MessagesList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.containers.NotificationInfo;
import nl.hnogames.domoticz.helpers.CustomIncomingMessageViewHolder;
import nl.hnogames.domoticz.helpers.CustomOutcomingMessageViewHolder;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.ui.SendNotificationDialog;
import nl.hnogames.domoticz.utils.DeviceUtils;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Containers.NotificationTypeInfo;
import nl.hnogames.domoticzapi.Containers.UserInfo;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticz.ui.message.UndoBar;
import nl.hnogames.domoticz.ui.message.UndoSlot;
import nl.hnogames.domoticz.ui.message.UndoViewModel;
import nl.hnogames.domoticzapi.Interfaces.NotificationTypesReceiver;
import nl.hnogames.domoticzapi.Interfaces.SendNotificationReceiver;

public class NotificationHistory extends Fragment {
    private final UserInfo user = null;
    private ViewGroup root;
    private SharedPrefUtil mSharedPrefs;
    private Context context;
    private ArrayList<NotificationTypeInfo> mNotificationTypes;
    private CoordinatorLayout coordinatorLayout;
    private ConfigInfo mConfigInfo = null;
    private SearchView searchViewAction;
    private List<NotificationInfo> notifications;
    private com.stfalcon.chatkit.messages.MessagesListAdapter adapter;

    @Override
    public View onCreateView(LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {
        root = (ViewGroup) inflater.inflate(R.layout.fragment_notification_history, null);

        context = getActivity();
        mConfigInfo = StaticHelper.getServerUtil(context).getActiveServer().getConfigInfo(context);

        mSharedPrefs = new SharedPrefUtil(context);

        notifications = mSharedPrefs.getLoggedNotifications();
        coordinatorLayout = root.findViewById(R.id.coordinatorLayout);
        StaticHelper.getDomoticz(context).GetNotificationSystems(new NotificationTypesReceiver() {
            @Override
            public void onReceive(ArrayList<NotificationTypeInfo> notificationTypes) {
                mNotificationTypes = notificationTypes;
                if (getActivity() != null)
                    getActivity().invalidateOptionsMenu();
            }

            @Override
            public void onError(Exception error) {
            }
        });

        CreateList(notifications);
        // after a rotation the offer to undo a clear is made again
        root.post(this::offerUndo);
        return root;
    }

    private UndoSlot undoSlot() {
        // of the activity: it makes a new fragment each time it is made
        return new ViewModelProvider(requireActivity()).get("undo_history", UndoViewModel.class).getSlot();
    }

    private void offerUndo() {
        if (!isAdded() || coordinatorLayout == null)
            return;
        Object offered = undoSlot().peek();
        if (!(offered instanceof SharedPrefUtil.ClearedNotifications))
            return;
        UndoBar.show(coordinatorLayout, context.getString(R.string.notification_history_cleared), undoSlot(), () -> {
            mSharedPrefs.restoreNotifications((SharedPrefUtil.ClearedNotifications) offered);
            notifications = mSharedPrefs.getLoggedNotifications();
            CreateList(notifications);
        });
    }

    private void CreateList(List<NotificationInfo> n) {
        MessageHolders holdersConfig = new MessageHolders()
                .setIncomingTextConfig(
                        CustomIncomingMessageViewHolder.class,
                        R.layout.item_custom_incoming_text_message)
                .setOutcomingTextConfig(
                        CustomOutcomingMessageViewHolder.class,
                        R.layout.item_custom_outcoming_text_message);

        MessagesList messagesList = root.findViewById(R.id.messagesList);
        nl.hnogames.domoticz.utils.InsetsUtil.padBottomForHostedList(messagesList);
        adapter = new com.stfalcon.chatkit.messages.MessagesListAdapter(DeviceUtils.getUniqueID(context), holdersConfig, null);
        if (n != null && n.size() > 0)
            adapter.addToEnd(n, true);
        messagesList.setAdapter(adapter);
    }

    public UserInfo getCurrentUser(Domoticz domoticz) {
        try {
            ConfigInfo config = mConfigInfo;
            if (config != null) {
                for (UserInfo user : config.getUsers()) {
                    if (user.getUsername().equals(domoticz.getUserCredentials(Domoticz.Authentication.USERNAME)))
                        return user;
                }
            }
        } catch (Exception ex) {
        }
        return null;
    }

    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(true);
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        if (mNotificationTypes != null) {
            UserInfo user = getCurrentUser(StaticHelper.getDomoticz(context));
            if (user != null && user.getRights() >= 2)
                inflater.inflate(R.menu.menu_notification, menu);
            else
                inflater.inflate(R.menu.menu_notification_user, menu);
            MenuItem searchMenuItem = menu.findItem(R.id.search);
            searchViewAction = (SearchView) MenuItemCompat.getActionView(searchMenuItem);
            searchViewAction.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                @Override
                public boolean onQueryTextSubmit(String query) {
                    return false;
                }

                @Override
                public boolean onQueryTextChange(String newText) {
                    if (notifications != null && notifications.size() > 0) {
                        List<NotificationInfo> filtered = new ArrayList<>();
                        for (NotificationInfo n : notifications) {
                            if (n.getTitle().toLowerCase().contains(newText.toLowerCase()) || n.getText().toLowerCase().contains(newText.toLowerCase()))
                                filtered.add(n);
                        }
                        Collections.sort(filtered);
                        CreateList(filtered);
                    }
                    return false;
                }
            });
        }
        super.onCreateOptionsMenu(menu, inflater);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            if (getActivity() != null)
                getActivity().finish();
            return true;
        } else if (itemId == R.id.delete) {
            SharedPrefUtil.ClearedNotifications cleared = mSharedPrefs.clearPreviousNotification();
            notifications = null;
            CreateList(null);
            if (!cleared.isEmpty()) {
                // a second clear must not drop what Undo of the first one still offers
                Object pending = undoSlot().peek();
                if (pending instanceof SharedPrefUtil.ClearedNotifications)
                    cleared = cleared.with((SharedPrefUtil.ClearedNotifications) pending);
                undoSlot().put(cleared);
                offerUndo();
            }
            return true;
        } else if (itemId == R.id.action_add) {
            SendNotificationDialog dialog = new SendNotificationDialog(context, mNotificationTypes);
            dialog.onDismissListener(message -> StaticHelper.getDomoticz(context).SendNotification(message.getTitle(), message.getText(), message.getSystems(), new SendNotificationReceiver() {
                @Override
                public void onSuccess() {
                    adapter.addToStart(message, true);
                    AppMessages.show(context, new AppMessage(context.getString(R.string.notification_send),
                            MessageKind.SUCCESS, true), coordinatorLayout);
                }

                @Override
                public void onError(Exception error) {
                    AppMessages.show(context, new AppMessage(context.getString(R.string.notification_error_send),
                            MessageKind.ERROR, true), coordinatorLayout);
                }
            }));
            dialog.show();
            return true;
        }
        return false;
    }
}