package nl.hnogames.domoticzapi.Containers;

import androidx.annotation.NonNull;

/** One hardware of the server. Deliberately nothing else of the reply, which can hold passwords. */
public class HardwareInfo {
    private final int idx;
    private final String name;
    private final int type;

    public HardwareInfo(int idx, String name, int type) {
        this.idx = idx;
        this.name = name;
        this.type = type;
    }

    public int getIdx() {
        return idx;
    }

    public String getName() {
        return name;
    }

    /** The hardware type number, -1 when the server gave none. */
    public int getType() {
        return type;
    }

    @NonNull
    @Override
    public String toString() {
        // no name: it can be a person's
        return "HardwareInfo{idx=" + idx + ", type=" + type + "}";
    }
}
