package io.github.iloveyui.wifipin;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.SystemClock;
import rikka.shizuku.Shizuku;

/**
 * On-device, UI-free test. No external input, no settings writes or identifying values in the
 * report.
 */
public final class ReadCheck extends Instrumentation {
  @Override
  public void onCreate(Bundle ignored) {
    super.onCreate(ignored);
    start();
  }

  @Override
  public void onStart() {
    Bundle out = new Bundle();
    String step = "binder";
    try {
      long stop = SystemClock.elapsedRealtime() + 8500;
      while (!Shizuku.pingBinder() && SystemClock.elapsedRealtime() < stop) SystemClock.sleep(120);
      if (!Shizuku.pingBinder()) throw new IllegalStateException();
      step = "grant";
      if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
        throw new SecurityException();
      step = "probe";
      AccessService access = new AccessService(Shizuku.getBinder());
      access.probe();
      step = "read";
      Net.Snapshot s = access.snapshot(false);
      out.putBoolean("supported", s.supported());
      out.putBoolean("live_in_list", s.points.containsKey(s.live));
      out.putBoolean("profile_read", !s.pin.isEmpty());
      out.putBoolean("connected", !s.live.isEmpty());
      out.putBoolean("matches_current", !s.live.isEmpty() && s.live.equals(s.pin));
      out.putInt("visible", s.points.size());
      step = "pipe";
      if (!access.testPipe()) throw new IllegalStateException();
      out.putBoolean("stdin_ok", true);
      out.putString("result", "OK");
      finish(Activity.RESULT_OK, out);
    } catch (Throwable e) {
      out.putString("stage", step);
      out.putString("failure", e.getClass().getSimpleName());
      if (e.getClass() == java.io.IOException.class) out.putString("category", e.getMessage());
      finish(Activity.RESULT_CANCELED, out);
    }
  }
}
