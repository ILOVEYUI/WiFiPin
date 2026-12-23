package io.github.iloveyui.wifipin;

import android.content.*;
import android.net.*;
import android.net.wifi.*;
import android.os.Build;
import android.provider.Settings;
import java.util.*;

final class LocalWifi {
  static Net.Snapshot read(Context context, boolean refresh) {
    Net.Snapshot s = new Net.Snapshot();
    WifiManager w = context.getSystemService(WifiManager.class);
    if (w == null) return s;
    try {
      if (refresh && w.startScan()) Thread.sleep(3000);
    } catch (Exception ignored) {
    }
    try {
      WifiInfo i = w.getConnectionInfo();
      if (i == null || i.getSupplicantState() != SupplicantState.COMPLETED) return s;
      String name = i.getSSID();
      if (name == null || name.length() < 3 || !name.startsWith("\"") || !name.endsWith("\""))
        return s;
      name = name.substring(1, name.length() - 1);
      int type = Build.VERSION.SDK_INT >= 31 ? i.getCurrentSecurityType() : Net.UNKNOWN;
      s.setLive(name, i.getBSSID(), i.getNetworkId(), type, i.getFrequency(), i.getRssi());
      if (!s.connected()) return s;
      List<ScanResult> results = w.getScanResults();
      if (Build.VERSION.SDK_INT < 31) {
        for (ScanResult r : results)
          if (s.name.equals(r.SSID) && s.live.equalsIgnoreCase(r.BSSID)) {
            s.security = Net.estimate(r.capabilities);
            break;
          }
      }
      long now = android.os.SystemClock.elapsedRealtime();
      for (ScanResult r : results)
        if (now - r.timestamp / 1000 < 180000)
          s.consider(r.SSID, r.BSSID, r.frequency, r.level, r.capabilities);
    } catch (Exception ignored) {
    }
    return s;
  }

  static Intent settingsIntent(Net.Snapshot expected, String target, String password) {
    if (!expected.permits(target) || !Net.validPassword(expected.security, password))
      throw new IllegalArgumentException();
    WifiNetworkSuggestion.Builder b = new WifiNetworkSuggestion.Builder().setSsid(expected.name);
    switch (expected.security) {
      case Net.PSK:
        b.setWpa2Passphrase(password);
        break;
      case Net.SAE:
        b.setWpa3Passphrase(password);
        break;
      case Net.OWE:
        b.setIsEnhancedOpen(true);
        break;
      case Net.OPEN:
        break;
      default:
        throw new IllegalArgumentException();
    }
    if (!Net.AUTO.equals(target)) b.setBssid(MacAddress.fromString(target));
    ArrayList<WifiNetworkSuggestion> list = new ArrayList<>();
    list.add(b.build());
    return new Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
        .putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, list);
  }
}
