package io.github.iloveyui.wifipin;

import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import moe.shizuku.server.IRemoteProcess;
import moe.shizuku.server.IShizukuService;
import rikka.shizuku.Shizuku;

/** Authenticated Shizuku 13 transport. No exported service, no arbitrary command input. */
final class AccessService {
  private final IBinder token;

  AccessService(IBinder token) {
    this.token = token;
  }

  private IShizukuService api() throws IOException {
    if (token == null
        || token != Shizuku.getBinder()
        || !token.pingBinder()
        || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
      throw new IOException("authorization");
    return IShizukuService.Stub.asInterface(token);
  }

  private static String readPipe(ParcelFileDescriptor fd, int limit) throws IOException {
    try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(fd)) {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      byte[] buf = new byte[4096];
      int n;
      while ((n = in.read(buf)) != -1) if (bytes.size() + n <= limit) bytes.write(buf, 0, n);
      return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }
  }

  private String invoke(String[] argv, String input) throws Exception {
    IRemoteProcess p = api().newProcess(argv, null, null);
    if (p == null) throw new IOException("process");
    FutureTask<String> stdout = new FutureTask<>(() -> readPipe(p.getInputStream(), 196608));
    FutureTask<String> stderr = new FutureTask<>(() -> readPipe(p.getErrorStream(), 0));
    try {
      new Thread(stdout, "Pin-read").start();
      new Thread(stderr, "Pin-discard").start();
      if (input != null) {
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        try (OutputStream out =
            new ParcelFileDescriptor.AutoCloseOutputStream(p.getOutputStream())) {
          out.write(bytes);
          out.write(10);
          out.flush();
        } finally {
          Arrays.fill(bytes, (byte) 0);
        }
      }
      String result = stdout.get(10, TimeUnit.SECONDS);
      stderr.get(2, TimeUnit.SECONDS);
      if (p.waitFor() != 0) throw new IOException("status");
      return result;
    } finally {
      try {
        p.destroy();
      } catch (Exception ignored) {
      }
    }
  }

  private String read(String script) throws Exception {
    return invoke(new String[] {"/system/bin/sh", "-c", script}, null);
  }

  // The rest of dumpsys may contain previous connections with an outdated BSSID.
  private static final String CONFIG =
      "dumpsys wifi | sed -n '/WifiConfigManager - Configured networks Begin/,/WifiConfigManager -"
          + " Configured networks End/p' | grep -iEo \"ID: $1 SSID: .* BSSID:"
          + " ([0-9a-f:]{17}|null|any)\" | sort -u; :";
  private static final String STATUS =
      "/system/bin/cmd wifi status | grep -m 1 '^WifiInfo:' | sed -E 's/, MAC: [0-9a-fA-F:]+, IP:"
          + " [^,]+,/,/;s/(, Net ID: -?[0-9]+),.*/\\1/'; :";
  private static final String POINTS = "/system/bin/cmd wifi list-scan-results";
  private static final String CHECK = "/system/bin/cmd wifi help | grep -F 'add-network <ssid>'";

  private String profile(Net.Snapshot state) throws Exception {
    if (!state.connected() || state.id < 0) return "";
    String info =
        invoke(
            new String[] {"/system/bin/sh", "-c", CONFIG, "pin", Integer.toString(state.id)}, null);
    return Net.saved(info, state);
  }

  void probe() throws Exception {
    if (!read(CHECK).contains("-b <bssid>")) throw new IOException("unsupported");
  }

  private Net.Snapshot current() throws Exception {
    return Net.current(read(STATUS));
  }

  private void list(Net.Snapshot state) throws Exception {
    for (String line : read(POINTS).split("\n")) state.parseScan(line);
  }

  Net.Snapshot snapshot(boolean refresh) throws Exception {
    if (refresh) {
      try {
        read("/system/bin/cmd wifi start-scan");
        Thread.sleep(2800);
      } catch (IOException ignored) {
      }
    }
    Net.Snapshot s = current();
    if (!s.connected()) return s;
    s.pin = profile(s);
    try {
      list(s);
    } catch (IOException ignored) {
    }
    return s;
  }

  String change(Net.Snapshot expected, String target, String password) throws Exception {
    if (!expected.permits(target) || !Net.validPassword(expected.security, password))
      return "invalid";
    Net.Snapshot active = current();
    if (!expected.same(active)) return "changed";
    String before = profile(active);
    if (before.isEmpty()) return "unreadable";
    if (before.equals(target)) return "verified";
    if (!before.equals(expected.pin)) return "changed";
    if (!Net.AUTO.equals(target)) {
      list(active);
      if (!active.permits(target)) return "mismatch";
    }
    if (!expected.same(current())) return "changed";
    String result =
        invoke(
                Net.updateArgs(active.security, target),
                Net.input(active.name, active.security, password))
            .toLowerCase(Locale.ROOT);
    if (result.contains("fail")
        || result.contains("denied")
        || result.contains("exception")
        || result.contains("not allowed")) return "rejected";
    Thread.sleep(850);
    return target.equals(profile(active)) ? "verified" : "unknown";
  }

  boolean testPipe() throws Exception {
    String[] probe = {
      "/system/bin/sh",
      "-c",
      "IFS= read -r name && IFS= read -r key && [ \"$name\" = '测试 Wi-Fi' ] && [ \"$key\" ="
          + " 'input-test1' ] && echo OK"
    };
    return "OK".equals(invoke(probe, "测试 Wi-Fi\ninput-test1").trim());
  }
}
