package nl.hnogames.domoticzapi.Interfaces;

public interface PasswordCheckReceiver {
    enum Result {CORRECT, WRONG, UNREACHABLE}

    void onChecked(Result result);
}
