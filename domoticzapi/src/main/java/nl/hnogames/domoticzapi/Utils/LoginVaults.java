package nl.hnogames.domoticzapi.Utils;

/** The one vault of the process: all who read a sealed text share what it remembers. */
public final class LoginVaults {
    private static LoginVault vault;

    private LoginVaults() {
    }

    public static synchronized LoginVault get() {
        if (vault == null) vault = new LoginVault(new KeystoreCipher());
        return vault;
    }

    /** For tests, which have no Keystore. Null brings the usual one back. */
    public static synchronized void use(LoginVault other) {
        vault = other;
    }
}
