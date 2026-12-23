package io.github.iloveyui.wifipin;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.location.LocationManager;
import android.net.wifi.*;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import rikka.shizuku.Shizuku;

public final class MainActivity extends Design {
  private static final int PERM = 42, SYSTEM = 43, SHIZ = 44;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private String target = "";
  private boolean looked;
  private Net.Snapshot snap = new Net.Snapshot();
  private volatile IBinder peer;
  private int bindAttempt;
  private String connectionHint = "";
  private boolean connecting, busy, writing, disposed, picked, active;
  private boolean serviceIssue, shizInitialized, pendingAuth, preferSystem;
  private String submitted = "";
  private LinearLayout content, footer;
  private ScrollView scroll;
  private TextView apply, detail;
  private final List<View> options = new ArrayList<>();
  private final List<Glyph> marks = new ArrayList<>();
  private final List<String> ids = new ArrayList<>();
  private int generation;
  private final Shizuku.OnBinderReceivedListener received =
      () ->
          ui.post(
              () -> {
                if (disposed) return;
                if (pendingAuth) {
                  pendingAuth = false;
                  authorize();
                } else if (allowed()) bind();
                else render();
              });
  private final Shizuku.OnBinderDeadListener lost =
      () ->
          ui.post(
              () -> {
                bindAttempt++;
                peer = null;
                connecting = false;
                serviceIssue = false;
                connectionHint = "";
                sync(false);
              });
  private final Shizuku.OnRequestPermissionResultListener permissionResult =
      (req, result) ->
          ui.post(
              () -> {
                if (disposed || req != SHIZ) return;
                if (result == PackageManager.PERMISSION_GRANTED) bind();
                else {
                  render();
                  showMessage(
                      getString(R.string.grant_missing), getString(R.string.grant_missing_info));
                }
              });

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    if (b != null) {
      submitted = b.getString("sent", "");
      preferSystem = b.getBoolean("preferSystem");
    }
    Window w = getWindow();
    w.setDecorFitsSystemWindows(false);
    LinearLayout root = box(false);
    root.setBackgroundColor(PAPER);
    root.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          Insets s =
              insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
          v.setPadding(s.left, s.top, s.right, s.bottom);
          return insets;
        });
    scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    content = box(false);
    content.setPadding(d(18), d(8), d(18), d(16));
    scroll.addView(content, new ScrollView.LayoutParams(MATCH, WRAP));
    add(root, scroll, MATCH, 0, 1, 0);
    footer = box(false);
    footer.setPadding(d(18), d(11), d(18), d(12));
    footer.setBackgroundColor(WHITE);
    stack(root, footer, 0);
    setContentView(root);
    w.getInsetsController().setSystemBarsAppearance(24, 24);
    render();
    try {
      Shizuku.addBinderReceivedListenerSticky(received);
      Shizuku.addBinderDeadListener(lost);
      Shizuku.addRequestPermissionResultListener(permissionResult);
      shizInitialized = true;
    } catch (Throwable ignored) {
      serviceIssue = true;
    }
  }

  protected void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    b.putString("sent", submitted);
    b.putBoolean("preferSystem", preferSystem);
  }

  protected void onResume() {
    super.onResume();
    active = true;
    if (allowed() && !ready() && !serviceIssue) bind();
    sync(false);
    ui.removeCallbacks(poll);
    ui.postDelayed(poll, 11000);
  }

  protected void onPause() {
    active = false;
    ui.removeCallbacks(poll);
    super.onPause();
  }

  private final Runnable poll =
      new Runnable() {
        public void run() {
          if (active && !disposed) {
            if (!writing && !busy && !isFinishing() && hasWindowFocus()) sync(false);
            ui.postDelayed(this, 11000);
          }
        }
      };

  protected void onDestroy() {
    disposed = true;
    ui.removeCallbacksAndMessages(null);
    if (shizInitialized)
      try {
        Shizuku.removeBinderReceivedListener(received);
        Shizuku.removeBinderDeadListener(lost);
        Shizuku.removeRequestPermissionResultListener(permissionResult);
      } catch (Throwable ignored) {
      }
    worker.shutdown();
    super.onDestroy();
  }

  private boolean server() {
    try {
      return Shizuku.pingBinder();
    } catch (Throwable e) {
      return false;
    }
  }

  private boolean allowed() {
    try {
      return server() && Shizuku.checkSelfPermission() == 0;
    } catch (Throwable e) {
      return false;
    }
  }

  private boolean ready() {
    return peer != null && peer == Shizuku.getBinder() && peer.isBinderAlive() && allowed();
  }

  private void bind() {
    if (disposed || connecting || ready() || !allowed()) return;
    connecting = true;
    serviceIssue = false;
    connectionHint = "";
    int attempt = ++bindAttempt;
    IBinder handle = Shizuku.getBinder();
    worker.execute(
        () -> {
          String reason = "";
          try {
            AccessService access = new AccessService(handle);
            access.probe();
          } catch (SecurityException e) {
            reason = getString(R.string.access_denied);
          } catch (Exception e) {
            reason = getString(R.string.probe_failed);
          }
          String error = reason;
          ui.post(
              () -> {
                if (disposed || bindAttempt != attempt) return;
                connecting = false;
                if (error.isEmpty() && allowed() && handle == Shizuku.getBinder()) {
                  peer = handle;
                  serviceIssue = false;
                  sync(false);
                } else {
                  peer = null;
                  serviceIssue = true;
                  connectionHint = error.isEmpty() ? getString(R.string.reconnect) : error;
                }
                render();
              });
        });
    ui.postDelayed(
        () -> {
          if (!disposed && connecting && attempt == bindAttempt) {
            bindAttempt++;
            connecting = false;
            serviceIssue = true;
            connectionHint = getString(R.string.timeout);
            render();
          }
        },
        15000);
    render();
  }

  private void authorize() {
    if (ready()) {
      method();
      return;
    }
    if (!server()) {
      new AlertDialog.Builder(this)
          .setTitle(R.string.use_shizuku)
          .setMessage(R.string.shizuku_instructions)
          .setNegativeButton(R.string.cancel, null)
          .setPositiveButton(
              R.string.open_shizuku,
              (d, w) -> {
                Intent i =
                    getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                if (i != null) {
                  pendingAuth = true;
                  open(i);
                } else
                  showMessage(
                      getString(R.string.shizuku_missing), getString(R.string.shizuku_install));
              })
          .show();
      return;
    }
    try {
      if (allowed()) bind();
      else Shizuku.requestPermission(SHIZ);
    } catch (Throwable e) {
      showMessage(getString(R.string.grant_error), getString(R.string.grant_manually));
    }
  }

  private boolean fine() {
    return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        == PackageManager.PERMISSION_GRANTED;
  }

  private boolean location() {
    try {
      return getSystemService(LocationManager.class).isLocationEnabled();
    } catch (Exception e) {
      return false;
    }
  }

  private void open(Intent i) {
    try {
      startActivity(i);
    } catch (Exception e) {
      showMessage(getString(R.string.settings_error), getString(R.string.settings_manually));
    }
  }

  private void scan() {
    if (ready()) {
      sync(true);
      return;
    }
    if (!fine()) {
      requestPermissions(
          new String[] {
            Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION
          },
          PERM);
      return;
    }
    if (!location()) {
      open(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
      return;
    }
    WifiManager wm = getSystemService(WifiManager.class);
    if (wm != null && !wm.isWifiEnabled()) {
      open(new Intent(Settings.ACTION_WIFI_SETTINGS));
      return;
    }
    sync(true);
  }

  public void onRequestPermissionsResult(int code, String[] names, int[] grants) {
    super.onRequestPermissionsResult(code, names, grants);
    if (code == PERM) {
      if (fine()) {
        scan();
        return;
      }
      new AlertDialog.Builder(this)
          .setTitle(R.string.scan_permission)
          .setMessage(R.string.scan_permission_info)
          .setNegativeButton(R.string.not_now, null)
          .setPositiveButton(
              R.string.app_settings,
              (d, w) ->
                  open(
                      new Intent(
                          Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                          android.net.Uri.parse("package:" + getPackageName()))))
          .show();
    }
  }

  private void sync(boolean refresh) {
    if (disposed || writing || (refresh && busy)) return;
    int job = ++generation;
    busy = refresh;
    if (refresh) render();
    IBinder b = ready() ? peer : null;
    worker.execute(
        () -> {
          Net.Snapshot value = null;
          if (b != null)
            try {
              value = new AccessService(b).snapshot(refresh);
              if (value.live.isEmpty() && fine()) {
                Net.Snapshot standard = LocalWifi.read(this, false);
                if (standard.connected()) value = standard;
              }
            } catch (Exception ignored) {
            }
          boolean unavailable = b != null && value == null;
          if (value == null) value = fine() ? LocalWifi.read(this, refresh) : new Net.Snapshot();
          Net.Snapshot result = value;
          ui.post(
              () -> {
                if (disposed || job != generation) return;
                boolean changed = !snap.same(result);
                boolean first = result.connected() && changed && !refresh;
                if (changed) {
                  picked = false;
                  target = "";
                  scroll.scrollTo(0, 0);
                }
                looked = true;
                busy = false;
                snap = result;
                if (unavailable) {
                  peer = null;
                  serviceIssue = true;
                  connectionHint = getString(R.string.read_failed);
                }
                if (!picked || !snap.permits(target)) {
                  target = snap.defaultTarget();
                  picked = false;
                }
                render();
                if (first && active && result.points.size() <= 1 && !connecting) sync(true);
              });
        });
  }

  private void render() {
    if (disposed) return;
    int y = scroll.getScrollY();
    content.removeAllViews();
    footer.removeAllViews();
    options.clear();
    marks.clear();
    ids.clear();
    LinearLayout top = box(true);
    flex(top, label(getString(R.string.app_name), 23, INK, true));
    Glyph help = new Glyph("help", MUTED);
    help.setContentDescription(getString(R.string.help));
    pad(help, 9, 9);
    action(help, PAPER, 21, 0, this::help);
    add(top, help, d(44), d(44), 0, 0);
    stack(content, top, 0);
    boolean live = snap.connected();
    boolean enhanced = ready();
    Panel panel = new Panel();
    stack(content, panel, 10);
    LinearLayout network = box(true);
    TextView name = label(live ? snap.name : getString(R.string.current_wifi), 23, WHITE, true);
    name.setSingleLine(true);
    name.setEllipsize(TextUtils.TruncateAt.END);
    name.setAutoSizeTextTypeUniformWithConfiguration(
        14, 23, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    flex(network, name);
    smallGap(network, 8);
    String state =
        live
            ? (snap.live.equals(snap.pin)
                ? getString(R.string.pinned)
                : Net.AUTO.equals(snap.pin)
                    ? getString(R.string.automatic)
                    : getString(R.string.connected))
            : getString(R.string.pending);
    add(
        network,
        badge(state, live ? LIME : 0x25ffffff, live ? 0xff085643 : WHITE),
        WRAP,
        WRAP,
        0,
        0);
    smallGap(network, 8);
    add(network, new Glyph("wifi", LIME), d(31), d(35), 0, 0);
    stack(panel, network, 0);
    if (live) {
      stack(panel, idLabel(snap.live, 20, WHITE), 12);
      Net.Point current = snap.points.get(snap.live);
      if (current != null)
        stack(
            panel,
            label(
                securityLabel(snap.security) + "   ·   " + details(current), 13, 0xffcbe6ed, false),
            5);
    } else {
      String msg =
          connecting || !looked
              ? getString(R.string.reading)
              : (!fine() && !enhanced)
                  ? getString(R.string.grant_to_read)
                  : getString(R.string.no_connection);
      stack(panel, label(msg, 15, WHITE, true), 12);
    }
    View divider = new View(this);
    divider.setBackgroundColor(0x3affffff);
    add(panel, divider, MATCH, d(1), 0, 15);
    LinearLayout pin = box(true);
    add(pin, label(getString(R.string.saved_pin), 12, 0xffc1e1e5, false), WRAP, WRAP, 0, 0);
    smallGap(pin, 10);
    TextView val =
        snap.pin.isEmpty()
            ? label(
                !live
                    ? "—"
                    : enhanced
                        ? getString(R.string.unavailable)
                        : getString(R.string.needs_shizuku),
                13,
                WHITE,
                false)
            : Net.AUTO.equals(snap.pin)
                ? label(getString(R.string.automatic), 13, WHITE, true)
                : idLabel(snap.pin, 14, WHITE);
    val.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    flex(pin, val);
    stack(panel, pin, 10);
    LinearLayout bar = box(true);
    TextView auth =
        button(
            enhanced
                ? getString(R.string.shizuku_connected)
                : connecting
                    ? getString(R.string.connecting)
                    : serviceIssue
                        ? getString(R.string.retry_shizuku)
                        : server()
                            ? getString(R.string.authorize_shizuku)
                            : getString(R.string.enable_shizuku),
            enhanced ? MINT : WHITE,
            JADE,
            this::authorize);
    flex(bar, auth);
    smallGap(bar, 10);
    flex(
        bar,
        button(
            getString(R.string.wifi_settings),
            WHITE,
            INK,
            () -> open(new Intent(Settings.ACTION_WIFI_SETTINGS))));
    stack(content, bar, 11);
    if (!enhanced && serviceIssue && !connectionHint.isEmpty())
      stack(content, label(connectionHint, 13, AMBER, false), 8);
    LinearLayout header = box(true);
    flex(
        header,
        label(
            live ? getString(R.string.ap_count, snap.points.size()) : getString(R.string.choose_ap),
            18,
            INK,
            true));
    TextView refresh =
        button(
            busy
                ? getString(R.string.refreshing)
                : !enhanced && !fine()
                    ? getString(R.string.allow_scan)
                    : !enhanced && !location()
                        ? getString(R.string.location_on)
                        : getString(R.string.refresh),
            PAPER,
            JADE,
            this::scan);
    refresh.setEnabled(!busy && !writing);
    add(header, refresh, WRAP, WRAP, 0, 0);
    stack(content, header, 10);
    if (!live) {
      LinearLayout info = box(false);
      info.setBackground(shape(WHITE, 16, RULE));
      pad(info, 17, 18);
      boolean access = enhanced || fine();
      stack(
          info,
          label(
              access ? getString(R.string.connect_first) : getString(R.string.access_first),
              17,
              INK,
              true),
          0);
      String why = access ? getString(R.string.connect_tip) : getString(R.string.access_tip);
      stack(info, label(why, 14, MUTED, false), 10);
      stack(content, info, 6);
    } else {
      if (!snap.supported())
        stack(content, label(getString(R.string.unsupported), 13, AMBER, false), 3);
      else if (!snap.pin.isEmpty() && !Net.AUTO.equals(snap.pin) && !snap.pin.equals(snap.live))
        stack(content, label(getString(R.string.different_pin), 13, AMBER, false), 3);
      else if (!busy && snap.points.size() == 1)
        stack(content, label(getString(R.string.one_ap), 13, MUTED, false), 2);
      LinkedHashMap<String, Net.Point> all = new LinkedHashMap<>();
      all.put(snap.live, snap.points.get(snap.live));
      if (!snap.pin.isEmpty() && !Net.AUTO.equals(snap.pin))
        all.put(snap.pin, snap.points.get(snap.pin));
      if (!Net.AUTO.equals(target) && !target.isEmpty()) all.put(target, snap.points.get(target));
      List<Net.Point> points = new ArrayList<>(snap.points.values());
      points.sort((a, b) -> Integer.compare(b.signal, a.signal));
      for (Net.Point p : points) all.put(p.id, p);
      for (Map.Entry<String, Net.Point> e : all.entrySet()) row(e.getKey(), e.getValue());
      if (snap.supported()) {
        row(Net.AUTO, null);
        stack(content, button(getString(R.string.enter_manually), SOFT, JADE, this::manual), 11);
        stack(content, label(getString(R.string.network_tip), 12, MUTED, false), 12);
      }
    }
    detail = label("", 13, JADE, false);
    detail.setGravity(Gravity.CENTER);
    detail.setMinHeight(d(29));
    action(detail, WHITE, 9, 0, this::method);
    stack(footer, detail, 0);
    apply = button("", JADE, WHITE, this::prompt);
    apply.setMinHeight(d(51));
    apply.setTextSize(16);
    stack(footer, apply, 7);
    highlight();
    scroll.post(
        () -> {
          if (!disposed) scroll.scrollTo(0, y);
        });
  }

  private void row(String addr, Net.Point p) {
    boolean auto = Net.AUTO.equals(addr);
    LinearLayout tile = box(true);
    tile.setPadding(d(12), d(13), d(12), d(13));
    Glyph icon = new Glyph(auto ? "auto" : "wifi", JADE);
    add(tile, icon, d(26), d(26), 0, 0);
    smallGap(tile, 11);
    LinearLayout texts = box(false);
    flex(tile, texts);
    stack(
        texts,
        auto ? label(getString(R.string.automatic), 16, INK, true) : idLabel(addr, 16, INK),
        0);
    String sub =
        auto
            ? getString(R.string.auto_info)
            : p == null
                ? (!ready() && !fine()
                    ? getString(R.string.not_scanned)
                    : getString(R.string.not_found))
                : details(p);
    if (!auto && addr.equals(snap.live)) sub = getString(R.string.current_details, sub);
    else if (!auto && addr.equals(snap.pin)) sub = getString(R.string.pinned_details, sub);
    stack(texts, label(sub, 12, MUTED, false), 5);
    smallGap(tile, 6);
    Glyph mark = new Glyph("circle", MUTED);
    add(tile, mark, d(24), d(24), 0, 0);
    stack(content, tile, 8);
    options.add(tile);
    marks.add(mark);
    ids.add(addr);
  }

  private void highlight() {
    for (int i = 0; i < options.size(); i++) {
      String a = ids.get(i);
      boolean selected = a.equals(target);
      LinearLayout tile = (LinearLayout) options.get(i);
      tile.setSelected(selected);
      action(
          tile,
          selected ? 0xffe5f6ee : WHITE,
          16,
          selected ? JADE : RULE,
          () -> {
            if (!writing && snap.permits(a)) {
              target = a;
              picked = true;
              highlight();
            }
          });
      tile.removeView(marks.get(i));
      Glyph newMark = new Glyph(selected ? "checked" : "circle", selected ? JADE : 0xffa7b7bd);
      marks.set(i, newMark);
      add(tile, newMark, d(24), d(24), 0, 0);
    }
    String summary = Net.AUTO.equals(target) ? getString(R.string.automatic) : target;
    detail.setText(
        !snap.connected()
            ? getString(R.string.privacy)
            : !snap.supported()
                ? getString(R.string.not_editable)
                : getString(
                    R.string.method_summary,
                    ready() && !preferSystem ? "Shizuku" : getString(R.string.method_system),
                    summary));
    detail.setEnabled(snap.supported());
    boolean equal = target.equals(snap.pin);
    String action =
        writing
            ? getString(R.string.saving)
            : !snap.connected()
                ? getString(R.string.waiting)
                : !snap.supported()
                    ? getString(R.string.view_only)
                    : Net.AUTO.equals(target)
                        ? (equal
                            ? getString(R.string.auto_enabled)
                            : getString(R.string.restore_auto))
                        : equal
                            ? getString(R.string.already_pinned)
                            : target.equals(snap.live)
                                ? getString(R.string.pin_current)
                                : getString(R.string.pin_selected);
    apply.setText(action);
    boolean enabled = !writing && !busy && !connecting && !equal && snap.permits(target);
    apply.setEnabled(enabled);
    apply.setAlpha(enabled ? 1f : .62f);
  }

  private void method() {
    if (writing) return;
    String[] modes = {
      getString(R.string.mode_shizuku),
      getString(R.string.mode_system),
      getString(R.string.mode_help)
    };
    new AlertDialog.Builder(this)
        .setTitle(R.string.choose_method)
        .setItems(
            modes,
            (dlg, index) -> {
              if (index == 2) {
                fallback();
                return;
              }
              preferSystem = index == 1;
              if (!preferSystem && !ready()) authorize();
              else render();
            })
        .setNegativeButton(R.string.cancel, null)
        .show();
  }

  private void fallback() {
    showMessage(getString(R.string.system_title), getString(R.string.system_info));
  }

  private void help() {
    String title = getString(R.string.app_name);
    try {
      title += " " + getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
    } catch (PackageManager.NameNotFoundException ignored) {
      // The app name is still available.
    }
    showMessage(title, getString(R.string.help_body));
  }

  private EditText input(String hint, boolean secret) {
    EditText v = new EditText(this);
    v.setHint(hint);
    v.setSingleLine(true);
    v.setTextSize(16);
    v.setInputType(
        InputType.TYPE_CLASS_TEXT
            | (secret
                ? InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
    v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    v.setSaveEnabled(false);
    v.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    return v;
  }

  // Keep localized errors below the field instead of covering the dialog buttons.
  private TextView inlineError(LinearLayout group, EditText field) {
    TextView error = label("", 13, AMBER, false);
    error.setVisibility(View.GONE);
    error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    stack(group, error, 5);
    field.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(Editable s) {
            error.setVisibility(View.GONE);
          }
        });
    return error;
  }

  private void manual() {
    if (writing || !snap.supported()) return;
    final Net.Snapshot expected = snap;
    EditText field = input("AA:BB:CC:DD:EE:FF", false);
    LinearLayout wrapper = box(false);
    wrapper.setPadding(d(22), d(8), d(22), 0);
    stack(wrapper, label(expected.name, 15, JADE, true), 0);
    stack(wrapper, field, 5);
    TextView error = inlineError(wrapper, field);
    AlertDialog a =
        new AlertDialog.Builder(this)
            .setTitle(R.string.enter_bssid)
            .setView(wrapper)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.select, null)
            .create();
    a.show();
    a.getButton(-1)
        .setOnClickListener(
            v -> {
              if (!expected.same(snap)) {
                a.dismiss();
                changed();
                return;
              }
              String id = Net.mac(field.getText().toString());
              if (id.isEmpty()) {
                error.setText(R.string.invalid_bssid);
                error.setVisibility(View.VISIBLE);
                return;
              }
              if (!snap.permits(id)) {
                error.setText(R.string.wrong_network);
                error.setVisibility(View.VISIBLE);
                return;
              }
              picked = true;
              target = id;
              a.dismiss();
              render();
              scroll.scrollTo(0, 0);
            });
  }

  private void changed() {
    picked = false;
    sync(false);
    showMessage(getString(R.string.changed), getString(R.string.changed_info));
  }

  private void prompt() {
    if (writing || !snap.permits(target)) return;
    final String choice = target;
    final Net.Snapshot expected = snap;
    final boolean auto = Net.AUTO.equals(choice),
        keyed = Net.keyed(expected.security),
        strong = ready() && !preferSystem;
    LinearLayout group = box(false);
    group.setPadding(d(22), d(8), d(22), 0);
    stack(
        group, label(expected.name + "  ·  " + securityLabel(expected.security), 16, INK, true), 0);
    stack(group, label(auto ? getString(R.string.auto_choice) : choice, 16, JADE, true), 5);
    if (!auto && !expected.points.containsKey(choice))
      stack(group, label(getString(R.string.unseen), 13, AMBER, false), 9);
    stack(
        group,
        label(
            strong ? getString(R.string.using_shizuku) : getString(R.string.using_system),
            13,
            MUTED,
            false),
        9);
    final EditText secret;
    if (keyed) {
      stack(group, label(getString(R.string.password_note), 13, MUTED, false), 7);
      secret = input(getString(R.string.password_hint), true);
      stack(group, secret, 10);
    } else {
      secret = null;
      stack(group, label(getString(R.string.open_warning), 13, AMBER, false), 9);
    }
    TextView error = keyed ? inlineError(group, secret) : null;
    ScrollView wrap = new ScrollView(this);
    wrap.addView(group);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(auto ? getString(R.string.restore_auto) : getString(R.string.pin_title))
            .setView(wrap)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.change_method, (d, w) -> method())
            .setPositiveButton(
                strong ? getString(R.string.save) : getString(R.string.proceed), null)
            .create();
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    if (keyed) dialog.setOnDismissListener(x -> secret.getText().clear());
    dialog.show();
    dialog
        .getButton(-1)
        .setOnClickListener(
            v -> {
              if (writing) return;
              if (!expected.same(snap)) {
                dialog.dismiss();
                changed();
                return;
              }
              String pw = keyed ? secret.getText().toString() : "";
              if (!Net.validPassword(expected.security, pw)) {
                if (error != null) {
                  error.setText(
                      getString(R.string.password_length, expected.security == Net.SAE ? 1 : 8));
                  error.setVisibility(View.VISIBLE);
                  wrap.post(() -> wrap.fullScroll(View.FOCUS_DOWN));
                }
                return;
              }
              if (keyed) secret.getText().clear();
              dialog.dismiss();
              commit(expected, choice, pw, strong);
            });
  }

  private void commit(Net.Snapshot expected, String choice, String pw, boolean strong) {
    final IBinder b = ready() ? peer : null;
    writing = true;
    busy = false;
    generation++;
    highlight();
    worker.execute(
        () -> {
          String result;
          try {
            if (strong) {
              result = new AccessService(b).change(expected, choice, pw);
            } else {
              Net.Snapshot activeNet =
                  b == null ? LocalWifi.read(this, false) : new AccessService(b).snapshot(false);
              result =
                  !expected.same(activeNet)
                      ? "changed"
                      : !activeNet.permits(choice) ? "mismatch" : "system";
            }
          } catch (Exception e) {
            result = "error";
          }
          final String outcome = result;
          ui.post(
              () -> {
                if (disposed) return;
                writing = false;
                if ("system".equals(outcome) && active) {
                  try {
                    submitted = choice;
                    startActivityForResult(LocalWifi.settingsIntent(expected, choice, pw), SYSTEM);
                  } catch (Exception e) {
                    submitted = "";
                    showMessage(getString(R.string.no_system), getString(R.string.prefer_shizuku));
                  }
                  render();
                  return;
                }
                if ("changed".equals(outcome)) {
                  changed();
                  render();
                  return;
                }
                if ("verified".equals(outcome)) {
                  picked = false;
                  showMessage(
                      getString(R.string.verified),
                      Net.AUTO.equals(choice)
                          ? getString(R.string.saved_auto, expected.name)
                          : getString(R.string.saved_address, expected.name, choice));
                } else if ("unreadable".equals(outcome)) {
                  showMessage(getString(R.string.unchanged), getString(R.string.profile_missing));
                } else if ("mismatch".equals(outcome)) {
                  showMessage(getString(R.string.unchanged), getString(R.string.mismatch));
                } else {
                  showMessage(getString(R.string.not_verified), getString(R.string.verify_failed));
                }
                sync(false);
                render();
              });
        });
  }

  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (code != SYSTEM) return;
    String address = submitted;
    submitted = "";
    ArrayList<Integer> values =
        data == null
            ? null
            : data.getIntegerArrayListExtra(Settings.EXTRA_WIFI_NETWORK_RESULT_LIST);
    int value = values == null || values.isEmpty() ? -1 : values.get(0);
    if (result == RESULT_OK && value == Settings.ADD_WIFI_RESULT_SUCCESS) {
      showMessage(
          getString(R.string.system_accepted),
          getString(
              R.string.system_result,
              Net.AUTO.equals(address) ? getString(R.string.automatic) : address));
    } else if (value == Settings.ADD_WIFI_RESULT_ALREADY_EXISTS) {
      new AlertDialog.Builder(this)
          .setTitle(R.string.exists)
          .setMessage(R.string.skipped)
          .setNegativeButton(R.string.back, null)
          .setNeutralButton(R.string.more, (d, w) -> fallback())
          .setPositiveButton(
              R.string.via_shizuku,
              (d, w) -> {
                preferSystem = false;
                if (ready()) render();
                else authorize();
              })
          .show();
    } else showMessage(getString(R.string.not_verified), getString(R.string.canceled));
  }
}
