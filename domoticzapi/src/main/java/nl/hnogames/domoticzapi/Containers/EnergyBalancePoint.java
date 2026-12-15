package nl.hnogames.domoticzapi.Containers;

import java.io.Serializable;

/**
 * One 5-minute interval of the energy balance series (average watts, d = interval end).
 */
public class EnergyBalancePoint implements Serializable {
    public final String d;
    public final int grid;
    public final int solar;
    public final int batteryFromGrid;
    public final int batteryFromSolar;

    public EnergyBalancePoint(String d, int grid, int solar, int batteryFromGrid, int batteryFromSolar) {
        this.d = d;
        this.grid = grid;
        this.solar = solar;
        this.batteryFromGrid = batteryFromGrid;
        this.batteryFromSolar = batteryFromSolar;
    }
}
