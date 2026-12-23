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
                  showMessage("未授权 Shizuku", "仍可使用系统确认方式保存。需要读取固定配置时，可在 Shizuku 的授权管理中允许本应用。");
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
            reason = "访问被拒绝。请确认 Shizuku 已授权 WiFiPin。";
          } catch (Exception e) {
            reason = "无法读取系统 Wi-Fi 命令。请确认 Shizuku 正在运行并重新连接。";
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
                  connectionHint = error.isEmpty() ? "连接状态改变，请重新连接。" : error;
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
            connectionHint = "读取 Wi-Fi 命令超时，请重新连接。";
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
          .setTitle("使用 Shizuku")
          .setMessage(
              "修改已保存的 Wi-Fi 时，推荐使用 Shizuku。先通过无线调试配对并启动服务，再返回这里授权。手机重启后，修改前可能需要重新启动服务。\n\n"
                  + "已保存的固定设置不依赖服务常驻。")
          .setNegativeButton("取消", null)
          .setPositiveButton(
              "打开 Shizuku",
              (d, w) -> {
                Intent i =
                    getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                if (i != null) {
                  pendingAuth = true;
                  open(i);
                } else showMessage("未找到 Shizuku", "请先安装 Shizuku，或直接使用系统确认页。");
              })
          .show();
      return;
    }
    try {
      if (allowed()) bind();
      else Shizuku.requestPermission(SHIZ);
    } catch (Throwable e) {
      showMessage("暂时无法授权", "请在 Shizuku 的授权管理中允许 WiFiPin，然后返回此页面。");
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
      showMessage("无法打开", "请从手机设置手动进入对应页面。");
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
          .setTitle("获取接入点列表")
          .setMessage("Android 规定读取 BSSID 需要精确位置权限。授权后只显示与当前网络匹配的接入点，不保存扫描记录。也可以启用 Shizuku 读取。")
          .setNegativeButton("暂不开启", null)
          .setPositiveButton(
              "应用设置",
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
                  connectionHint = "读取失败。请检查 Shizuku 服务，或切换为系统确认。";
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
    flex(top, label("WiFiPin", 23, INK, true));
    Glyph help = new Glyph("help", MUTED);
    help.setContentDescription("使用说明");
    pad(help, 9, 9);
    action(help, PAPER, 21, 0, this::help);
    add(top, help, d(44), d(44), 0, 0);
    stack(content, top, 0);
    boolean live = snap.connected();
    boolean enhanced = ready();
    Panel panel = new Panel();
    stack(content, panel, 10);
    LinearLayout network = box(true);
    TextView name = label(live ? snap.name : "当前 Wi-Fi", 23, WHITE, true);
    name.setSingleLine(true);
    name.setEllipsize(TextUtils.TruncateAt.END);
    name.setAutoSizeTextTypeUniformWithConfiguration(
        14, 23, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    flex(network, name);
    smallGap(network, 8);
    String state =
        live
            ? (snap.live.equals(snap.pin) ? "已固定" : Net.AUTO.equals(snap.pin) ? "自动漫游" : "已连接")
            : "待读取";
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
            label(Net.label(snap.security) + "   ·   " + current.details(), 13, 0xffcbe6ed, false),
            5);
    } else {
      String msg =
          connecting || !looked
              ? "正在读取当前网络…"
              : (!fine() && !enhanced) ? "授权后自动识别当前 Wi-Fi" : "暂未读到有效的 Wi-Fi 连接";
      stack(panel, label(msg, 15, WHITE, true), 12);
    }
    View divider = new View(this);
    divider.setBackgroundColor(0x3affffff);
    add(panel, divider, MATCH, d(1), 0, 15);
    LinearLayout pin = box(true);
    add(pin, label("系统固定", 12, 0xffc1e1e5, false), WRAP, WRAP, 0, 0);
    smallGap(pin, 10);
    TextView val =
        snap.pin.isEmpty()
            ? label(!live ? "—" : enhanced ? "未读到配置" : "需 Shizuku 读取", 13, WHITE, false)
            : Net.AUTO.equals(snap.pin)
                ? label("自动漫游", 13, WHITE, true)
                : idLabel(snap.pin, 14, WHITE);
    val.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    flex(pin, val);
    stack(panel, pin, 10);
    LinearLayout bar = box(true);
    TextView auth =
        button(
            enhanced
                ? "Shizuku 已连接"
                : connecting
                    ? "正在连接…"
                    : serviceIssue ? "重试 Shizuku" : server() ? "授权 Shizuku" : "启用 Shizuku",
            enhanced ? MINT : WHITE,
            JADE,
            this::authorize);
    flex(bar, auth);
    smallGap(bar, 10);
    flex(
        bar, button("Wi-Fi 设置", WHITE, INK, () -> open(new Intent(Settings.ACTION_WIFI_SETTINGS))));
    stack(content, bar, 11);
    if (!enhanced && serviceIssue && !connectionHint.isEmpty())
      stack(content, label(connectionHint, 13, AMBER, false), 8);
    LinearLayout header = box(true);
    flex(header, label(live ? "同名接入点  " + snap.points.size() : "选择接入点", 18, INK, true));
    TextView refresh =
        button(
            busy
                ? "正在刷新…"
                : !enhanced && !fine() ? "允许扫描" : !enhanced && !location() ? "开启定位" : "刷新列表",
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
      stack(info, label(access ? "连接 Wi-Fi 后刷新" : "先允许读取连接", 17, INK, true), 0);
      String why =
          access
              ? "请在手机设置中连接要管理的 Wi-Fi。若之前固定的接入点已离线，确认知道密码后可在系统里忽略该网络并重新加入。"
              : "授权 Shizuku 可读取并修改已保存的连接。也可以点“允许扫描”，在使用期间授权精确位置并打开定位，查看同名接入点。";
      stack(info, label(why, 14, MUTED, false), 10);
      stack(content, info, 6);
    } else {
      if (!snap.supported())
        stack(content, label("该网络使用企业认证、旧式加密或无法确认安全类型。仅显示当前连接，不修改配置。", 13, AMBER, false), 3);
      else if (!snap.pin.isEmpty() && !Net.AUTO.equals(snap.pin) && !snap.pin.equals(snap.live))
        stack(content, label("当前连接与固定地址不同。请先开关一次手机 Wi-Fi，再刷新核对。", 13, AMBER, false), 3);
      else if (!busy && snap.points.size() == 1)
        stack(content, label("只发现一个接入点。靠近其他接入点后可刷新。", 13, MUTED, false), 2);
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
        stack(content, button("＋  手动输入 BSSID", SOFT, JADE, this::manual), 11);
        stack(content, label("只修改当前网络。同名不代表可信，请核对地址。离开固定接入点的覆盖范围后可能掉线。", 12, MUTED, false), 12);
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
    stack(texts, auto ? label("自动漫游", 16, INK, true) : idLabel(addr, 16, INK), 0);
    String sub =
        auto
            ? "解除限制，由手机选择接入点"
            : p == null ? (!ready() && !fine() ? "尚未扫描" : "手机暂未搜到") : p.details();
    if (!auto && addr.equals(snap.live)) sub = "当前  ·  " + sub;
    else if (!auto && addr.equals(snap.pin)) sub = "固定  ·  " + sub;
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
    String summary = Net.AUTO.equals(target) ? "自动漫游" : target;
    detail.setText(
        !snap.connected()
            ? "仅在本机处理，不保留扫描记录"
            : !snap.supported()
                ? "不支持修改此网络"
                : (ready() && !preferSystem ? "Shizuku  ·  " : "系统确认  ·  ") + summary + "   ›");
    detail.setEnabled(snap.supported());
    boolean equal = target.equals(snap.pin);
    String action =
        writing
            ? "正在保存…"
            : !snap.connected()
                ? "等待连接 Wi-Fi"
                : !snap.supported()
                    ? "仅查看"
                    : Net.AUTO.equals(target)
                        ? (equal ? "已恢复自动漫游" : "恢复自动漫游")
                        : equal ? "已固定到此接入点" : target.equals(snap.live) ? "固定当前接入点" : "固定到此接入点";
    apply.setText(action);
    boolean enabled = !writing && !busy && !connecting && !equal && snap.permits(target);
    apply.setEnabled(enabled);
    apply.setAlpha(enabled ? 1f : .62f);
  }

  private void method() {
    if (writing) return;
    String[] modes = {"Shizuku 直接修改已有连接", "系统确认添加网络", "不用 Shizuku 如何更换？"};
    new AlertDialog.Builder(this)
        .setTitle("选择保存方式")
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
        .setNegativeButton("取消", null)
        .show();
  }

  private void fallback() {
    showMessage(
        "系统确认方式",
        "此方式会打开 Android 的 Wi-Fi 保存页面。部分系统会跳过同名网络的更新。若提示已存在，请使用 Shizuku 直接修改。\n\n"
            + "若原来固定的接入点已离线，请确认知道密码后再从手机设置忽略该网络，重新加入即可恢复自动选择。忽略网络会清除它的自定义设置。");
  }

  private void help() {
    showMessage(
        "WiFiPin 2.0.0",
        "1    自动识别\n"
            + "先连接要管理的 Wi-Fi。授权 Shizuku 或允许精确位置并开启定位，即可查看当前地址与同名接入点。与当前安全类型不匹配的地址会被过滤。\n\n"
            + "2    固定或更换\n"
            + "选中一个可信地址后确认保存。修改已有网络推荐使用 Shizuku。应用不保存密码。支持普通 WPA2、WPA3"
            + " 个人网络、开放网络及增强开放网络，具体以设备支持为准。\n\n"
            + "3    确认与恢复\n"
            + "开关一次 Wi-Fi，核对顶部实际连接和系统固定地址。想解除时选“自动漫游”。如果固定的接入点离线，确认知道密码后再从系统设置忽略并重新加入此网络。\n\n"
            + "换到不同 Wi-Fi 后，列表和未提交的选择会重置。之前的固定设置仍保存在各自的系统网络配置中。");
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

  private void manual() {
    if (writing || !snap.supported()) return;
    final Net.Snapshot expected = snap;
    EditText field = input("AA:BB:CC:DD:EE:FF", false);
    LinearLayout wrapper = box(false);
    wrapper.setPadding(d(22), d(8), d(22), 0);
    stack(wrapper, label(expected.name, 15, JADE, true), 0);
    stack(wrapper, field, 5);
    AlertDialog a =
        new AlertDialog.Builder(this)
            .setTitle("输入 BSSID")
            .setView(wrapper)
            .setNegativeButton("取消", null)
            .setPositiveButton("选择", null)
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
                field.setError("请输入有效的 6 组十六进制地址");
                return;
              }
              if (!snap.permits(id)) {
                field.setError("该地址属于其他网络或加密方式不同");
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
    showMessage("连接已经变化", "为避免改错网络，这次未保存。请核对当前 Wi-Fi 后重新选择。");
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
    stack(group, label(expected.name + "  ·  " + Net.label(expected.security), 16, INK, true), 0);
    stack(group, label(auto ? "由手机自动选择接入点" : choice, 16, JADE, true), 5);
    if (!auto && !expected.points.containsKey(choice))
      stack(group, label("未搜到这个地址。若填错或不在覆盖范围内，手机可能掉线。", 13, AMBER, false), 9);
    stack(
        group,
        label(
            strong ? "用 Shizuku 更新并核对已保存的配置。" : "由手机系统确认。若提示同名网络已存在，请改用 Shizuku。",
            13,
            MUTED,
            false),
        9);
    final EditText secret;
    if (keyed) {
      stack(group, label("请输入此网络的 Wi-Fi 密码。输错可能导致断网。密码不会保存在本应用内。", 13, MUTED, false), 7);
      secret = input("Wi-Fi 密码", true);
      stack(group, secret, 10);
    } else {
      secret = null;
      stack(group, label("此网络不使用密码，请确认接入点可信。", 13, AMBER, false), 9);
    }
    ScrollView wrap = new ScrollView(this);
    wrap.addView(group);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(auto ? "恢复自动漫游" : "固定接入点")
            .setView(wrap)
            .setNegativeButton("取消", null)
            .setNeutralButton("切换方式", (d, w) -> method())
            .setPositiveButton(strong ? "保存" : "继续", null)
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
                if (secret != null)
                  secret.setError(
                      expected.security == Net.SAE
                          ? "请输入 1 至 63 位英文、数字或符号"
                          : "请输入 8 至 63 位英文、数字或符号");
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
                    showMessage("系统入口不可用", "请使用 Shizuku 修改已保存的连接。");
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
                      "已保存并核对",
                      expected.name
                          + "\n"
                          + (Net.AUTO.equals(choice) ? "已恢复自动漫游。" : "已固定到 " + choice + "。")
                          + "\n\n请开关一次手机 Wi-Fi，再核对顶部的实际连接。");
                } else if ("unreadable".equals(outcome)) {
                  showMessage("未修改", "无法确认当前网络的已保存配置。请检查此网络是否已保存，以及 Shizuku 授权。");
                } else if ("mismatch".equals(outcome)) {
                  showMessage("未修改", "目标地址的网络名称或加密方式不匹配。请刷新列表后重新选择。");
                } else {
                  showMessage("未确认保存", "请核对系统固定地址。若手机未接受更改，请检查网络类型、Shizuku 和 Wi-Fi 密码。");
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
          "系统已接收配置",
          "操作目标为 "
              + (Net.AUTO.equals(address) ? "自动漫游" : address)
              + "。请重新开关 Wi-Fi，核对实际连接。要确认固定设置是否保留，请启用 Shizuku 读回。");
    } else if (value == Settings.ADD_WIFI_RESULT_ALREADY_EXISTS) {
      new AlertDialog.Builder(this)
          .setTitle("同名网络已存在")
          .setMessage("系统跳过了这次更新。用 Shizuku 可直接修改已有连接。")
          .setNegativeButton("返回", null)
          .setNeutralButton("其他方法", (d, w) -> fallback())
          .setPositiveButton(
              "用 Shizuku",
              (d, w) -> {
                preferSystem = false;
                if (ready()) render();
                else authorize();
              })
          .show();
    } else showMessage("未确认保存", "操作已取消，或手机系统不支持这种修改方式。可启用 Shizuku 后重试。");
  }
}
