
package nl.hnogames.domoticz.containers;

import nl.hnogames.domoticz.triggers.ServerScoped;

public class WifiInfo implements ServerScoped {

    private boolean enabled = false;
    private String ssid;
    private String name;
    private int switchIdx;
    private String switchPassword = "";
    private String switchName;
    private String value;

    private boolean isSceneOrGroup = false;
    // Server this entry belongs to; null on entries saved before triggers were scoped to a server.
    private String serverId;
    private String serverName;

    public boolean isSceneOrGroup() {
        return isSceneOrGroup;
    }

    public void setSceneOrGroup(boolean sceneOrGroup) {
        isSceneOrGroup = sceneOrGroup;
    }

    public String getSSID() {
        return ssid;
    }

    public void setSSID(String ssid) {
        this.ssid = ssid;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getSwitchIdx() {
        return switchIdx;
    }

    public void setSwitchIdx(int switchIdx) {
        this.switchIdx = switchIdx;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getSwitchPassword() {
        return switchPassword;
    }

    public void setSwitchPassword(String switchPassword) {
        this.switchPassword = switchPassword;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public String getSwitchName() {
        return switchName;
    }

    public void setSwitchName(String switchName) {
        this.switchName = switchName;
    }

    @Override
    public String getServerId() {
        return serverId;
    }

    @Override
    public void setServerId(String serverId) {
        this.serverId = serverId;
    }

    @Override
    public String getServerName() {
        return serverName;
    }

    @Override
    public void setServerName(String serverName) {
        this.serverName = serverName;
    }
}
