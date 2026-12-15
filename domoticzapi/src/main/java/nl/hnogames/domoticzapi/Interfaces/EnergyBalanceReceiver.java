package nl.hnogames.domoticzapi.Interfaces;

import nl.hnogames.domoticzapi.Containers.EnergyBalanceInfo;

/**
 * Interface for receiving the energy balance
 */
public interface EnergyBalanceReceiver {
    void onReceive(EnergyBalanceInfo balance);

    void onError(Exception error);
}
