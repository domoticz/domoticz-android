package nl.hnogames.domoticzapi.Utils;

/** The server asks for a two-factor code, which only the user can give. */
public class SignInNeededException extends Exception {
    public SignInNeededException() {
        super("Sign in needed");
    }
}
