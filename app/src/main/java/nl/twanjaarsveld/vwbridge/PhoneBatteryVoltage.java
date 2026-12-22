package nl.twanjaarsveld.vwbridge;

/** Android reports the local device voltage in millivolts, not the car voltage. */
final class PhoneBatteryVoltage {
    static final String KEY="phone_battery_voltage";
    static Double volts(int millivolts){return millivolts>=1000&&millivolts<=20000?millivolts/1000.0:null;}
}
