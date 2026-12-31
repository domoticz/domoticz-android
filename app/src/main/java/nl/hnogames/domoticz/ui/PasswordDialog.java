package nl.hnogames.domoticz.ui;

import android.content.Context;

import androidx.appcompat.app.AlertDialog;

import java.util.function.Predicate;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;
import nl.hnogames.domoticzapi.Domoticz;

/**
 * Thin adapter over {@link DialogFactory#password}: asks for the server password and reports it through a
 * {@link DismissListener}. The OK button reports the entered text through onDismiss(String); the Cancel
 * button and back/outside dismissal report through onCancel(). The show/hide toggle is part of the factory's
 * password field. Needs an Activity-backed context (as every dialog does).
 */
public class PasswordDialog {

    private final Context mContext;
    private DismissListener dismissListener;

    public PasswordDialog(Context c, Domoticz mDomoticz) {
        this.mContext = c;
    }

    public AlertDialog show() {
        return show(null);
    }

    /** [message] is told above the field. */
    public AlertDialog show(String message) {
        return show(message, null);
    }

    /** OK and the Done key do nothing while [ready] says no. */
    public AlertDialog show(String message, Predicate<CharSequence> ready) {
        String title = mContext.getString(R.string.welcome_remote_server_password);
        return DialogFactory.password(mContext, title, message, title,
                mContext.getString(android.R.string.ok), mContext.getString(android.R.string.cancel),
                password -> {
                    if (dismissListener != null)
                        dismissListener.onDismiss(password);
                },
                ready,
                () -> {
                    if (dismissListener != null)
                        dismissListener.onCancel();
                });
    }

    public void onDismissListener(DismissListener dismissListener) {
        this.dismissListener = dismissListener;
    }

    public interface DismissListener {
        void onDismiss(String password);

        void onCancel();
    }
}
