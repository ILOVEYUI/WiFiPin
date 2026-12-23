package io.github.iloveyui.wifipin;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/**
 * Network selection is scoped to one active system profile. No addresses are compiled into the APK.
 */
final class Net {
  static final String AUTO = "auto";
  static final int UNKNOWN = -1, OPEN = 0, PSK = 2, SAE = 4, OWE = 6;
  static final String MAC = "(?:[a-fA-F0-9]{2}:){5}[a-fA-F0-9]{2}";
  static final Pattern SCAN =
      Pattern.compile("^\\s*(" + MAC + ")\\s+(\\d+)\\s+(-?\\d+)\\s+(\\S+)\\s+(.+?)\\s+(\\[.*)$");
  static final Pattern LIVE =
      Pattern.compile("WifiInfo: SSID: \"(.*)\", BSSID: (" + MAC + "),(.*)");
  static final Pattern CONFIG =
      Pattern.compile(
          "^\\s*ID: (\\d+) SSID: \"(.*)\"(?: PROVIDER-NAME: .*?)? BSSID: ("
              + MAC
              + "|null|any)\\s*$");

  static String mac(String raw) {
    if (raw == null) return "";
    String s = raw.trim().toUpperCase(Locale.ROOT).replace('-', ':');
    if (s.matches("[A-F0-9]{12}")) s = s.replaceAll("(..)(?!$)", "$1:");
    if (!s.matches(MAC)
        || s.equals("02:00:00:00:00:00")
        || s.equals("00:00:00:00:00:00")
        || (Integer.parseInt(s.substring(0, 2), 16) & 1) != 0) return "";
    return s;
  }

  static boolean target(String s) {
    return AUTO.equals(s) || (!mac(s).isEmpty() && mac(s).equals(s));
  }

  static boolean validName(String s) {
    if (s == null
        || s.trim().isEmpty()
        || s.getBytes(StandardCharsets.UTF_8).length > 32
        || s.equalsIgnoreCase("<unknown ssid>")
        || s.indexOf('\ufffd') >= 0) return false;
    for (int i = 0; i < s.length(); i++) if (Character.isISOControl(s.charAt(i))) return false;
    return true;
  }

  static String mode(int t) {
    switch (t) {
      case OPEN:
        return "open";
      case OWE:
        return "owe";
      case PSK:
        return "wpa2";
      case SAE:
        return "wpa3";
      default:
        return "";
    }
  }

  static String label(int t) {
    switch (t) {
      case OPEN:
        return "开放";
      case OWE:
        return "增强开放";
      case PSK:
        return "WPA2";
      case SAE:
        return "WPA3";
      default:
        return "只读";
    }
  }

  static boolean keyed(int t) {
    return t == PSK || t == SAE;
  }

  static boolean validPassword(int type, String s) {
    if (s == null || mode(type).isEmpty()) return false;
    if (!keyed(type)) return s.isEmpty();
    return type == SAE ? s.matches("[\\x20-\\x7E]{1,63}") : s.matches("[\\x20-\\x7E]{8,63}");
  }

  static String[] updateArgs(int type, String target) {
    if (!target(target) || mode(type).isEmpty()) throw new IllegalArgumentException();
    // Both strings travel as stdin. They are never interpolated into the command.
    String script = "IFS= read -r ssid || exit 2; ";
    if (keyed(type)) script += "IFS= read -r key || exit 2; ";
    script += "exec /system/bin/cmd wifi add-network \"$ssid\" \"$1\" ";
    if (keyed(type)) script += "\"$key\" ";
    if (AUTO.equals(target))
      return new String[] {"/system/bin/sh", "-c", script + "-r auto", "pin", mode(type)};
    return new String[] {
      "/system/bin/sh",
      "-c",
      script + "-b \"$2\" -r auto",
      "pin",
      mode(type),
      target.toLowerCase(Locale.ROOT)
    };
  }

  static String input(String name, int type, String password) {
    if (!validName(name) || !validPassword(type, password)) throw new IllegalArgumentException();
    return keyed(type) ? name + "\n" + password : name;
  }

  static String saved(String lines, Snapshot s) {
    if (!s.connected() || s.id < 0) return "";
    Set<String> found = new HashSet<>();
    for (String line : lines.split("\\r?\\n")) {
      Matcher m = CONFIG.matcher(line);
      if (!m.matches() || !m.group(1).equals(Integer.toString(s.id)) || !m.group(2).equals(s.name))
        continue;
      String value = m.group(3);
      found.add("null".equals(value) || "any".equals(value) ? AUTO : mac(value));
    }
    return found.size() == 1 ? found.iterator().next() : "";
  }

