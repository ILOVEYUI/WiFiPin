package io.github.iloveyui.wifipin;

import java.util.*;

public class NetCheck {
  static int n;

  static void ok(boolean b) {
    if (!b) throw new AssertionError("check " + (n + 1));
    n++;
  }

  static final String A = "02:1C:22:33:44:55", B = "06:1C:22:33:44:66";

  static String info(String ssid, int mode, int id) {
    return "WifiInfo: SSID: \""
        + ssid
        + "\", BSSID: "
        + A.toLowerCase(Locale.ROOT)
        + ", Security type: "
        + mode
        + ", Supplicant state: COMPLETED, Wi-Fi standard: 11ax, RSSI: -43, Frequency: 5180MHz, Net"
        + " ID: "
        + id;
  }

  static String config(String name, String b) {
    return "ID: 23 SSID: \"" + name + "\" PROVIDER-NAME: null BSSID: " + b;
  }

  static String scan(String b, String name, String flags) {
    return "  " + b + "      2412     -58      8.4    " + name + "         " + flags;
  }

  public static void main(String[] args) {
    ok(A.equals(Net.mac("021c22334455")));
    ok(A.equals(Net.mac("02-1c-22-33-44-55")));
    for (String s :
        new String[] {
          "",
          null,
          "00:00:00:00:00:00",
          "02:00:00:00:00:00",
          "FF:FF:FF:FF:FF:FF",
          "01:00:00:00:00:22",
          A + ";",
          "11:22:33"
        }) ok(!Net.target(s));
    for (String name :
        new String[] {
          "Office 5G",
          "研发部 ２楼",
          "Shop, 2.4 GHz",
          "O'Neil $x",
          "Lab.*?[1]+",
          "Guest|net",
          "my\"ssid",
          "-Point",
          "Café"
        }) {
      Net.Snapshot s = Net.current(info(name, 2, 23));
      ok(s.connected() && s.supported() && s.name.equals(name) && s.id == 23);
      ok(s.live.equals(A) && s.defaultTarget().equals(A));
      ok(s.points.get(A).channel() == 36);
      ok(s.points.get(A).signal == -43);
      ok(Net.saved(config(name, B), s).equals(B));
      ok(Net.saved(config(name, "null"), s).equals(Net.AUTO));
      ok(Net.saved(config(name, "any"), s).equals(Net.AUTO));
      ok(Net.saved(config(name, B) + "\n" + config(name, A), s).isEmpty());
      ok(Net.saved(config(name + "x", B), s).isEmpty());
      s.parseScan(scan(B, name + " plus", "[RSN-PSK-CCMP][ESS]"));
      ok(!s.permits(B) && s.points.size() == 1);
      s.parseScan(scan(B, name, "[ESS]"));
      ok(!s.permits(B) && s.points.size() == 1);
      s.parseScan(scan(B, name, "[WPA2-PSK-CCMP][ESS]").replace("8.4 ", ">1000.0 "));
      ok(s.points.size() == 1);
      s.parseScan(scan(B, name, "[WPA2-PSK-CCMP][ESS]"));
      ok(s.points.size() == 2 && s.permits(B) && s.points.get(B).channel() == 1);
      ok(!s.same(Net.current(info(name + "!", 2, 23))));
      ok(!s.same(Net.current(info(name, 2, 21))));
      ok(!s.same(Net.current(info(name, 4, 23))));
      ok(s.same(Net.current(info(name, 2, 23).replace(A.toLowerCase(Locale.ROOT), B))));
      String trial = "Test #94 & a$";
      ok(Net.input(name, 2, trial).equals(name + "\n" + trial));
      String command = Arrays.toString(Net.updateArgs(2, B));
      ok(!command.contains(name) && !command.contains(trial));
    }
    ok(Net.current("Wifi is disabled").points.isEmpty());
    ok(!Net.current("WifiInfo: SSID: <unknown ssid>, BSSID: null").supported());
    ok(!Net.current(info("guest", 2, 1).replace("COMPLETED", "ASSOCIATING")).connected());
    ok(!Net.current(info("guest", 3, 1)).supported());
    ok(!Net.current(info("guest", 5, 1)).supported());
    ok(!Net.current(info("guest", 9, 1)).supported());
    ok(!Net.current(info("guest", 7, 1)).supported());
    for (String key : new String[] {"", "<unknown ssid>", "x\nz", "x\0a", "网网网网网网网网网网网"})
      ok(!Net.validName(key));
    for (int mode : new int[] {0, 2, 4, 6}) {
      Net.Snapshot s = Net.current(info("wifi", mode, 16));
      ok(s.supported());
      String[] args1 = Net.updateArgs(mode, B);
      ok(args1[5].equals(B.toLowerCase(Locale.ROOT)));
      ok(args1[4].equals(Net.mode(mode)));
      ok(Net.updateArgs(mode, Net.AUTO).length == 5);
      ok(!Net.updateArgs(mode, Net.AUTO)[2].contains("-b"));
      ok(Net.keyed(mode) == args1[2].contains("read -r key"));
    }
    ok(Net.supports("[ESS]", 0));
    ok(!Net.supports("[WPA2-PSK-CCMP]", 0));
    ok(!Net.supports("[RSN-EAP-CCMP][ESS]", 2));
    ok(!Net.supports("[WAPI-PSK-SMS4]", 2));
    ok(Net.supports("[RSN-PSK+SAE-CCMP]", 4));
    ok(Net.supports("[WPA2-PSK+SAE-CCMP]", 2));
    ok(Net.supports("[RSN-OWE-CCMP]", 6));
    ok(!Net.supports("[RSN-OWE-CCMP]", 0));
    ok(Net.validPassword(2, "good wifi"));
    ok(!Net.validPassword(2, "x"));
    ok(!Net.validPassword(0, "good wifi"));
    ok(Net.validPassword(0, ""));
    ok(!Net.validPassword(2, "password\n"));
    try {
      Net.updateArgs(2, A + ";");
      throw new AssertionError();
    } catch (IllegalArgumentException expected) {
      ok(true);
    }
    try {
      Net.updateArgs(3, A);
      throw new AssertionError();
    } catch (IllegalArgumentException expected) {
      ok(true);
    }
    System.out.println(n + " checks passed.");
  }
}