  static boolean supports(String caps, int type) {
    String flags = caps.toUpperCase(Locale.ROOT);
    switch (type) {
      case PSK:
        return flags.contains("PSK") && !flags.contains("WAPI");
      case SAE:
        return flags.contains("SAE");
      case OWE:
        return flags.contains("OWE");
      case OPEN:
        return flags.contains("OWE_TRANSITION")
            || (!flags.contains("WEP")
                && !flags.contains("RSN")
                && !flags.contains("WPA")
                && !flags.contains("OWE")
                && !flags.contains("EAP")
                && !flags.contains("PSK")
                && !flags.contains("SAE")
                && !flags.contains("WAPI")
                && !flags.contains("DPP"));
      default:
        return false;
    }
  }

  static int estimate(String caps) {
    if (supports(caps, PSK)) return PSK;
    if (supports(caps, SAE)) return SAE;
    if (supports(caps, OWE)) return OWE;
    if (supports(caps, OPEN)) return OPEN;
    return UNKNOWN;
  }

  static int field(String body, String key, int fallback) {
    Matcher m = Pattern.compile("(?:^|,)\\s*" + key + ":\\s*(-?\\d+)").matcher(body);
    if (m.find())
      try {
        return Integer.parseInt(m.group(1));
      } catch (NumberFormatException ignored) {
      }
    return fallback;
  }

  static Snapshot current(String status) {
    Snapshot s = new Snapshot();
    for (String line : status.split("\\r?\\n")) {
      if (!line.trim().startsWith("WifiInfo:")) continue;
      Matcher m = LIVE.matcher(line);
      if (!m.find() || !m.group(3).contains("Supplicant state: COMPLETED")) break;
      String tail = m.group(3);
      s.setLive(
          m.group(1),
          m.group(2),
          field(tail, "Net ID", -1),
          field(tail, "Security type", UNKNOWN),
          field(tail, "Frequency", 0),
          field(tail, "RSSI", -127));
      break;
    }
    return s;
  }

  static final class Point {
    final String id;
    final int freq, signal;

    Point(String a, int f, int s) {
      id = mac(a);
      freq = f;
      signal = s;
    }

    String band() {
      return freq >= 5925 ? "6 GHz" : freq >= 4900 ? "5 GHz" : freq >= 2400 ? "2.4 GHz" : "频段未知";
    }

    int channel() {
      return freq == 2484
          ? 14
          : freq == 5935
              ? 2
              : freq >= 5955
                  ? (freq - 5950) / 5
                  : freq >= 5000 ? (freq - 5000) / 5 : freq >= 2412 ? (freq - 2407) / 5 : 0;
    }

    String details() {
      return freq == 0
          ? "频段未知"
          : band()
              + (channel() > 0 ? "   ·   信道 " + channel() : "")
              + (signal < 0 && signal > -120 ? "   ·   " + signal + " dBm" : "");
    }
  }

  static final class Snapshot {
    String name = "", live = "", pin = "";
    int id = -1, security = UNKNOWN;
    final Map<String, Point> points = new LinkedHashMap<>();
    final Set<String> conflict = new HashSet<>();

    void setLive(String ssid, String addr, int number, int type, int freq, int signal) {
      String b = mac(addr);
      if (!validName(ssid) || b.isEmpty()) return;
      name = ssid;
      live = b;
      id = number;
      security = type;
      points.put(b, new Point(b, freq, signal));
    }

    boolean connected() {
      return !name.isEmpty() && !live.isEmpty();
    }

    boolean supported() {
      return connected() && !mode(security).isEmpty();
    }

    boolean same(Snapshot other) {
      return other != null
          && connected()
          && other.connected()
          && name.equals(other.name)
          && id == other.id
          && security == other.security;
    }

    void consider(String ssid, String address, int freq, int power, String caps) {
      if (!connected()) return;
      String addr = mac(address);
      if (addr.isEmpty() || addr.equals(live)) return;
      if (!name.equals(ssid) || !supports(caps, security)) {
        if (!points.containsKey(addr)) conflict.add(addr);
        return;
      }
      conflict.remove(addr);
      points.put(addr, new Point(addr, freq, power));
    }

    void parseScan(String line) {
      Matcher m = SCAN.matcher(line);
      if (!m.matches()) return;
      try {
        double age = Double.parseDouble(m.group(4).replace(',', '.'));
        if (age < 0 || age > 180 || !Double.isFinite(age)) return;
        consider(
            m.group(5),
            m.group(1),
            Integer.parseInt(m.group(2)),
            Integer.parseInt(m.group(3)),
            m.group(6));
      } catch (NumberFormatException ignored) {
      }
    }

    String defaultTarget() {
      return !connected() ? "" : pin.isEmpty() || AUTO.equals(pin) ? live : pin;
    }

    boolean permits(String address) {
      return supported() && target(address) && !conflict.contains(address);
    }
  }
}
